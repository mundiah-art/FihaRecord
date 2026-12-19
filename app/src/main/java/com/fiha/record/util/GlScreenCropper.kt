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
 * Hardware-Accelerated OpenGL ES 2.0 Real-Time Video Cropper + GPU CAS & Unsharp Shader.
 * Menerima frame full-screen dari VirtualDisplay (MediaProjection) melalui inputSurface,
 * lalu memotong (crop) sekaligus menerapkan filter AMD FidelityFX CAS (Contrast Adaptive Sharpening)
 * dan Unsharp Mask secara real-time di GPU langsung ke Surface H.264 Hardware Encoder
 * (100% Zero Post-Processing & Tanpa Encode Ulang setelah selesai rekam!).
 */
class GlScreenCropper(
    private val fullWidth: Int,
    private val fullHeight: Int,
    cropX: Int,
    cropY: Int,
    cropW: Int,
    cropH: Int,
    private val outWidth: Int = cropW,
    private val outHeight: Int = cropH,
    casPercent: Int = 0,
    unsharpPercent: Int = 0,
    vibrancePercent: Int = 0,
    contrastPercent: Int = 0,
    denoisePercent: Int = 0,
    isMirrored: Boolean = false,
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
    private var uTexelSizeLoc: Int = 0
    private var uCasStrengthLoc: Int = 0
    private var uUnsharpAmountLoc: Int = 0
    private var uVibranceStrengthLoc: Int = 0
    private var uContrastStrengthLoc: Int = 0
    private var uDenoiseStrengthLoc: Int = 0

    private val stMatrix = FloatArray(16)
    private lateinit var vertexBuffer: FloatBuffer
    private lateinit var texCoordBuffer: FloatBuffer

    // Normalized crop coordinates [0..1]
    // Jika isMirrored = true, tukar koordinat uLeft <-> uRight sehingga gambar otomatis terbalik kanan-kiri (Zero Cost di GPU!)
    private val rawULeft = (cropX.toFloat() / fullWidth.toFloat()).coerceIn(0f, 1f)
    private val rawURight = ((cropX + cropW).toFloat() / fullWidth.toFloat()).coerceIn(0f, 1f)
    private val uLeft = if (isMirrored) rawURight else rawULeft
    private val uRight = if (isMirrored) rawULeft else rawURight
    private val vTop = (1f - (cropY.toFloat() / fullHeight.toFloat())).coerceIn(0f, 1f)
    private val vBottom = (1f - ((cropY + cropH).toFloat() / fullHeight.toFloat())).coerceIn(0f, 1f)

    // Normalized filter strengths:
    // casStrength: 0.0 .. 1.0 (di mana 90% = cas=0.9 seperti di FFmpeg)
    // unsharpAmount: 0.0 .. 2.0 (di mana 60% = 1.2 seperti unsharp=5:5:1.2 di FFmpeg)
    // vibranceStrength: 0.0 .. 0.45 (dengan Skin-Tone & Anti-Yellow Guard agar kulit/lampu tidak pernah menguning)
    // contrastStrength: 0.0 .. 0.28 (S-curve clarity & contrast boost lembut)
    // denoiseStrength: 0.0 .. 1.0 (edge-preserving bilateral surface denoise & deband)
    private val casStrength: Float = (casPercent.coerceIn(0, 100) / 100f)
    private val unsharpAmount: Float = (unsharpPercent.coerceIn(0, 100) / 100f) * 2.0f
    private val vibranceStrength: Float = (vibrancePercent.coerceIn(0, 100) / 100f) * 0.45f
    private val contrastStrength: Float = (contrastPercent.coerceIn(0, 100) / 100f) * 0.28f
    private val denoiseStrength: Float = (denoisePercent.coerceIn(0, 100) / 100f)

    private val repaintRunnable = object : Runnable {
        override fun run() {
            // Hanya bantu repaint apabila layar sedang benar-benar diam lebih dari 250ms (4 fps floor)
            // Sehingga detik awal tidak pernah lag/beku, dan saat layar diam baterai/file tetap hemat!
            drawLastFrame()
            glHandler?.postDelayed(this, 250L)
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
        var initError: Throwable? = null
        handler.post {
            try {
                initGl()
            } catch (t: Throwable) {
                initError = t
            } finally {
                latch.countDown()
            }
        }
        latch.await()
        initError?.let {
            release()
            throw it
        }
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

        // Real-Time GPU Fragment Shader:
        // 1. Bilateral Surface Denoise & Deband (hqdn3d / deband equivalent)
        // 2. AMD FidelityFX CAS (Contrast Adaptive Sharpening)
        // 3. Unsharp Mask (3x3 Gaussian detail boost)
        // 4. EQ / Curves S-Curve Contrast & Micro-Clarity
        // 5. Smart Vibrance (mengangkat saturasi warna kain tanpa merusak skin tone)
        val fragmentShaderCode = """
            #extension GL_OES_EGL_image_external : require
            precision highp float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            uniform vec2 uTexelSize;
            uniform float uCasStrength;
            uniform float uUnsharpAmount;
            uniform float uVibranceStrength;
            uniform float uContrastStrength;
            uniform float uDenoiseStrength;

            float getLuma(vec3 rgb) {
                return dot(rgb, vec3(0.2126, 0.7152, 0.0722));
            }

            void main() {
                vec3 c = texture2D(sTexture, vTexCoord).rgb;
                bool needSpatial = (uCasStrength > 0.001 || uUnsharpAmount > 0.001 || uDenoiseStrength > 0.001);

                vec3 result = c;

                if (needSpatial) {
                    vec3 n  = texture2D(sTexture, vTexCoord + vec2(0.0, -uTexelSize.y)).rgb;
                    vec3 s  = texture2D(sTexture, vTexCoord + vec2(0.0,  uTexelSize.y)).rgb;
                    vec3 w  = texture2D(sTexture, vTexCoord + vec2(-uTexelSize.x, 0.0)).rgb;
                    vec3 e  = texture2D(sTexture, vTexCoord + vec2( uTexelSize.x, 0.0)).rgb;
                    vec3 nw = texture2D(sTexture, vTexCoord + vec2(-uTexelSize.x, -uTexelSize.y)).rgb;
                    vec3 ne = texture2D(sTexture, vTexCoord + vec2( uTexelSize.x, -uTexelSize.y)).rgb;
                    vec3 sw = texture2D(sTexture, vTexCoord + vec2(-uTexelSize.x,  uTexelSize.y)).rgb;
                    vec3 se = texture2D(sTexture, vTexCoord + vec2( uTexelSize.x,  uTexelSize.y)).rgb;

                    // 1. Edge-Preserving Bilateral Smooth Denoise / Deband (menghaluskan grain di area rata, menjaga tepi tetap tajam)
                    if (uDenoiseStrength > 0.001) {
                        float thresh = mix(0.02, 0.14, uDenoiseStrength);
                        float wN  = clamp(1.0 - length(n  - c) / thresh, 0.0, 1.0);
                        float wS  = clamp(1.0 - length(s  - c) / thresh, 0.0, 1.0);
                        float wW  = clamp(1.0 - length(w  - c) / thresh, 0.0, 1.0);
                        float wE  = clamp(1.0 - length(e  - c) / thresh, 0.0, 1.0);
                        float wNW = clamp(1.0 - length(nw - c) / thresh, 0.0, 1.0) * 0.7;
                        float wNE = clamp(1.0 - length(ne - c) / thresh, 0.0, 1.0) * 0.7;
                        float wSW = clamp(1.0 - length(sw - c) / thresh, 0.0, 1.0) * 0.7;
                        float wSE = clamp(1.0 - length(se - c) / thresh, 0.0, 1.0) * 0.7;

                        float sumW = 1.0 + (wN + wS + wW + wE + wNW + wNE + wSW + wSE) * uDenoiseStrength;
                        vec3 denoised = (
                            c +
                            (n * wN + s * wS + w * wW + e * wE + nw * wNW + ne * wNE + sw * wSW + se * wSE) * uDenoiseStrength
                        ) / sumW;
                        result = denoised;
                    }

                    // 2. AMD FidelityFX Contrast Adaptive Sharpening (CAS)
                    if (uCasStrength > 0.001) {
                        float lC  = getLuma(result);
                        float lN  = getLuma(n);
                        float lS  = getLuma(s);
                        float lW  = getLuma(w);
                        float lE  = getLuma(e);
                        float lNW = getLuma(nw);
                        float lNE = getLuma(ne);
                        float lSW = getLuma(sw);
                        float lSE = getLuma(se);

                        float minL = min(lC, min(min(lN, lS), min(lW, lE)));
                        minL += min(minL, min(min(lNW, lNE), min(lSW, lSE)));

                        float maxL = max(lC, max(max(lN, lS), max(lW, lE)));
                        maxL += max(maxL, max(max(lNW, lNE), max(lSW, lSE)));

                        float amp = clamp(min(minL, 2.0 - maxL) / max(maxL, 0.0001), 0.0, 1.0);
                        amp = sqrt(amp);

                        float peak = -1.0 / mix(8.0, 5.0, uCasStrength);
                        float wght = amp * peak;
                        float rcpWeight = 1.0 / (1.0 + 4.0 * wght);

                        result = clamp((result + (n + s + w + e) * wght) * rcpWeight, 0.0, 1.0);
                    }

                    // 3. Unsharp Mask (Gaussian 3x3 high-frequency detail boost)
                    if (uUnsharpAmount > 0.001) {
                        vec3 blur = (
                            result * 4.0 +
                            (n + s + w + e) * 2.0 +
                            (nw + ne + sw + se)
                        ) / 16.0;
                        vec3 detail = result - blur;
                        result = clamp(result + detail * uUnsharpAmount, 0.0, 1.0);
                    }
                }

                // 4. EQ / Curves S-Curve Contrast & Clarity Boost
                if (uContrastStrength > 0.001) {
                    vec3 sCurve = result * result * (3.0 - 2.0 * result);
                    result = clamp(mix(result, sCurve, uContrastStrength), 0.0, 1.0);
                }

                // 5. Smart Vibrance dengan Skin-Tone & Anti-Yellow Warmth Guard
                // (Menaikkan warna kain/produk tanpa membuat wajah/kulit atau lampu ruangan menjadi kuning/oranye)
                if (uVibranceStrength > 0.001) {
                    float luma = getLuma(result);
                    float maxC = max(result.r, max(result.g, result.b));
                    float minC = min(result.r, min(result.g, result.b));
                    float sat = maxC - minC;

                    // Deteksi spektrum Kuning / Oranye / Skin-Tone (R & G tinggi, sedangkan B rendah)
                    float yellowWarmth = clamp((min(result.r, result.g) - result.b) * 3.0, 0.0, 1.0);
                    float skinRedOrange = clamp((result.r - result.g) * 2.2, 0.0, 1.0) * clamp((result.g - result.b) * 2.2, 0.0, 1.0);
                    // Proteksi hingga 85% pada spektrum kuning/kulit agar tidak pernah menguning
                    float skinYellowGuard = 1.0 - max(yellowWarmth * 0.85, skinRedOrange * 0.85);

                    float amt = (1.0 - sat) * uVibranceStrength * skinYellowGuard;
                    vec3 boosted = mix(vec3(luma), result, 1.0 + amt);
                    // Kunci kanal Biru agar tidak turun terhadap Merah/Hijau (mencegah yellow cast)
                    boosted.b = max(boosted.b, result.b);
                    result = clamp(boosted, 0.0, 1.0);
                }

                gl_FragColor = vec4(result, 1.0);
            }
        """.trimIndent()

        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexShaderCode)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderCode)

        programHandle = GLES20.glCreateProgram()
        GLES20.glAttachShader(programHandle, vShader)
        GLES20.glAttachShader(programHandle, fShader)
        GLES20.glLinkProgram(programHandle)

        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(programHandle, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(programHandle)
            GLES20.glDeleteProgram(programHandle)
            programHandle = 0
            throw RuntimeException("GL program link gagal: $log")
        }
        GLES20.glDeleteShader(vShader)
        GLES20.glDeleteShader(fShader)

        aPositionLoc = GLES20.glGetAttribLocation(programHandle, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(programHandle, "aTexCoord")
        uSTMatrixLoc = GLES20.glGetUniformLocation(programHandle, "uSTMatrix")
        uTexelSizeLoc = GLES20.glGetUniformLocation(programHandle, "uTexelSize")
        uCasStrengthLoc = GLES20.glGetUniformLocation(programHandle, "uCasStrength")
        uUnsharpAmountLoc = GLES20.glGetUniformLocation(programHandle, "uUnsharpAmount")
        uVibranceStrengthLoc = GLES20.glGetUniformLocation(programHandle, "uVibranceStrength")
        uContrastStrengthLoc = GLES20.glGetUniformLocation(programHandle, "uContrastStrength")
        uDenoiseStrengthLoc = GLES20.glGetUniformLocation(programHandle, "uDenoiseStrength")

        // Upload uniform konstan sekali saja di initGl() agar tidak perlu diulang tiap frame
        GLES20.glUseProgram(programHandle)
        GLES20.glUniform2f(
            uTexelSizeLoc,
            1.0f / fullWidth.coerceAtLeast(1).toFloat(),
            1.0f / fullHeight.coerceAtLeast(1).toFloat()
        )
        GLES20.glUniform1f(uCasStrengthLoc, casStrength)
        GLES20.glUniform1f(uUnsharpAmountLoc, unsharpAmount)
        GLES20.glUniform1f(uVibranceStrengthLoc, vibranceStrength)
        GLES20.glUniform1f(uContrastStrengthLoc, contrastStrength)
        GLES20.glUniform1f(uDenoiseStrengthLoc, denoiseStrength)

        val vertices = floatArrayOf(
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
        )
        val texCoords = floatArrayOf(
            uLeft,  vBottom,
            uRight, vBottom,
            uLeft,  vTop,
            uRight, vTop
        )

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
            glHandler?.postDelayed(repaintRunnable, 250L)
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
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("GL shader compile gagal: $log")
        }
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
