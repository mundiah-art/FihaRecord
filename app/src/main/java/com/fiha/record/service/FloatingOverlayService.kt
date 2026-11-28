package com.fiha.record.service

import android.app.*
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.fiha.record.ui.AreaSelectionOverlayView
import com.fiha.record.ui.BubbleEdge
import com.fiha.record.ui.CapturePermissionActivity
import com.fiha.record.ui.FloatingBubbleView
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.*

class FloatingOverlayService : Service(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    companion object {
        const val ACTION_SHOW_BUBBLE = "ACTION_SHOW_BUBBLE"
        const val ACTION_START_RECORDING = "ACTION_START_RECORDING"
        const val ACTION_STOP_RECORDING = "ACTION_STOP_RECORDING"
        const val EXTRA_RESULT_CODE = "EXTRA_RESULT_CODE"
        const val EXTRA_RESULT_DATA = "EXTRA_RESULT_DATA"
        private const val CHANNEL_ID = "fiha_record_service_channel"
        private const val NOTIFICATION_ID = 1001
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private lateinit var windowManager: WindowManager
    private var bubbleComposeView: ComposeView? = null
    private var areaComposeView: ComposeView? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var currentOutputFile: File? = null

    private var isRecording by mutableStateOf(false)
    private var recordingDurationSeconds by mutableLongStateOf(0L)
    private var currentEdge by mutableStateOf(BubbleEdge.LEFT)

    private var screenWidth = 1080
    private var screenHeight = 2400

    private var timerHandler: Handler? = null
    private var timerRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)

        when (intent?.action) {
            ACTION_SHOW_BUBBLE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(NOTIFICATION_ID, buildNotification("FihaRecord Siap"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(NOTIFICATION_ID, buildNotification("FihaRecord Siap"))
                }
                showFloatingBubble()
            }
            ACTION_START_RECORDING -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
                }

                if (resultCode == Activity.RESULT_OK && data != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIFICATION_ID, buildNotification("Merekam Layar..."), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    } else {
                        startForeground(NOTIFICATION_ID, buildNotification("Merekam Layar..."))
                    }

                    val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    val proj = projectionManager.getMediaProjection(resultCode, data)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        proj?.registerCallback(object : MediaProjection.Callback() {
                            override fun onStop() {
                                stopCapture()
                            }
                        }, Handler(Looper.getMainLooper()))
                    }
                    mediaProjection = proj

                    startCapture()
                } else {
                    Toast.makeText(this, "Izin rekam layar dibatalkan", Toast.LENGTH_SHORT).show()
                }
            }
            ACTION_STOP_RECORDING -> stopCapture()
        }
        return START_STICKY
    }

    private fun detectEdge(x: Int, y: Int, w: Int, h: Int): BubbleEdge {
        val distLeft = x
        val distRight = (w - x).coerceAtLeast(0)
        val distTop = y
        val distBottom = (h - y).coerceAtLeast(0)

        val minDist = minOf(distLeft, distRight, distTop, distBottom)
        return when (minDist) {
            distTop -> BubbleEdge.TOP
            distBottom -> BubbleEdge.BOTTOM
            distRight -> BubbleEdge.RIGHT
            else -> BubbleEdge.LEFT
        }
    }

    private fun dpToPx(dp: Float): Int {
        val density = resources.displayMetrics.density
        return (dp * density).toInt()
    }

    private fun alignGravityForEdge(edge: BubbleEdge) {
        when (edge) {
            BubbleEdge.RIGHT -> {
                // Di sisi kanan layar: Kunci gravity ke TOP or END/RIGHT!
                // Dengan ini, saat menu melebar ke kiri, bulatan di sebelah kanan TETAP 100% DIAM di tepi kanan!
                bubbleParams.gravity = Gravity.TOP or Gravity.END
            }
            BubbleEdge.BOTTOM -> {
                // Di sisi bawah layar: Kunci gravity ke BOTTOM or START!
                // Saat menu melebar ke atas, bulatan di bawah TETAP 100% DIAM di tepi bawah!
                bubbleParams.gravity = Gravity.BOTTOM or Gravity.START
            }
            else -> {
                // Di LEFT atau TOP: Kunci ke TOP or START!
                bubbleParams.gravity = Gravity.TOP or Gravity.START
            }
        }
    }

    private fun showFloatingBubble() {
        if (bubbleComposeView != null) return

        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels

        currentEdge = BubbleEdge.LEFT

        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 10
            y = screenHeight / 3
        }

        bubbleComposeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingOverlayService)
            setViewTreeViewModelStoreOwner(this@FloatingOverlayService)
            setViewTreeSavedStateRegistryOwner(this@FloatingOverlayService)
            setContent {
                FloatingBubbleView(
                    isRecording = isRecording,
                    recordingDurationSeconds = recordingDurationSeconds,
                    currentEdge = currentEdge,
                    onDrag = { dx, dy ->
                        val screenM = DisplayMetrics()
                        windowManager.defaultDisplay.getRealMetrics(screenM)
                        screenWidth = screenM.widthPixels
                        screenHeight = screenM.heightPixels

                        // Hitung koordinat global absolut (X dari kiri, Y dari atas)
                        val currentAbsX = if (bubbleParams.gravity and Gravity.END == Gravity.END) {
                            screenWidth - bubbleParams.x - dpToPx(36f)
                        } else {
                            bubbleParams.x
                        }
                        val currentAbsY = if (bubbleParams.gravity and Gravity.BOTTOM == Gravity.BOTTOM) {
                            screenHeight - bubbleParams.y - dpToPx(36f)
                        } else {
                            bubbleParams.y
                        }

                        val newAbsX = (currentAbsX + dx.toInt()).coerceIn(0, screenWidth - dpToPx(36f))
                        val newAbsY = (currentAbsY + dy.toInt()).coerceIn(0, screenHeight - dpToPx(36f))

                        val newEdge = detectEdge(newAbsX, newAbsY, screenWidth, screenHeight)
                        currentEdge = newEdge
                        alignGravityForEdge(newEdge)

                        if (bubbleParams.gravity and Gravity.END == Gravity.END) {
                            bubbleParams.x = screenWidth - newAbsX - dpToPx(36f)
                        } else {
                            bubbleParams.x = newAbsX
                        }

                        if (bubbleParams.gravity and Gravity.BOTTOM == Gravity.BOTTOM) {
                            bubbleParams.y = screenHeight - newAbsY - dpToPx(36f)
                        } else {
                            bubbleParams.y = newAbsY
                        }

                        windowManager.updateViewLayout(bubbleComposeView, bubbleParams)
                    },
                    onExpandChanged = { _ -> },
                    onStartRecording = {
                        val permIntent = Intent(this@FloatingOverlayService, CapturePermissionActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(permIntent)
                    },
                    onStopRecording = { stopCapture() },
                    onToggleAreaSelect = { showAreaSelectionOverlay() },
                    onClose = { stopSelf() }
                )
            }
        }

        windowManager.addView(bubbleComposeView, bubbleParams)
    }

    private fun showAreaSelectionOverlay() {
        if (areaComposeView != null) return

        val areaParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )

        areaComposeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingOverlayService)
            setViewTreeViewModelStoreOwner(this@FloatingOverlayService)
            setViewTreeSavedStateRegistryOwner(this@FloatingOverlayService)
            setContent {
                AreaSelectionOverlayView(
                    onDismiss = { hideAreaSelectionOverlay() },
                    onStartRecordingArea = { x, y, w, h ->
                        hideAreaSelectionOverlay()
                        val permIntent = Intent(this@FloatingOverlayService, CapturePermissionActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(permIntent)
                    }
                )
            }
        }

        windowManager.addView(areaComposeView, areaParams)
    }

    private fun hideAreaSelectionOverlay() {
        areaComposeView?.let {
            windowManager.removeView(it)
            areaComposeView = null
        }
    }

    private fun startCapture() {
        val proj = mediaProjection
        if (proj == null) {
            Toast.makeText(this, "MediaProjection tidak valid", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val metrics = DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(metrics)

            val captureWidth = (metrics.widthPixels / 2) * 2
            val captureHeight = (metrics.heightPixels / 2) * 2

            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val tempFile = File(cacheDir, "temp_FihaRecord_$timeStamp.mp4")
            currentOutputFile = tempFile

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setOutputFile(tempFile.absolutePath)
            recorder.setVideoSize(captureWidth, captureHeight)
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            recorder.setVideoEncodingBitRate(6 * 1000 * 1000)
            recorder.setVideoFrameRate(30)
            recorder.prepare()
            mediaRecorder = recorder

            virtualDisplay = proj.createVirtualDisplay(
                "FihaRecordDisplay",
                captureWidth, captureHeight, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface, null, null
            )

            recorder.start()
            isRecording = true
            startTimer()
            Toast.makeText(this, "Mulai merekam layar...", Toast.LENGTH_SHORT).show()
        } catch (e: Throwable) {
            e.printStackTrace()
            val err = e.message ?: e.javaClass.simpleName
            Toast.makeText(this, "Gagal mulai rekam: $err", Toast.LENGTH_LONG).show()
            stopCapture()
        }
    }

    private fun startTimer() {
        recordingDurationSeconds = 0L
        timerHandler = Handler(Looper.getMainLooper())
        timerRunnable = object : Runnable {
            override fun run() {
                if (isRecording) {
                    recordingDurationSeconds++
                    timerHandler?.postDelayed(this, 1000)
                }
            }
        }
        timerHandler?.postDelayed(timerRunnable!!, 1000)
    }

    private fun stopTimer() {
        timerRunnable?.let { timerHandler?.removeCallbacks(it) }
        timerHandler = null
        timerRunnable = null
    }

    private fun stopCapture() {
        if (!isRecording && mediaRecorder == null) return
        stopTimer()
        try {
            mediaRecorder?.stop()
            mediaRecorder?.reset()
        } catch (_: Exception) {}
        mediaRecorder?.release()
        mediaRecorder = null

        virtualDisplay?.release()
        virtualDisplay = null

        mediaProjection?.stop()
        mediaProjection = null
        isRecording = false

        val fileToSave = currentOutputFile
        if (fileToSave != null && fileToSave.exists() && fileToSave.length() > 0) {
            saveVideoToPublicGallery(fileToSave)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, buildNotification("FihaRecord Siap"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        }
    }

    private fun saveVideoToPublicGallery(file: File) {
        val fileName = "FihaRecord_${System.currentTimeMillis()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/FihaRecord")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val resolver = contentResolver
        val uri: Uri? = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)

        if (uri != null) {
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(file).use { input ->
                        input.copyTo(out)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                file.delete()
                Toast.makeText(this, "Rekaman tersimpan di Galeri!", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this, "Gagal simpan ke Galeri: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun buildNotification(content: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("FihaRecord")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FihaRecord Background Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopCapture()
        bubbleComposeView?.let { windowManager.removeView(it) }
        hideAreaSelectionOverlay()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
