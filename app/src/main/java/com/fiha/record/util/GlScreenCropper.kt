package com.fiha.record.util

import android.graphics.SurfaceTexture
import android.opengl.*
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Hardware-Accelerated OpenGL ES 2.0 Real-Time Video Cropper.
 * Menerima frame full-screen dari VirtualDisplay (MediaProjection) melalui inputSurface,
 * lalu memotong (crop) sesuai koordinat area (uMin, vMin, uMax, vMax) dan menggambarnya
 * langsung ke outputSurface milik MediaRecorder secara real-time (Zero Post-Processing!).
 */
class GlScreenCropper(
    private val fullWidth: Int,
    private val fullHeight: Int,
    cropX: Int,
    cropY: Int,
    cropW: Int,
    cropH: Int,
    private val encoderSurface: Surface
) : SurfaceTexture.OnFrameAvailableListener {

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var textureId: Int = 0
    private var surfaceTexture: SurfaceTexture? = null
    var inputSurface: Surface? = null
        private set

    private var programHandle: Int = 0
    private var aPositionLoc: Int = 0
    private var aTexCoordLoc: Int = 0
    private var uSTMatrixLoc: Int = 0

    private val stMatrix = FloatArray(16)
    private lateinit var vertexBuffer: FloatBuffer
    private lateinit var texCoordBuffer: FloatBuffer

    // Normalized crop coordinates [0..1]
    private val uLeft = (cropX.toFloat() / fullWidth.toFloat()).coerceIn(0f, 1f)
    private val uRight = ((cropX + cropW).toFloat() / fullWidth.toFloat()).coerceIn(0f, 1f)
    // Di SurfaceTexture Android (dengan stMatrix), sumbu Y dari atas (0) ke bawah (1) atau terbalik tergantung stMatrix.
    // Ketika memakai vertex Quad standar (-1..1) dan stMatrix dari SurfaceTexture:
    // Bottom-Left quad (-1, -1) berpasangan dengan UV (0, 0) yang oleh stMatrix dipetakan ke bagian bawah layar (Y = fullHeight).
    // Top-Left quad (-1, +1) berpasangan dengan UV (0, 1) yang oleh stMatrix dipetakan ke bagian atas layar (Y = 0).
    // Maka:
    // Bagian atas kotak seleksi (cropY) -> vTop = 1f - (cropY / fullHeight)
    // Bagian bawah kotak seleksi (cropY + cropH) -> vBottom = 1f - ((cropY + cropH) / fullHeight)
    private val vTop = (1f - (cropY.toFloat() / fullHeight.toFloat())).coerceIn(0f, 1f)
    private val vBottom = (1f - ((cropY + cropH).toFloat() / fullHeight.toFloat())).coerceIn(0f, 1f)

    private val outWidth = cropW
    private val outHeight = cropH

    private val repaintRunnable = object : Runnable {
        override fun run() {
            drawLastFrame()
            glHandler?.postDelayed(this, 33L)
        }
    }
    private var hasFirstTextureFrame = false

    init {
        val thread = HandlerThread("FihaGlCropperThread")
        thread.start()
        glThread = thread
        val handler = Handler(thread.looper)
        glHandler = handler

        val latch = java.util.concurrent.CountDownLatch(1)
        handler.post {
            initGl()
            latch.countDown()
        }
        latch.await()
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
            0x3142, 1, // EGL_RECORDABLE_ANDROID
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)

        val ctxAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
            EGL14.EGL_NONE
        )
        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)

        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], encoderSurface, surfaceAttribs, 0)

        EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)

        // Setup Shaders
        val vertexShaderCode = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uSTMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uSTMatrix * aTexCoord).xy;
            }
        """.trimIndent()

        val fragmentShaderCode = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vTexCoord);
            }
        """.trimIndent()

        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexShaderCode)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderCode)

        programHandle = GLES20.glCreateProgram()
        GLES20.glAttachShader(programHandle, vShader)
        GLES20.glAttachShader(programHandle, fShader)
        GLES20.glLinkProgram(programHandle)

        aPositionLoc = GLES20.glGetAttribLocation(programHandle, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(programHandle, "aTexCoord")
        uSTMatrixLoc = GLES20.glGetUniformLocation(programHandle, "uSTMatrix")

        // Full viewport quad
        val vertices = floatArrayOf(
            -1f, -1f, // Bottom-Left
             1f, -1f, // Bottom-Right
            -1f,  1f, // Top-Left
             1f,  1f  // Top-Right
        )
        // Cropped UV texture coordinates
        val texCoords = floatArrayOf(
            uLeft,  vBottom, // Bottom-Left
            uRight, vBottom, // Bottom-Right
            uLeft,  vTop,    // Top-Left
            uRight, vTop     // Top-Right
        )

        vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(vertices); position(0) }

        texCoordBuffer = ByteBuffer.allocateDirect(texCoords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(texCoords); position(0) }

        // Buat External OES Texture untuk menangkap VirtualDisplay
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        textureId = textures[0]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        surfaceTexture = SurfaceTexture(textureId).apply {
            setDefaultBufferSize(fullWidth, fullHeight)
            setOnFrameAvailableListener(this@GlScreenCropper, glHandler)
        }
        inputSurface = Surface(surfaceTexture)
    }

    override fun onFrameAvailable(st: SurfaceTexture?) {
        val tex = surfaceTexture ?: return
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return

        try {
            tex.updateTexImage()
            tex.getTransformMatrix(stMatrix)
            hasFirstTextureFrame = true
            renderQuadAndSwap(System.nanoTime())

            glHandler?.removeCallbacks(repaintRunnable)
            glHandler?.postDelayed(repaintRunnable, 40L)
        } catch (_: Exception) {}
    }

    private fun drawLastFrame() {
        if (!hasFirstTextureFrame || eglDisplay == EGL14.EGL_NO_DISPLAY) return
        try {
            renderQuadAndSwap(System.nanoTime())
        } catch (_: Exception) {}
    }

    private fun renderQuadAndSwap(presentationTimeNs: Long) {
        GLES20.glViewport(0, 0, outWidth, outHeight)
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

    private fun compileShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        return shader
    }

    fun release() {
        val handler = glHandler ?: return
        val latch = java.util.concurrent.CountDownLatch(1)
        handler.post {
            try {
                handler.removeCallbacks(repaintRunnable)
                surfaceTexture?.setOnFrameAvailableListener(null)
                inputSurface?.release()
                inputSurface = null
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
                    if (eglSurface != EGL14.EGL_NO_SURFACE) {
                        EGL14.eglDestroySurface(eglDisplay, eglSurface)
                        eglSurface = EGL14.EGL_NO_SURFACE
                    }
                    if (eglContext != EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglDestroyContext(eglDisplay, eglContext)
                        eglContext = EGL14.EGL_NO_CONTEXT
                    }
                    EGL14.eglTerminate(eglDisplay)
                    eglDisplay = EGL14.EGL_NO_DISPLAY
                }
            } catch (_: Exception) {}
            latch.countDown()
        }
        try {
            latch.await(1, java.util.concurrent.TimeUnit.SECONDS)
        } catch (_: Exception) {}
        glThread?.quitSafely()
        glThread = null
        glHandler = null
    }
}
