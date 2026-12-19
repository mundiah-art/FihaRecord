package com.fiha.record.util

import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Build
import android.os.Handler
import android.os.Build
import android.os.HandlerThread
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Hardware-Accelerated GPU/MediaCodec Exact Multi-Part Video Cutter & Re-encoder.
 * Memotong & menggabungkan beberapa rentang waktu (ranges) dengan presisi milidetik (frame-exact)
 * menggunakan Hardware Decoder -> OpenGL SurfaceBridge -> Hardware Encoder (max-throughput, 5-10x real-time)
 * sedangkan track Audio dipotong secara stream-copy tepat di sampel AAC (~23ms).
 */
object HardwareExactVideoCutter {

    fun cutAndMergeExact(
        sourceVideo: File,
        ranges: List<AutoClipProcessor.TimeRange>,
        outMp4: File,
        targetBitrateMbps: Int,
        targetFps: Int
    ) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var bridge: GlFrameBridge? = null

        try {
            extractor.setDataSource(sourceVideo.absolutePath)
            var videoTrack = -1
            var audioTrack = -1
            var inVideoFormat: MediaFormat? = null
            var inAudioFormat: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/") && videoTrack < 0) {
                    videoTrack = i
                    inVideoFormat = fmt
                } else if (mime.startsWith("audio/") && audioTrack < 0) {
                    audioTrack = i
                    inAudioFormat = fmt
                }
            }
            require(videoTrack >= 0 && inVideoFormat != null) {
                "Track video tidak ditemukan untuk re-encode presisi."
            }

            val width = inVideoFormat.getInteger(MediaFormat.KEY_WIDTH)
            val height = inVideoFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val bitrate = (targetBitrateMbps.coerceIn(2, 50)) * 1_000_000
            val fps = targetFps.coerceIn(24, 60)

            muxer = MediaMuxer(outMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxAudioTrack = -1
            if (audioTrack >= 0 && inAudioFormat != null) {
                muxAudioTrack = muxer.addTrack(inAudioFormat)
            }

            // 1. Setup Hardware H.264 Encoder (tanpa B-Frames agar PTS 100% monotonik & bebas stutter)
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val outVideoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel41)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                }
            }
            try {
                enc.configure(outVideoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (_: Exception) {
                enc.reset()
                val fallbackFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
                enc.configure(fallbackFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            val encInputSurface = enc.createInputSurface()
            enc.start()
            encoder = enc

            // 2. Setup OpenGL Frame Bridge (Decoder SurfaceTexture -> Encoder EGLSurface)
            val glBridge = GlFrameBridge(width, height, encInputSurface)
            bridge = glBridge

            // 3. Setup Hardware Video Decoder
            val inMime = inVideoFormat.getString(MediaFormat.KEY_MIME) ?: MediaFormat.MIMETYPE_VIDEO_AVC
            val dec = MediaCodec.createDecoderByType(inMime)
            dec.configure(inVideoFormat, glBridge.decoderOutputSurface, null, 0)
            dec.start()
            decoder = dec

            var muxVideoTrack = -1
            var muxerStarted = false
            val encInfo = MediaCodec.BufferInfo()
            val decInfo = MediaCodec.BufferInfo()
            var lastWrittenVideoPtsUs = -1L

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    enc.signalEndOfInputStream()
                }
                var eosRetries = 0
                while (true) {
                    val outIdx = enc.dequeueOutputBuffer(encInfo, if (endOfStream) 10_000 else 0)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream) break
                        eosRetries++
                        if (eosRetries >= 200) break
                    } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerStarted) {
                            muxVideoTrack = muxer.addTrack(enc.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    } else if (outIdx >= 0) {
                        val encodedData = enc.getOutputBuffer(outIdx)
                        if (encodedData != null && encInfo.size > 0 &&
                            (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                            muxerStarted && muxVideoTrack >= 0
                        ) {
                            var safePts = encInfo.presentationTimeUs.coerceAtLeast(0L)
                            if (safePts <= lastWrittenVideoPtsUs) {
                                safePts = lastWrittenVideoPtsUs + 1_000L
                            }
                            lastWrittenVideoPtsUs = safePts
                            encInfo.presentationTimeUs = safePts

                            encodedData.position(encInfo.offset)
                            encodedData.limit(encInfo.offset + encInfo.size)
                            muxer.writeSampleData(muxVideoTrack, encodedData, encInfo)
                        }
                        enc.releaseOutputBuffer(outIdx, false)
                        if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            break
                        }
                    } else {
                        break
                    }
                }
            }

            // 4. Decode & Render setiap Range Video tepat dari targetStartUs s/d targetEndUs
            for (i in 0 until extractor.trackCount) extractor.unselectTrack(i)
            extractor.selectTrack(videoTrack)

            var timelineOffsetUs = 0L

            for (range in ranges) {
                val targetStartUs = (range.start * 1_000_000.0).toLong().coerceAtLeast(0L)
                val targetEndUs = (range.end * 1_000_000.0).toLong().coerceAtLeast(targetStartUs + 200_000L)

                dec.flush()
                extractor.seekTo(targetStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

                var inputDone = false
                var rangeOutputDone = false
                var maxPtsInRangeUs = targetStartUs
                var emptyOutputRetries = 0

                while (!rangeOutputDone) {
                    if (!inputDone) {
                        val inIdx = dec.dequeueInputBuffer(5_000)
                        if (inIdx >= 0) {
                            val inBuf = dec.getInputBuffer(inIdx)!!
                            val sampleTime = extractor.sampleTime
                            if (sampleTime < 0L || sampleTime > targetEndUs) {
                                dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val size = extractor.readSampleData(inBuf, 0)
                                if (size < 0) {
                                    dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    dec.queueInputBuffer(inIdx, 0, size, sampleTime, extractor.sampleFlags)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = dec.dequeueOutputBuffer(decInfo, 5_000)
                    if (outIdx >= 0) {
                        emptyOutputRetries = 0
                        val ptsUs = decInfo.presentationTimeUs
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val shouldRender = decInfo.size > 0 && ptsUs in targetStartUs..targetEndUs

                        dec.releaseOutputBuffer(outIdx, shouldRender)
                        if (shouldRender) {
                            val outPtsUs = timelineOffsetUs + (ptsUs - targetStartUs).coerceAtLeast(0L)
                            if (ptsUs > maxPtsInRangeUs) maxPtsInRangeUs = ptsUs
                            glBridge.awaitFrameAndDraw(outPtsUs * 1000L)
                            drainEncoder(endOfStream = false)
                        }

                        if (isEos || ptsUs > targetEndUs) {
                            rangeOutputDone = true
                        }
                    } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                        emptyOutputRetries++
                        if (emptyOutputRetries >= 40) {
                            rangeOutputDone = true
                        }
                    }
                }

                val partDurationUs = (maxPtsInRangeUs - targetStartUs).coerceAtLeast(33_333L)
                timelineOffsetUs += partDurationUs + (1_000_000L / fps)
            }

            drainEncoder(endOfStream = true)

            // 5. Potong & Gabung Track Audio tepat dari targetStartUs s/d targetEndUs (resolusi sampel AAC ~23ms)
            if (audioTrack >= 0 && muxAudioTrack >= 0 && muxerStarted) {
                for (i in 0 until extractor.trackCount) extractor.unselectTrack(i)
                extractor.selectTrack(audioTrack)

                var maxAudioBufSize = 256 * 1024
                if (inAudioFormat != null && inAudioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxAudioBufSize = maxOf(maxAudioBufSize, inAudioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
                val audioBuf = ByteBuffer.allocateDirect(maxAudioBufSize)
                val audioInfo = MediaCodec.BufferInfo()
                var audioTimelineOffsetUs = 0L
                var lastWrittenAudioPtsUs = -1L

                for (range in ranges) {
                    val targetStartUs = (range.start * 1_000_000.0).toLong().coerceAtLeast(0L)
                    val targetEndUs = (range.end * 1_000_000.0).toLong().coerceAtLeast(targetStartUs + 200_000L)

                    extractor.seekTo(targetStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    var maxAudioPtsInRange = targetStartUs

                    while (true) {
                        val sampleTime = extractor.sampleTime
                        if (sampleTime < 0L || sampleTime > targetEndUs) break
                        audioBuf.clear()
                        val size = extractor.readSampleData(audioBuf, 0)
                        if (size < 0) break
                        if (size == 0) {
                            extractor.advance()
                            continue
                        }

                        if (sampleTime >= targetStartUs) {
                            var outPts = audioTimelineOffsetUs + (sampleTime - targetStartUs).coerceAtLeast(0L)
                            if (outPts <= lastWrittenAudioPtsUs) outPts = lastWrittenAudioPtsUs + 1_000L
                            lastWrittenAudioPtsUs = outPts
                            if (sampleTime > maxAudioPtsInRange) maxAudioPtsInRange = sampleTime

                            audioBuf.position(0)
                            audioBuf.limit(size)
                            audioInfo.offset = 0
                            audioInfo.size = size
                            audioInfo.presentationTimeUs = outPts
                            audioInfo.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else {
                                0
                            }
                            muxer.writeSampleData(muxAudioTrack, audioBuf, audioInfo)
                        }
                        extractor.advance()
                    }

                    val partDurUs = maxOf(targetEndUs - targetStartUs, maxAudioPtsInRange - targetStartUs).coerceAtLeast(33_333L)
                    audioTimelineOffsetUs = maxOf(
                        audioTimelineOffsetUs + partDurUs,
                        if (lastWrittenAudioPtsUs >= 0L) lastWrittenAudioPtsUs + 23_220L else 0L
                    )
                }
            }

            if (muxerStarted) {
                muxer.stop()
            }
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            try { bridge?.release() } catch (_: Exception) {}
            try { encoder?.stop() } catch (_: Exception) {}
            try { encoder?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }

        require(outMp4.exists() && outMp4.length() > 0) {
            "Gagal melakukan re-encode presisi."
        }
    }

    /**
     * Jembatan OpenGL ES 2.0 1:1 untuk meneruskan frame dari MediaCodec Decoder ke MediaCodec Encoder.
     */
    private class GlFrameBridge(
        private val width: Int,
        private val height: Int,
        private val encoderSurface: Surface
    ) : SurfaceTexture.OnFrameAvailableListener {

        private var glThread: HandlerThread? = null
        private var glHandler: Handler? = null

        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        private var textureId = 0
        private var surfaceTexture: SurfaceTexture? = null
        var decoderOutputSurface: Surface? = null
            private set

        private var programHandle = 0
        private var aPositionLoc = 0
        private var aTexCoordLoc = 0
        private var uSTMatrixLoc = 0

        private val stMatrix = FloatArray(16)
        private lateinit var vertexBuffer: FloatBuffer
        private lateinit var texCoordBuffer: FloatBuffer

        private val frameSyncLock = Object()
        private var frameAvailable = false

        init {
            val thread = HandlerThread("FihaGlReencodeBridge").apply { start() }
            glThread = thread
            val handler = Handler(thread.looper)
            glHandler = handler

            val latch = CountDownLatch(1)
            handler.post {
                initGl()
                latch.countDown()
            }
            latch.await(3, TimeUnit.SECONDS)
        }

        private fun initGl() {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            EGL14.eglInitialize(eglDisplay, version, 0, version, 1)

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142, 1,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], encoderSurface, surfaceAttribs, 0)
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)

            val vShaderCode = """
                attribute vec4 aPosition;
                attribute vec4 aTexCoord;
                uniform mat4 uSTMatrix;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = aPosition;
                    vTexCoord = (uSTMatrix * aTexCoord).xy;
                }
            """.trimIndent()

            val fShaderCode = """
                #extension GL_OES_EGL_image_external : require
                precision mediump float;
                varying vec2 vTexCoord;
                uniform samplerExternalOES sTexture;
                void main() {
                    gl_FragColor = texture2D(sTexture, vTexCoord);
                }
            """.trimIndent()

            val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vShaderCode)
            val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fShaderCode)
            programHandle = GLES20.glCreateProgram()
            GLES20.glAttachShader(programHandle, vShader)
            GLES20.glAttachShader(programHandle, fShader)
            GLES20.glLinkProgram(programHandle)

            aPositionLoc = GLES20.glGetAttribLocation(programHandle, "aPosition")
            aTexCoordLoc = GLES20.glGetAttribLocation(programHandle, "aTexCoord")
            uSTMatrixLoc = GLES20.glGetUniformLocation(programHandle, "uSTMatrix")

            val vertices = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
            val texCoords = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)

            vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(vertices); position(0) }

            texCoordBuffer = ByteBuffer.allocateDirect(texCoords.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(texCoords); position(0) }

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            textureId = textures[0]

            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            surfaceTexture = SurfaceTexture(textureId).apply {
                setDefaultBufferSize(width, height)
                setOnFrameAvailableListener(this@GlFrameBridge, glHandler)
            }
            decoderOutputSurface = Surface(surfaceTexture)
        }

        override fun onFrameAvailable(st: SurfaceTexture?) {
            synchronized(frameSyncLock) {
                frameAvailable = true
                frameSyncLock.notifyAll()
            }
        }

        fun awaitFrameAndDraw(presentationTimeNs: Long) {
            synchronized(frameSyncLock) {
                if (!frameAvailable) {
                    try {
                        frameSyncLock.wait(250)
                    } catch (_: InterruptedException) {}
                }
                frameAvailable = false
            }

            val handler = glHandler ?: return
            val latch = CountDownLatch(1)
            handler.post {
                try {
                    val tex = surfaceTexture
                    if (tex != null && eglDisplay != EGL14.EGL_NO_DISPLAY) {
                        tex.updateTexImage()
                        tex.getTransformMatrix(stMatrix)

                        GLES20.glViewport(0, 0, width, height)
                        GLES20.glClearColor(0f, 0f, 0f, 1f)
                        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

                        GLES20.glUseProgram(programHandle)
                        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
                        GLES20.glUniformMatrix4fv(uSTMatrixLoc, 1, false, stMatrix, 0)

                        GLES20.glEnableVertexAttribArray(aPositionLoc)
                        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

                        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
                        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

                        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                        GLES20.glDisableVertexAttribArray(aPositionLoc)
                        GLES20.glDisableVertexAttribArray(aTexCoordLoc)

                        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, presentationTimeNs)
                        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                    }
                } catch (_: Exception) {}
                latch.countDown()
            }
            try { latch.await(1, TimeUnit.SECONDS) } catch (_: Exception) {}
        }

        private fun compileShader(type: Int, code: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, code)
            GLES20.glCompileShader(shader)
            return shader
        }

        fun release() {
            val handler = glHandler ?: return
            val latch = CountDownLatch(1)
            handler.post {
                try {
                    surfaceTexture?.setOnFrameAvailableListener(null)
                    decoderOutputSurface?.release()
                    decoderOutputSurface = null
                    surfaceTexture?.release()
                    surfaceTexture = null
                    if (textureId != 0) {
                        GLES20.glDeleteTextures(1, intArrayOf(textureId), 0)
                        textureId = 0
                    }
                    if (programHandle != 0) {
                        GLES20.glDeleteProgram(programHandle)
                        programHandle = 0
                    }
                    if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                        EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                        if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                        if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                        EGL14.eglTerminate(eglDisplay)
                        eglDisplay = EGL14.EGL_NO_DISPLAY
                    }
                } catch (_: Exception) {}
                latch.countDown()
            }
            try { latch.await(1, TimeUnit.SECONDS) } catch (_: Exception) {}
            glThread?.quitSafely()
            glThread = null
            glHandler = null
        }
    }
}
