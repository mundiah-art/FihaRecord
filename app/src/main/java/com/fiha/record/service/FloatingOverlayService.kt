package com.fiha.record.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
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
import com.fiha.record.ui.CapturePermissionActivity
import com.fiha.record.ui.FloatingBubbleView
import java.io.File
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
    
    // State reaktif Compose untuk durasi timer
    private var isRecording by mutableStateOf(false)
    private var recordingDurationSeconds by mutableLongStateOf(0L)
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
                    startCapture(resultCode, data)
                }
            }
            ACTION_STOP_RECORDING -> stopCapture()
        }
        return START_STICKY
    }

    private fun showFloatingBubble() {
        if (bubbleComposeView != null) return

        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 30
            y = 350
        }

        bubbleComposeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingOverlayService)
            setViewTreeViewModelStoreOwner(this@FloatingOverlayService)
            setViewTreeSavedStateRegistryOwner(this@FloatingOverlayService)
            setContent {
                FloatingBubbleView(
                    isRecording = isRecording,
                    recordingDurationSeconds = recordingDurationSeconds,
                    onDrag = { dx, dy ->
                        bubbleParams.x += dx.toInt()
                        bubbleParams.y += dy.toInt()
                        windowManager.updateViewLayout(bubbleComposeView, bubbleParams)
                    },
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

    private fun startCapture(resultCode: Int, data: Intent) {
        try {
            val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = projectionManager.getMediaProjection(resultCode, data)

            val metrics = DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(metrics)

            // Pastikan resolusi genap (h264 requirement)
            val captureWidth = if (metrics.widthPixels % 2 != 0) metrics.widthPixels - 1 else metrics.widthPixels
            val captureHeight = if (metrics.heightPixels % 2 != 0) metrics.heightPixels - 1 else metrics.heightPixels

            val dir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val outputFile = File(dir, "FihaRecord_$timeStamp.mp4")

            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                // Di Android 14, audio opsional; tangani bila izin audio belum diaktifkan
                try {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                } catch (_: Exception) {}
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(outputFile.absolutePath)
                setVideoSize(captureWidth, captureHeight)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                try {
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                } catch (_: Exception) {}
                setVideoEncodingBitRate(6 * 1000 * 1000)
                setVideoFrameRate(30)
                prepare()
            }

            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "FihaRecordDisplay",
                captureWidth, captureHeight, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mediaRecorder?.surface, null, null
            )

            mediaRecorder?.start()
            isRecording = true
            startTimer()
            Toast.makeText(this, "Perekaman dimulai", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Gagal mulai rekam: ${e.message}", Toast.LENGTH_LONG).show()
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
        if (!isRecording) return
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
        Toast.makeText(this, "Rekaman tersimpan di Galeri/Movies", Toast.LENGTH_SHORT).show()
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
