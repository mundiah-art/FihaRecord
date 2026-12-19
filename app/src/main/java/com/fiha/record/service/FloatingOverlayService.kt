package com.fiha.record.service

import android.animation.ValueAnimator
import android.app.*
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.fiha.record.data.SettingsRepository
import com.fiha.record.data.VideoResolutionOption
import com.fiha.record.ui.AreaSelectionOverlayView
import com.fiha.record.ui.BubbleEdge
import com.fiha.record.ui.CapturePermissionActivity
import com.fiha.record.ui.ExpandedMenuWindowView
import com.fiha.record.ui.FloatingTerminalLogWindowView
import com.fiha.record.ui.MainBubbleWindowView
import com.fiha.record.ui.SettingsActivity
import com.fiha.record.util.AutoClipProcessor
import com.fiha.record.util.GlScreenCropper
import com.fiha.record.util.MediaCodecAvRecorder
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt

class FloatingOverlayService : Service(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    companion object {
        const val ACTION_SHOW_BUBBLE = "ACTION_SHOW_BUBBLE"
        const val ACTION_START_RECORDING = "ACTION_START_RECORDING"
        const val ACTION_STOP_RECORDING = "ACTION_STOP_RECORDING"
        const val EXTRA_RESULT_CODE = "EXTRA_RESULT_CODE"
        const val EXTRA_RESULT_DATA = "EXTRA_RESULT_DATA"
        private const val CHANNEL_ID = "fiha_record_service_channel"
        private const val NOTIFICATION_ID = 1001

        private const val PREFS_NAME = "fiha_record_prefs"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_BUBBLE_EDGE = "bubble_edge"
    }

    private fun saveBubblePosition(x: Int, y: Int, edge: BubbleEdge) {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_BUBBLE_X, x)
            .putInt(KEY_BUBBLE_Y, y)
            .putString(KEY_BUBBLE_EDGE, edge.name)
            .apply()
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private lateinit var windowManager: WindowManager
    private lateinit var settingsRepo: SettingsRepository

    // WINDOW 1: Khusus untuk Bulatan Utama (Ukuran tetap, TIDAK PERNAH BERUBAH saat expand!)
    private var mainBubbleView: ComposeView? = null
    private lateinit var mainBubbleParams: WindowManager.LayoutParams

    // WINDOW 2: Khusus untuk Menu Expand (Muncul terpisah di samping Window 1)
    private var menuPopupView: ComposeView? = null
    private lateinit var menuPopupParams: WindowManager.LayoutParams
    private var isMenuExpanded = false

    // WINDOW 3: Khusus untuk Overlay Pemilihan Area
    private var areaComposeView: ComposeView? = null

    // WINDOW 4: Khusus untuk Floating Terminal Log Console (bisa di-minimize & dibuka kapan saja)
    private var terminalLogView: ComposeView? = null
    private lateinit var terminalLogParams: WindowManager.LayoutParams
    private val autoClipLogs = mutableStateListOf<String>()

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var avRecorder: MediaCodecAvRecorder? = null
    private var glCropper: GlScreenCropper? = null
    private var currentOutputFile: File? = null
    private var isStoppingCapture: Boolean = false

    // Koordinat area yang dipilih pengguna (null jika belum memilih / full screen)
    private var selectedCropX: Int = 0
    private var selectedCropY: Int = 0
    private var selectedCropW: Int = 0
    private var selectedCropH: Int = 0
    private var hasCustomArea: Boolean = false

    private var isRecording by mutableStateOf(false)
    private var isProcessingAutoClip by mutableStateOf(false)
    private var autoClipStatusText by mutableStateOf("")
    private var countdownRemaining by mutableIntStateOf(0)
    private var recordingDurationSeconds by mutableLongStateOf(0L)
    private var currentEdge by mutableStateOf(BubbleEdge.LEFT)

    private var timerHandler: Handler? = null
    private var timerRunnable: Runnable? = null
    private var countdownHandler: Handler? = null
    private var countdownRunnable: Runnable? = null
    private var trashHandler: Handler? = null
    private var trashRunnable: Runnable? = null
    private var snapAnimator: ValueAnimator? = null

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        settingsRepo = SettingsRepository(this)
        createNotificationChannel()
        startAutoTrashWatcher()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        processExpiredAutoTrashFiles()

        when (intent?.action) {
            ACTION_SHOW_BUBBLE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(NOTIFICATION_ID, buildNotification("FihaRecord Siap"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(NOTIFICATION_ID, buildNotification("FihaRecord Siap"))
                }
                showMainBubbleWindow()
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

                    beginCountdownOrStartCapture()
                } else {
                    Toast.makeText(this, "Izin rekam layar dibatalkan", Toast.LENGTH_SHORT).show()
                }
            }
            ACTION_STOP_RECORDING -> stopCapture()
        }
        return START_STICKY
    }

    private fun beginCountdownOrStartCapture() {
        hideMenuPopupWindow()
        cancelCountdown()

        val countdownSec = settingsRepo.countdownSeconds
        if (countdownSec <= 0) {
            startCapture()
            return
        }

        countdownRemaining = countdownSec
        countdownHandler = Handler(Looper.getMainLooper())
        countdownRunnable = object : Runnable {
            override fun run() {
                if (countdownRemaining > 1) {
                    countdownRemaining--
                    countdownHandler?.postDelayed(this, 1000)
                } else {
                    countdownRemaining = 0
                    startCapture()
                }
            }
        }
        countdownHandler?.postDelayed(countdownRunnable!!, 1000)
    }

    private fun cancelCountdown() {
        countdownRunnable?.let { countdownHandler?.removeCallbacks(it) }
        countdownHandler = null
        countdownRunnable = null
        countdownRemaining = 0
    }

    private fun detectEdge(x: Int, y: Int, w: Int, h: Int): BubbleEdge {
        val bubbleSize = dpToPx(36f)
        val maxX = (w - bubbleSize).coerceAtLeast(1)
        val maxY = (h - bubbleSize).coerceAtLeast(1)

        val distLeft = x.coerceAtLeast(0)
        val distRight = (maxX - x).coerceAtLeast(0)
        val distTop = y.coerceAtLeast(0)
        val distBottom = (maxY - dpToPx(48f) - y).coerceAtLeast(0)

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
        return (dp * density).roundToInt()
    }

    private fun snapToNearestEdge() {
        val view = mainBubbleView ?: return
        snapAnimator?.cancel()

        val screenM = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(screenM)
        val w = screenM.widthPixels
        val h = screenM.heightPixels

        val bubbleSize = dpToPx(36f)
        val margin = dpToPx(6f)
        val bottomMargin = dpToPx(36f)

        val startX = mainBubbleParams.x
        val startY = mainBubbleParams.y

        val edge = detectEdge(startX, startY, w, h)
        currentEdge = edge

        val targetX: Int
        val targetY: Int

        when (edge) {
            BubbleEdge.LEFT -> {
                targetX = margin
                targetY = startY.coerceIn(margin, h - bubbleSize - bottomMargin)
            }
            BubbleEdge.RIGHT -> {
                targetX = w - bubbleSize - margin
                targetY = startY.coerceIn(margin, h - bubbleSize - bottomMargin)
            }
            BubbleEdge.TOP -> {
                targetX = startX.coerceIn(margin, w - bubbleSize - margin)
                targetY = margin
            }
            BubbleEdge.BOTTOM -> {
                targetX = startX.coerceIn(margin, w - bubbleSize - margin)
                targetY = h - bubbleSize - bottomMargin
            }
        }

        // Simpan posisi dan tepi terakhir secara permanen
        saveBubblePosition(targetX, targetY, edge)

        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val fraction = anim.animatedValue as Float
                mainBubbleParams.x = (startX + (targetX - startX) * fraction).roundToInt()
                mainBubbleParams.y = (startY + (targetY - startY) * fraction).roundToInt()
                try {
                    windowManager.updateViewLayout(view, mainBubbleParams)
                } catch (_: Exception) {}
            }
            start()
        }
    }

    private fun showMainBubbleWindow() {
        if (mainBubbleView != null) return

        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val bubbleSize = dpToPx(36f)
        val margin = dpToPx(6f)
        val bottomMargin = dpToPx(36f)

        val defaultX = margin
        val defaultY = metrics.heightPixels / 3

        val savedX = prefs.getInt(KEY_BUBBLE_X, defaultX)
            .coerceIn(0, (metrics.widthPixels - bubbleSize).coerceAtLeast(1))
        val savedY = prefs.getInt(KEY_BUBBLE_Y, defaultY)
            .coerceIn(0, (metrics.heightPixels - bubbleSize - bottomMargin).coerceAtLeast(1))
        val savedEdgeName = prefs.getString(KEY_BUBBLE_EDGE, null)
        val restoredEdge = BubbleEdge.entries.find { it.name == savedEdgeName }
            ?: detectEdge(savedX, savedY, metrics.widthPixels, metrics.heightPixels)

        mainBubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
        }

        currentEdge = restoredEdge

        mainBubbleView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingOverlayService)
            setViewTreeViewModelStoreOwner(this@FloatingOverlayService)
            setViewTreeSavedStateRegistryOwner(this@FloatingOverlayService)
            setContent {
                MainBubbleWindowView(
                    isRecording = isRecording,
                    isProcessingAutoClip = isProcessingAutoClip,
                    autoClipStatusText = autoClipStatusText,
                    countdownRemaining = countdownRemaining,
                    recordingDurationSeconds = recordingDurationSeconds,
                    currentEdge = currentEdge,
                    onToggleExpand = {
                        if (isMenuExpanded) {
                            hideMenuPopupWindow()
                        } else {
                            showMenuPopupWindow()
                        }
                    },
                    onToggleTerminalLog = {
                        toggleTerminalLogWindow()
                    },
                    onStopRecording = { stopCapture() },
                    onDrag = { dx, dy ->
                        snapAnimator?.cancel()
                        if (isMenuExpanded) {
                            hideMenuPopupWindow()
                        }
                        val screenM = DisplayMetrics()
                        windowManager.defaultDisplay.getRealMetrics(screenM)

                        val bSize = dpToPx(36f)
                        mainBubbleParams.x = (mainBubbleParams.x + dx.roundToInt()).coerceIn(0, screenM.widthPixels - bSize)
                        mainBubbleParams.y = (mainBubbleParams.y + dy.roundToInt()).coerceIn(0, screenM.heightPixels - bSize)

                        currentEdge = detectEdge(mainBubbleParams.x, mainBubbleParams.y, screenM.widthPixels, screenM.heightPixels)
                        windowManager.updateViewLayout(mainBubbleView, mainBubbleParams)
                    },
                    onDragEnd = {
                        snapToNearestEdge()
                    }
                )
            }
        }

        windowManager.addView(mainBubbleView, mainBubbleParams)
    }

    private fun showMenuPopupWindow() {
        if (menuPopupView != null || isRecording || countdownRemaining > 0) return

        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)

        val bx = mainBubbleParams.x
        val by = mainBubbleParams.y

        currentEdge = detectEdge(bx, by, metrics.widthPixels, metrics.heightPixels)

        val bubbleSize = dpToPx(36f)
        val gap = dpToPx(12f)
        // 4 tombol (Crop, Terminal Log, Settings, Close)
        val menuVertWidth = dpToPx(44f)
        val menuVertHeight = dpToPx(160f)
        val menuHorizWidth = dpToPx(160f)
        val menuHorizHeight = dpToPx(44f)

        val (menuX, menuY) = when (currentEdge) {
            BubbleEdge.LEFT -> {
                val mx = bx + bubbleSize + gap
                val my = (by + (bubbleSize - menuVertHeight) / 2).coerceIn(dpToPx(8f), metrics.heightPixels - menuVertHeight - dpToPx(24f))
                Pair(mx, my)
            }
            BubbleEdge.RIGHT -> {
                val mx = (bx - menuVertWidth - gap).coerceAtLeast(dpToPx(8f))
                val my = (by + (bubbleSize - menuVertHeight) / 2).coerceIn(dpToPx(8f), metrics.heightPixels - menuVertHeight - dpToPx(24f))
                Pair(mx, my)
            }
            BubbleEdge.TOP -> {
                val mx = (bx + (bubbleSize - menuHorizWidth) / 2).coerceIn(dpToPx(8f), metrics.widthPixels - menuHorizWidth - dpToPx(8f))
                val my = by + bubbleSize + gap
                Pair(mx, my)
            }
            BubbleEdge.BOTTOM -> {
                val mx = (bx + (bubbleSize - menuHorizWidth) / 2).coerceIn(dpToPx(8f), metrics.widthPixels - menuHorizWidth - dpToPx(8f))
                val my = (by - menuHorizHeight - gap).coerceAtLeast(dpToPx(8f))
                Pair(mx, my)
            }
        }

        menuPopupParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = menuX
            y = menuY
        }

        menuPopupView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingOverlayService)
            setViewTreeViewModelStoreOwner(this@FloatingOverlayService)
            setViewTreeSavedStateRegistryOwner(this@FloatingOverlayService)
            setContent {
                ExpandedMenuWindowView(
                    currentEdge = currentEdge,
                    onToggleAreaSelect = {
                        hideMenuPopupWindow()
                        showAreaSelectionOverlay()
                    },
                    onToggleTerminalLog = {
                        hideMenuPopupWindow()
                        toggleTerminalLogWindow()
                    },
                    onOpenSettings = {
                        hideMenuPopupWindow()
                        val settingsIntent = Intent(this@FloatingOverlayService, SettingsActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(settingsIntent)
                    },
                    onClose = {
                        hideMenuPopupWindow()
                        stopSelf()
                    }
                )
            }
        }

        windowManager.addView(menuPopupView, menuPopupParams)
        isMenuExpanded = true
    }

    private fun hideMenuPopupWindow() {
        menuPopupView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
            menuPopupView = null
        }
        isMenuExpanded = false
    }

    private fun toggleTerminalLogWindow() {
        if (terminalLogView != null) {
            hideTerminalLogWindow()
        } else {
            showTerminalLogWindow()
        }
    }

    private fun showTerminalLogWindow() {
        if (terminalLogView != null) return

        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)

        val winW = dpToPx(330f)
        val winH = dpToPx(250f)

        terminalLogParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((metrics.widthPixels - winW) / 2).coerceAtLeast(dpToPx(8f))
            y = ((metrics.heightPixels - winH) / 3).coerceAtLeast(dpToPx(24f))
        }

        terminalLogView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingOverlayService)
            setViewTreeViewModelStoreOwner(this@FloatingOverlayService)
            setViewTreeSavedStateRegistryOwner(this@FloatingOverlayService)
            setContent {
                FloatingTerminalLogWindowView(
                    logs = autoClipLogs,
                    isRunning = isProcessingAutoClip,
                    statusText = autoClipStatusText,
                    onMinimize = { hideTerminalLogWindow() },
                    onClear = { autoClipLogs.clear() },
                    onDrag = { dx, dy ->
                        val screenM = DisplayMetrics()
                        windowManager.defaultDisplay.getRealMetrics(screenM)
                        terminalLogParams.x = (terminalLogParams.x + dx.roundToInt())
                            .coerceIn(0, (screenM.widthPixels - dpToPx(120f)).coerceAtLeast(1))
                        terminalLogParams.y = (terminalLogParams.y + dy.roundToInt())
                            .coerceIn(0, (screenM.heightPixels - dpToPx(80f)).coerceAtLeast(1))
                        try {
                            windowManager.updateViewLayout(terminalLogView, terminalLogParams)
                        } catch (_: Exception) {}
                    }
                )
            }
        }

        windowManager.addView(terminalLogView, terminalLogParams)
    }

    private fun hideTerminalLogWindow() {
        terminalLogView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
            terminalLogView = null
        }
    }

    private fun appendTerminalLog(line: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            autoClipLogs.add(line)
            if (autoClipLogs.size > 400) {
                autoClipLogs.removeAt(0)
            }
        } else {
            Handler(Looper.getMainLooper()).post {
                autoClipLogs.add(line)
                if (autoClipLogs.size > 400) {
                    autoClipLogs.removeAt(0)
                }
            }
        }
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
                        selectedCropX = x
                        selectedCropY = y
                        selectedCropW = w
                        selectedCropH = h
                        hasCustomArea = true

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
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
            areaComposeView = null
        }
    }

    private fun startCapture() {
        hideMenuPopupWindow()
        val proj = mediaProjection
        if (proj == null) {
            Toast.makeText(this, "MediaProjection tidak valid", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val metrics = DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(metrics)

            val fullWidth = (metrics.widthPixels / 2) * 2
            val fullHeight = (metrics.heightPixels / 2) * 2

            // Ambil pengaturan Video & Audio
            val resOption = settingsRepo.videoResolution
            val scaleFactor = when (resOption) {
                VideoResolutionOption.NATIVE -> 1.0f
                VideoResolutionOption.FHD_1080P -> (1080f / fullWidth.coerceAtLeast(1)).coerceAtMost(1.0f)
                VideoResolutionOption.HD_720P -> (720f / fullWidth.coerceAtLeast(1)).coerceAtMost(1.0f)
                VideoResolutionOption.SD_480P -> (480f / fullWidth.coerceAtLeast(1)).coerceAtMost(1.0f)
            }

            val cropX: Int
            val cropY: Int
            val cropW: Int
            val cropH: Int
            val videoWidth: Int
            val videoHeight: Int

            if (hasCustomArea && selectedCropW >= 100 && selectedCropH >= 100) {
                cropX = selectedCropX.coerceIn(0, fullWidth - 100)
                cropY = selectedCropY.coerceIn(0, fullHeight - 100)
                cropW = selectedCropW.coerceAtMost(fullWidth - cropX)
                cropH = selectedCropH.coerceAtMost(fullHeight - cropY)
                videoWidth = (((cropW * scaleFactor).roundToInt() / 2) * 2).coerceAtLeast(160)
                videoHeight = (((cropH * scaleFactor).roundToInt() / 2) * 2).coerceAtLeast(160)
            } else {
                cropX = 0
                cropY = 0
                cropW = fullWidth
                cropH = fullHeight
                videoWidth = (((fullWidth * scaleFactor).roundToInt() / 2) * 2).coerceAtLeast(160)
                videoHeight = (((fullHeight * scaleFactor).roundToInt() / 2) * 2).coerceAtLeast(160)
            }

            val bitrateBps = settingsRepo.videoBitrateMbps * 1_000_000
            val fps = settingsRepo.videoFps
            val audioMode = settingsRepo.audioMode
            val casPct = settingsRepo.videoCasPercent
            val unsharpPct = settingsRepo.videoUnsharpPercent
            val vibrancePct = settingsRepo.videoVibrancePercent
            val contrastPct = settingsRepo.videoContrastPercent
            val denoisePct = settingsRepo.videoDenoisePercent
            val mirrorEnabled = settingsRepo.isVideoMirrorEnabled
            val useGlPipeline = hasCustomArea || mirrorEnabled || casPct > 0 || unsharpPct > 0 || vibrancePct > 0 || contrastPct > 0 || denoisePct > 0

            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val tempFile = File(cacheDir, "temp_FihaRecord_$timeStamp.mp4")
            currentOutputFile = tempFile

            val recorder = MediaCodecAvRecorder(
                outputFile = tempFile,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
                videoBitrateBps = bitrateBps,
                videoFps = fps,
                audioMode = audioMode,
                mediaProjection = proj
            )
            recorder.prepare()
            avRecorder = recorder

            val encSurface = recorder.inputSurface
                ?: throw IllegalStateException("Gagal membuat Encoder Surface")

            val targetSurface = if (useGlPipeline) {
                val cropper = GlScreenCropper(
                    fullWidth = fullWidth,
                    fullHeight = fullHeight,
                    cropX = cropX,
                    cropY = cropY,
                    cropW = cropW,
                    cropH = cropH,
                    outWidth = videoWidth,
                    outHeight = videoHeight,
                    casPercent = casPct,
                    unsharpPercent = unsharpPct,
                    vibrancePercent = vibrancePct,
                    contrastPercent = contrastPct,
                    denoisePercent = denoisePct,
                    isMirrored = mirrorEnabled,
                    encoderSurface = encSurface
                )
                glCropper = cropper
                cropper.inputSurface ?: encSurface
            } else {
                encSurface
            }

            val vDisplayWidth = if (useGlPipeline) fullWidth else videoWidth
            val vDisplayHeight = if (useGlPipeline) fullHeight else videoHeight

            recorder.start()

            virtualDisplay = proj.createVirtualDisplay(
                "FihaRecordDisplay",
                vDisplayWidth, vDisplayHeight, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                targetSurface, null, null
            )

            recorder.requestImmediateSyncFrame()
            isRecording = true
            startTimer()
        } catch (e: Throwable) {
            e.printStackTrace()
            val err = e.message ?: e.javaClass.simpleName
            Toast.makeText(this, "Gagal mulai rekam: $err", Toast.LENGTH_LONG).show()
            stopCapture()
        }
    }

    private fun startTimer() {
        recordingDurationSeconds = 0L
        val maxTimedSeconds = if (settingsRepo.isTimedRecordingEnabled) {
            settingsRepo.getTimedRecordingTotalSeconds()
        } else {
            0L
        }

        timerHandler = Handler(Looper.getMainLooper())
        timerRunnable = object : Runnable {
            override fun run() {
                if (isRecording) {
                    recordingDurationSeconds++
                    if (maxTimedSeconds > 0L && recordingDurationSeconds >= maxTimedSeconds) {
                        stopCapture()
                    } else {
                        timerHandler?.postDelayed(this, 1000)
                    }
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
        if (isStoppingCapture) return
        cancelCountdown()
        if (!isRecording && avRecorder == null) {
            val proj = mediaProjection
            mediaProjection = null
            try { proj?.stop() } catch (_: Exception) {}
            return
        }
        isStoppingCapture = true
        try {
            stopTimer()

            virtualDisplay?.release()
            virtualDisplay = null

            glCropper?.release()
            glCropper = null

            avRecorder?.stopAndRelease()
            avRecorder = null

            isRecording = false

            // Ambil dan kosongkan currentOutputFile SEBELUM mediaProjection.stop()
            // agar callback onStop() Android 14 tidak memicu stopCapture() kedua kalinya pada file yang sama!
            val fileToSave = currentOutputFile
            currentOutputFile = null

            val proj = mediaProjection
            mediaProjection = null
            try { proj?.stop() } catch (_: Exception) {}

            if (fileToSave != null && fileToSave.exists() && fileToSave.length() > 0) {
                if (settingsRepo.isAutoClipEnabled) {
                    // Pindahkan ke nama file unik tersendiri supaya 100% aman selama worker berjalan
                    val workerFile = File(cacheDir, "autoclip_input_${System.currentTimeMillis()}.mp4")
                    val moved = if (fileToSave.renameTo(workerFile)) workerFile else fileToSave
                    runLiveAutoClipWorkflow(moved)
                } else {
                    saveVideoToPublicGallery(fileToSave)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, buildNotification("FihaRecord Siap"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            }
        } finally {
            isStoppingCapture = false
        }
    }

    private fun runLiveAutoClipWorkflow(rawFile: File) {
        val mainHandler = Handler(Looper.getMainLooper())
        isProcessingAutoClip = true
        autoClipStatusText = "1/5 Audio..."
        autoClipLogs.clear()
        appendTerminalLog("$ autoclip --input ${rawFile.name}")
        updateServiceNotification("AutoClip [1/5]: Mengekstrak Audio...")

        if (settingsRepo.isAutoClipAutoOpenTerminalEnabled) {
            showTerminalLogWindow()
        }

        Thread({
            try {
                val processor = AutoClipProcessor(this@FloatingOverlayService, settingsRepo)
                val result = processor.processVideo(
                    sourceVideo = rawFile,
                    listener = object : AutoClipProcessor.ProgressListener {
                        override fun onStepProgress(step: Int, totalSteps: Int, label: String, detail: String) {
                            mainHandler.post {
                                autoClipStatusText = label
                                updateServiceNotification("AutoClip [$step/$totalSteps]: $detail")
                            }
                        }

                        override fun onLog(line: String) {
                            appendTerminalLog(line)
                        }
                    }
                )

                rawFile.delete()
                mainHandler.post {
                    isProcessingAutoClip = false
                    autoClipStatusText = ""
                    updateServiceNotification("FihaRecord Siap")
                    val clipCount = result.savedUris.size
                    val captionMsg = if (settingsRepo.isAutoClipCopyCaptionEnabled) " & Caption disalin ke Gboard!" else "!"
                    Toast.makeText(
                        this@FloatingOverlayService,
                        "AutoClip Selesai: $clipCount Klip SLSR tersimpan$captionMsg",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                appendTerminalLog("")
                appendTerminalLog("[GAGAL] ${e.javaClass.simpleName}: ${e.message}")
                appendTerminalLog("[AMAN] Menyimpan video rekaman asli ke Galeri...")
                mainHandler.post {
                    isProcessingAutoClip = false
                    autoClipStatusText = ""
                    updateServiceNotification("FihaRecord Siap")
                    Toast.makeText(
                        this@FloatingOverlayService,
                        "AutoClip gagal (${e.message}), menyimpan video asli ke Galeri...",
                        Toast.LENGTH_LONG
                    ).show()
                    if (rawFile.exists() && rawFile.length() > 0) {
                        saveVideoToPublicGallery(rawFile)
                    }
                }
            }
        }, "FihaAutoClipWorker").start()
    }

    private fun updateServiceNotification(text: String) {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, buildNotification(text))
        } catch (_: Exception) {}
    }

    private fun saveVideoToPublicGallery(file: File) {
        val fileName = "FihaRecord_${System.currentTimeMillis()}.mp4"
        val relativeFolder = settingsRepo.storageSubfolder.ifBlank {
            Environment.DIRECTORY_MOVIES + "/FihaRecord"
        }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, relativeFolder)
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

                if (settingsRepo.isAutoTrashEnabled) {
                    val expireAt = System.currentTimeMillis() + settingsRepo.getTrashRetentionMillis()
                    settingsRepo.scheduleFileForAutoTrash(uri.toString(), expireAt)
                }

                Toast.makeText(this, "Rekaman tersimpan di Galeri ($relativeFolder)!", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this, "Gagal simpan ke Galeri: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startAutoTrashWatcher() {
        trashHandler = Handler(Looper.getMainLooper())
        trashRunnable = object : Runnable {
            override fun run() {
                processExpiredAutoTrashFiles()
                trashHandler?.postDelayed(this, 30_000L)
            }
        }
        trashHandler?.postDelayed(trashRunnable!!, 10_000L)
    }

    private fun processExpiredAutoTrashFiles() {
        val entries = settingsRepo.getTrashEntries()
        if (entries.isEmpty()) return

        val now = System.currentTimeMillis()
        val remaining = mutableListOf<Pair<String, Long>>()

        for ((uriStr, expireAt) in entries) {
            if (now >= expireAt) {
                try {
                    contentResolver.delete(Uri.parse(uriStr), null, null)
                } catch (_: Exception) {}
            } else {
                remaining.add(Pair(uriStr, expireAt))
            }
        }

        if (remaining.size != entries.size) {
            settingsRepo.setTrashEntries(remaining)
        }
    }

    private fun buildNotification(content: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("FihaRecord Studio")
            .setContentText(content)
            .setSmallIcon(com.fiha.record.R.drawable.ic_stat_fiharecord)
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
        snapAnimator?.cancel()
        cancelCountdown()
        trashRunnable?.let { trashHandler?.removeCallbacks(it) }
        if (mainBubbleView != null && ::mainBubbleParams.isInitialized) {
            saveBubblePosition(mainBubbleParams.x, mainBubbleParams.y, currentEdge)
        }
        stopCapture()
        hideMenuPopupWindow()
        hideTerminalLogWindow()
        mainBubbleView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
        }
        hideAreaSelectionOverlay()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
