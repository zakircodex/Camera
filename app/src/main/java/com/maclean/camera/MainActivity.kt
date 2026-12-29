package com.maclean.camera

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import android.util.Rational
import android.util.Size
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    companion object {
        private const val PERMISSION_REQUEST_CODE =
            1001

        private const val AUDIO_PERMISSION_REQUEST_CODE =
            1002

        private const val PREFS_NAME =
            "maclean_camera_preferences"

        private const val KEY_USER_NAME =
            "user_name"

        private const val KEY_WORK_AREA =
            "work_area"

        private const val KEY_WATERMARK_SCALE =
            "watermark_scale"

        private const val KEY_WATERMARK_CENTER_X =
            "watermark_center_x"

        private const val KEY_WATERMARK_CENTER_Y =
            "watermark_center_y"

        private const val KEY_WATERMARK_BACKGROUND =
            "watermark_background"

        private const val KEY_LAST_MEDIA_URI =
            "last_media_uri"

        private const val KEY_LAST_MEDIA_MIME =
            "last_media_mime"

        private const val MAX_PENDING_PHOTO_PROCESSES =
            2


        private const val PRIVACY_POLICY_URL =
            "https://macleancamera.blogspot.com/p/privacy-policy-maclean-camera.html"
    }

    private enum class CaptureMode {
        PHOTO,
        VIDEO
    }

    private lateinit var rootContainer: View
    private lateinit var cameraPreview: PreviewView

    private lateinit var watermarkOverlay:
        WatermarkOverlayView

    private lateinit var flashButton:
        ImageButton

    private lateinit var settingsButton:
        ImageButton

    private lateinit var switchCameraButton:
        ImageButton

    private lateinit var galleryButton:
        ImageButton

    private lateinit var photoModeButton:
        TextView

    private lateinit var videoModeButton:
        TextView

    private lateinit var statusText:
        TextView

    private lateinit var modeContainer:
        View

    private lateinit var recordingTimeText:
        TextView

    private lateinit var shutterFlashView:
        View

    private lateinit var captureButton:
        View

    private lateinit var captureInner:
        View

    private lateinit var focusRing:
        View

    private lateinit var locationService:
        LocationService

    private lateinit var imageProcessorExecutor:
        ExecutorService

    private lateinit var videoEffectThread:
        HandlerThread

    private lateinit var videoEffectHandler:
        Handler

    private lateinit var videoWatermarkEffect:
        VideoWatermarkEffect

    private lateinit var zoomDetector:
        ScaleGestureDetector

    private var cameraProvider:
        ProcessCameraProvider? = null

    private var imageCapture:
        ImageCapture? = null

    private var videoCapture:
        VideoCapture<Recorder>? = null

    private var activeCamera:
        Camera? = null

    private var activeRecording:
        Recording? = null

    private var captureMode =
        CaptureMode.PHOTO

    private var lensFacing =
        CameraSelector.LENS_FACING_BACK

    private var flashEnabled =
        false

    private var currentLocationInfo =
        LocationInfo()

    private var watermarkSettings =
        WatermarkSettings()

    private var lastSavedMediaUri:
        Uri? = null

    private var lastSavedMediaMimeType:
        String? = null

    private var lastThumbnailBitmap:
        Bitmap? = null

    private var pendingVideoAfterAudioPermission =
        false

    private var legacyVideoFile:
        File? = null

    private var photoCaptureInProgress =
        false

    private val pendingPhotoProcesses =
        AtomicInteger(0)

    private var exposureMinIndex =
        0

    private var exposureMaxIndex =
        0

    private var currentExposureIndex =
        0

    private var touchDownY =
        0f

    private var exposureGestureStarted =
        false

    private var zoomGestureUsed =
        false

    private var exposureIndexAtTouchDown =
        0

    private val touchSlop by lazy {
        ViewConfiguration
            .get(this)
            .scaledTouchSlop
    }

    private val mainHandler =
        Handler(
            Looper.getMainLooper()
        )

    private val clockRunnable =
        object : Runnable {
            override fun run() {
                updateWatermarkPreview()

                mainHandler.postDelayed(
                    this,
                    1000L
                )
            }
        }

    private val saveWatermarkRunnable =
        Runnable {
            persistWatermarkSettings()
        }

    private val hideStatusRunnable =
        Runnable {
            statusText.visibility =
                View.GONE
        }

    override fun onCreate(
        savedInstanceState: Bundle?
    ) {
        super.onCreate(
            savedInstanceState
        )

        WindowCompat.setDecorFitsSystemWindows(
            window,
            false
        )

        window.statusBarColor =
            Color.TRANSPARENT

        window.navigationBarColor =
            Color.BLACK

        setContentView(
            R.layout.activity_main
        )

        imageProcessorExecutor =
            Executors
                .newSingleThreadExecutor()

        locationService =
            LocationService(this)

        watermarkSettings =
            loadWatermarkSettings()

        videoEffectThread =
            HandlerThread(
                "maclean-video-watermark"
            ).apply {
                start()
            }

        videoEffectHandler =
            Handler(
                videoEffectThread.looper
            )

        videoWatermarkEffect =
            VideoWatermarkEffect(
                context = this,
                handler =
                    videoEffectHandler,
                dataProvider = {
                    createWatermarkData(
                        System.currentTimeMillis()
                    )
                },
                settingsProvider = {
                    watermarkSettings
                },
                onError = {
                    runOnUiThreadIfActive {
                        showStatus(
                            "Video watermark error."
                        )
                    }
                }
            )

        bindViews()
        applySystemBarInsets()
        setupButtons()
        setupWatermarkControls()
        setupCameraGestures()
        updateCaptureModeUi()
        restoreLastMediaThumbnail()

        if (hasCameraPermission()) {
            startCamera()
        }

        if (hasLocationPermission()) {
            loadCurrentLocation()
        }

        requestMissingPermissions()
    }

    private fun bindViews() {
        rootContainer =
            findViewById(
                R.id.rootContainer
            )

        cameraPreview =
            findViewById(
                R.id.cameraPreview
            )

        watermarkOverlay =
            findViewById(
                R.id.watermarkOverlay
            )

        flashButton =
            findViewById(
                R.id.flashButton
            )

        settingsButton =
            findViewById(
                R.id.settingsButton
            )

        switchCameraButton =
            findViewById(
                R.id.switchCameraButton
            )

        galleryButton =
            findViewById(
                R.id.galleryButton
            )

        photoModeButton =
            findViewById(
                R.id.photoModeButton
            )

        videoModeButton =
            findViewById(
                R.id.videoModeButton
            )

        statusText =
            findViewById(
                R.id.statusText
            )

        modeContainer =
            findViewById(
                R.id.modeContainer
            )

        recordingTimeText =
            findViewById(
                R.id.recordingTimeText
            )

        shutterFlashView =
            findViewById(
                R.id.shutterFlashView
            )

        captureButton =
            findViewById(
                R.id.captureButton
            )

        captureInner =
            findViewById(
                R.id.captureInner
            )

        focusRing =
            findViewById(
                R.id.focusRing
            )
    }

    private fun applySystemBarInsets() {
        ViewCompat
            .setOnApplyWindowInsetsListener(
                rootContainer
            ) { view, insets ->

                val systemBars =
                    insets.getInsets(
                        WindowInsetsCompat
                            .Type
                            .systemBars()
                    )

                view.setPadding(
                    systemBars.left,
                    systemBars.top,
                    systemBars.right,
                    systemBars.bottom
                )

                insets
            }

        ViewCompat.requestApplyInsets(
            rootContainer
        )
    }

    private fun setupButtons() {
        flashButton.setOnClickListener {
            toggleFlash()
        }

        settingsButton.setOnClickListener {
            showDetailsDialog()
        }

        switchCameraButton
            .setOnClickListener {
                switchCamera()
            }

        galleryButton
            .setOnClickListener {
                openGallery()
            }

        photoModeButton
            .setOnClickListener {
                setCaptureMode(
                    CaptureMode.PHOTO
                )
            }

        videoModeButton
            .setOnClickListener {
                setCaptureMode(
                    CaptureMode.VIDEO
                )
            }

        captureButton
            .setOnClickListener {
                when (captureMode) {
                    CaptureMode.PHOTO ->
                        takeWatermarkedPhoto()

                    CaptureMode.VIDEO ->
                        toggleVideoRecording()
                }
            }
    }

    private fun setupWatermarkControls() {
        watermarkOverlay
            .setWatermarkSettings(
                watermarkSettings
            )

        watermarkOverlay
            .onSettingsChanged = {
                    changedSettings ->

                watermarkSettings =
                    changedSettings

                mainHandler
                    .removeCallbacks(
                        saveWatermarkRunnable
                    )

                mainHandler
                    .postDelayed(
                        saveWatermarkRunnable,
                        160L
                    )
            }

        updateWatermarkPreview()
    }

    @Suppress("ClickableViewAccessibility")
    private fun setupCameraGestures() {
        zoomDetector =
            ScaleGestureDetector(
                this,
                object :
                    ScaleGestureDetector
                        .SimpleOnScaleGestureListener() {

                    override fun onScaleBegin(
                        detector:
                            ScaleGestureDetector
                    ): Boolean {
                        zoomGestureUsed =
                            true

                        return activeCamera != null
                    }

                    override fun onScale(
                        detector:
                            ScaleGestureDetector
                    ): Boolean {
                        val camera =
                            activeCamera
                                ?: return false

                        val zoomState =
                            camera.cameraInfo
                                .zoomState
                                .value
                                ?: return false

                        val targetZoom =
                            (
                                zoomState.zoomRatio *
                                    detector.scaleFactor
                            ).coerceIn(
                                zoomState
                                    .minZoomRatio,
                                zoomState
                                    .maxZoomRatio
                            )

                        camera.cameraControl
                            .setZoomRatio(
                                targetZoom
                            )

                        return true
                    }
                }
            )

        cameraPreview.setOnTouchListener {
                view,
                event ->

            zoomDetector.onTouchEvent(
                event
            )

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDownY =
                        event.y

                    exposureGestureStarted =
                        false

                    zoomGestureUsed =
                        false

                    exposureIndexAtTouchDown =
                        currentExposureIndex

                    true
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    zoomGestureUsed =
                        true

                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (
                        event.pointerCount == 1 &&
                        !zoomDetector.isInProgress &&
                        !zoomGestureUsed
                    ) {
                        val deltaY =
                            touchDownY -
                                event.y

                        if (
                            !exposureGestureStarted &&
                            abs(deltaY) >
                            touchSlop * 1.5f
                        ) {
                            exposureGestureStarted =
                                true
                        }

                        if (
                            exposureGestureStarted
                        ) {
                            changeExposureBySwipe(
                                deltaY
                            )
                        }
                    }

                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (
                        !exposureGestureStarted &&
                        !zoomGestureUsed
                    ) {
                        view.performClick()

                        focusAt(
                            event.x,
                            event.y
                        )
                    }

                    true
                }

                MotionEvent.ACTION_CANCEL ->
                    true

                else ->
                    false
            }
        }
    }

    private fun changeExposureBySwipe(
        deltaY: Float
    ) {
        if (
            exposureMinIndex ==
            exposureMaxIndex
        ) {
            return
        }

        val camera =
            activeCamera ?: return

        val totalRange =
            exposureMaxIndex -
                exposureMinIndex

        val normalized =
            deltaY /
                cameraPreview
                    .height
                    .coerceAtLeast(1)

        val deltaIndex =
            (
                normalized *
                    totalRange *
                    0.35f
            ).roundToInt()

        val requestedIndex =
            (
                exposureIndexAtTouchDown +
                    deltaIndex
            ).coerceIn(
                exposureMinIndex,
                exposureMaxIndex
            )

        if (
            requestedIndex ==
            currentExposureIndex
        ) {
            return
        }

        currentExposureIndex =
            requestedIndex

        camera.cameraControl
            .setExposureCompensationIndex(
                requestedIndex
            )
    }

    private fun focusAt(
        x: Float,
        y: Float
    ) {
        val camera =
            activeCamera ?: return

        val point =
            cameraPreview
                .meteringPointFactory
                .createPoint(
                    x,
                    y
                )

        val action =
            FocusMeteringAction
                .Builder(
                    point,
                    FocusMeteringAction
                        .FLAG_AF or
                        FocusMeteringAction
                            .FLAG_AE
                )
                .setAutoCancelDuration(
                    3,
                    TimeUnit.SECONDS
                )
                .build()

        camera.cameraControl
            .startFocusAndMetering(
                action
            )

        showFocusRing(
            x,
            y
        )
    }

    private fun showFocusRing(
        x: Float,
        y: Float
    ) {
        val half =
            focusRing.width
                .takeIf {
                    it > 0
                }
                ?.div(2f)
                ?: 32f

        focusRing.x =
            x - half

        focusRing.y =
            y - half

        focusRing.alpha =
            1f

        focusRing.visibility =
            View.VISIBLE

        focusRing.animate()
            .cancel()

        focusRing.animate()
            .alpha(0f)
            .setStartDelay(550L)
            .setDuration(350L)
            .withEndAction {
                focusRing.visibility =
                    View.GONE
            }
            .start()
    }

    private fun configureExposure(
        camera: Camera
    ) {
        val state =
            camera.cameraInfo
                .exposureState

        val range =
            state
                .exposureCompensationRange

        exposureMinIndex =
            range.lower

        exposureMaxIndex =
            range.upper

        currentExposureIndex =
            0.coerceIn(
                exposureMinIndex,
                exposureMaxIndex
            )

        camera.cameraControl
            .setExposureCompensationIndex(
                currentExposureIndex
            )
    }

    private fun requiredPermissions():
        Array<String> {

        val permissions =
            mutableListOf(
                Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )

        if (
            Build.VERSION.SDK_INT <=
            Build.VERSION_CODES.P
        ) {
            permissions.add(
                Manifest.permission
                    .WRITE_EXTERNAL_STORAGE
            )
        }

        return permissions.toTypedArray()
    }

    private fun requestMissingPermissions() {
        val missing =
            requiredPermissions()
                .filter { permission ->

                    ContextCompat
                        .checkSelfPermission(
                            this,
                            permission
                        ) !=
                        PackageManager
                            .PERMISSION_GRANTED
                }

        if (missing.isNotEmpty()) {
            ActivityCompat
                .requestPermissions(
                    this,
                    missing
                        .toTypedArray(),
                    PERMISSION_REQUEST_CODE
                )
        }
    }

    private fun hasCameraPermission():
        Boolean {

        return ContextCompat
            .checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) ==
            PackageManager
                .PERMISSION_GRANTED
    }

    private fun hasLocationPermission():
        Boolean {

        val fine =
            ContextCompat
                .checkSelfPermission(
                    this,
                    Manifest.permission
                        .ACCESS_FINE_LOCATION
                ) ==
                PackageManager
                    .PERMISSION_GRANTED

        val coarse =
            ContextCompat
                .checkSelfPermission(
                    this,
                    Manifest.permission
                        .ACCESS_COARSE_LOCATION
                ) ==
                PackageManager
                    .PERMISSION_GRANTED

        return fine || coarse
    }

    private fun hasAudioPermission():
        Boolean {

        return ContextCompat
            .checkSelfPermission(
                this,
                Manifest.permission
                    .RECORD_AUDIO
            ) ==
            PackageManager
                .PERMISSION_GRANTED
    }

    private fun startCamera() {
        val future =
            ProcessCameraProvider
                .getInstance(this)

        future.addListener(
            {
                if (
                    isFinishing ||
                    isDestroyed
                ) {
                    return@addListener
                }

                try {
                    cameraProvider =
                        future.get()

                    if (!bindCurrentCameraMode()) {
                        showStatus(
                            "Camera could not start."
                        )
                    }

                } catch (
                    _: Exception
                ) {
                    showStatus(
                        "Camera could not start."
                    )
                }
            },
            ContextCompat
                .getMainExecutor(this)
        )
    }

    private fun bindCurrentCameraMode():
        Boolean {
        val provider =
            cameraProvider ?: return false

        if (
            activeRecording != null
        ) {
            return false
        }

        val rotation =
            cameraPreview
                .display
                ?.rotation
                ?: Surface.ROTATION_0

        val preview =
            Preview.Builder()
                .setTargetRotation(
                    rotation
                )
                .build()

        preview.surfaceProvider =
            cameraPreview
                .surfaceProvider

        val selector =
            CameraSelector.Builder()
                .requireLensFacing(
                    lensFacing
                )
                .build()

        return try {
            activeCamera
                ?.cameraControl
                ?.enableTorch(false)

            provider.unbindAll()

            if (
                captureMode ==
                CaptureMode.PHOTO
            ) {
                val newImageCapture =
                    ImageCapture.Builder()
                        .setCaptureMode(
                            ImageCapture
                                .CAPTURE_MODE_MINIMIZE_LATENCY
                        )
                        .setJpegQuality(
                            96
                        )
                        .setTargetRotation(
                            rotation
                        )
                        .setFlashMode(
                            if (flashEnabled) {
                                ImageCapture
                                    .FLASH_MODE_ON
                            } else {
                                ImageCapture
                                    .FLASH_MODE_OFF
                            }
                        )
                        .build()

                activeCamera =
                    provider
                        .bindToLifecycle(
                            this,
                            selector,
                            preview,
                            newImageCapture
                        )

                imageCapture =
                    newImageCapture

                videoCapture =
                    null

            } else {
                videoWatermarkEffect
                    .refreshSnapshot()

                val qualitySelector =
                    QualitySelector
                        .fromOrderedList(
                            listOf(
                                Quality.FHD,
                                Quality.HD,
                                Quality.SD
                            ),
                            FallbackStrategy
                                .lowerQualityOrHigherThan(
                                    Quality.SD
                                )
                        )

                val recorder =
                    Recorder.Builder()
                        .setQualitySelector(
                            qualitySelector
                        )
                        .build()

                val newVideoCapture =
                    VideoCapture
                        .withOutput(
                            recorder
                        ).apply {
                            targetRotation =
                                rotation
                        }

                /**
                 * The video stream is normally portrait 9:16.
                 * A 45:64 top-aligned viewport keeps its upper 80%
                 * and excludes the lower non-capture area.
                 */
                val videoViewPort =
                    ViewPort.Builder(
                        Rational(
                            CaptureAreaConfig
                                .VIDEO_VIEWPORT_WIDTH,
                            CaptureAreaConfig
                                .VIDEO_VIEWPORT_HEIGHT
                        ),
                        rotation
                    )
                        .setScaleType(
                            ViewPort.FILL_START
                        )
                        .build()

                val useCaseGroup =
                    UseCaseGroup.Builder()
                        .addUseCase(
                            preview
                        )
                        .addUseCase(
                            newVideoCapture
                        )
                        .setViewPort(
                            videoViewPort
                        )
                        .addEffect(
                            videoWatermarkEffect
                                .effect
                        )
                        .build()

                activeCamera =
                    provider
                        .bindToLifecycle(
                            this,
                            selector,
                            useCaseGroup
                        )

                videoCapture =
                    newVideoCapture

                imageCapture =
                    null
            }

            flashEnabled =
                false

            updateFlashButton()

            activeCamera?.let {
                configureExposure(it)
            }

            updateCaptureButtonAvailability()
            true

        } catch (
            _: Exception
        ) {
            provider.unbindAll()

            activeCamera =
                null

            imageCapture =
                null

            videoCapture =
                null

            false
        }
    }

    private fun setCaptureMode(
        newMode: CaptureMode
    ) {
        if (
            activeRecording != null
        ) {
            showStatus(
                "Stop recording first."
            )

            return
        }

        if (photoCaptureInProgress) {
            showStatus(
                "Photo capture is still in progress."
            )

            return
        }

        if (
            captureMode ==
            newMode
        ) {
            return
        }

        val previousMode =
            captureMode

        captureMode =
            newMode

        flashEnabled =
            false

        updateCaptureModeUi()

        if (!bindCurrentCameraMode()) {
            captureMode =
                previousMode

            updateCaptureModeUi()
            bindCurrentCameraMode()

            showStatus(
                if (
                    newMode ==
                    CaptureMode.VIDEO
                ) {
                    "Video mode is unavailable on this device."
                } else {
                    "Photo mode is unavailable."
                }
            )
        }
    }

    private fun updateCaptureModeUi() {
        val photoActive =
            captureMode ==
                CaptureMode.PHOTO

        photoModeButton
            .setBackgroundResource(
                if (photoActive) {
                    R.drawable
                        .bg_mode_active
                } else {
                    R.drawable
                        .bg_mode_inactive
                }
            )

        videoModeButton
            .setBackgroundResource(
                if (!photoActive) {
                    R.drawable
                        .bg_mode_active
                } else {
                    R.drawable
                        .bg_mode_inactive
                }
            )

        photoModeButton
            .setTextColor(
                Color.WHITE
            )

        videoModeButton
            .setTextColor(
                Color.WHITE
            )

        captureInner
            .setBackgroundResource(
                if (photoActive) {
                    R.drawable
                        .bg_capture_inner
                } else {
                    R.drawable
                        .bg_video_inner
                }
            )
        updateCaptureButtonAvailability()
    }

    private fun loadCurrentLocation() {
        locationService
            .fetchCurrentLocation(
                onSuccess = { info ->
                    if (
                        isFinishing ||
                        isDestroyed
                    ) {
                        return@fetchCurrentLocation
                    }

                    currentLocationInfo =
                        info

                    updateWatermarkPreview()
                    videoWatermarkEffect
                        .refreshSnapshot()
                },
                onFailure = {
                    if (
                        isFinishing ||
                        isDestroyed
                    ) {
                        return@fetchCurrentLocation
                    }

                    currentLocationInfo =
                        LocationInfo()

                    updateWatermarkPreview()
                    videoWatermarkEffect
                        .refreshSnapshot()
                }
            )
    }

    private fun createWatermarkData(
        capturedAtMillis: Long
    ): WatermarkData {
        return WatermarkData(
            userName =
                getSavedName(),
            workArea =
                getSavedWorkArea(),
            area =
                currentLocationInfo
                    .area,
            city =
                currentLocationInfo
                    .city,
            state =
                currentLocationInfo
                    .state,
            country =
                currentLocationInfo
                    .country,
            capturedAtMillis =
                capturedAtMillis
        )
    }

    private fun updateWatermarkPreview() {
        watermarkOverlay
            .setWatermarkData(
                createWatermarkData(
                    System.currentTimeMillis()
                )
            )

        watermarkOverlay
            .setWatermarkSettings(
                watermarkSettings
            )
    }

    private fun takeWatermarkedPhoto() {
        val capture =
            imageCapture

        if (capture == null) {
            showStatus(
                "Photo mode is not ready."
            )

            return
        }

        if (
            photoCaptureInProgress ||
            pendingPhotoProcesses.get() >=
            MAX_PENDING_PHOTO_PROCESSES
        ) {
            showStatus(
                "Please wait for the current photo to save."
            )

            return
        }

        val capturedAt =
            System.currentTimeMillis()

        val capturedSettings =
            watermarkSettings.copy()

        val tempPhoto =
            try {
                File.createTempFile(
                    "maclean_capture_",
                    ".jpg",
                    cacheDir
                )

            } catch (
                _: Exception
            ) {
                showStatus(
                    "Storage is unavailable."
                )

                return
            }

        photoCaptureInProgress =
            true

        updateCaptureButtonAvailability()
        playShutterFeedback()

        try {
            capture.takePicture(
                ImageCapture
                    .OutputFileOptions
                    .Builder(
                        tempPhoto
                    )
                    .build(),
                ContextCompat
                    .getMainExecutor(this),
                object :
                    ImageCapture
                        .OnImageSavedCallback {

                    override fun onImageSaved(
                        outputFileResults:
                        ImageCapture
                            .OutputFileResults
                    ) {
                        pendingPhotoProcesses
                            .incrementAndGet()

                        finishPhotoUi()

                        showStatus(
                            "Photo captured."
                        )

                        processAndSavePhoto(
                            tempPhoto,
                            createWatermarkData(
                                capturedAt
                            ),
                            capturedSettings
                        )
                    }

                    override fun onError(
                        exception:
                            ImageCaptureException
                    ) {
                        tempPhoto.delete()
                        finishPhotoUi()

                        showStatus(
                            "Photo capture failed."
                        )
                    }
                }
            )

        } catch (
            _: Exception
        ) {
            tempPhoto.delete()
            finishPhotoUi()

            showStatus(
                "Photo capture failed."
            )
        }
    }

    private fun processAndSavePhoto(
        tempPhoto: File,
        data: WatermarkData,
        settings:
            WatermarkSettings
    ) {
        if (
            imageProcessorExecutor
                .isShutdown
        ) {
            pendingPhotoProcesses
                .decrementAndGet()

            tempPhoto.delete()
            return
        }

        imageProcessorExecutor
            .execute {

                var bitmap:
                    Bitmap? = null

                try {
                    bitmap =
                        WatermarkProcessor
                            .createWatermarkedBitmap(
                                applicationContext,
                                tempPhoto,
                                data,
                                settings
                            )

                    val savedUri =
                        saveBitmapToGallery(
                            bitmap,
                            data
                                .capturedAtMillis
                        )

                    lastSavedMediaUri =
                        savedUri

                    lastSavedMediaMimeType =
                        "image/jpeg"

                    rememberLastMedia(
                        savedUri,
                        "image/jpeg"
                    )

                    tempPhoto.delete()

                    runOnUiThreadIfActive {
                        updateGalleryThumbnail(
                            savedUri,
                            isVideo = false
                        )

                        showStatus(
                            "Photo saved."
                        )
                    }

                } catch (
                    error: Exception
                ) {
                    tempPhoto.delete()

                    runOnUiThreadIfActive {
                        showStatus(
                            error.message
                                ?: "Could not save photo."
                        )
                    }

                } finally {
                    bitmap?.recycle()

                    pendingPhotoProcesses
                        .decrementAndGet()

                    runOnUiThreadIfActive {
                        updateCaptureButtonAvailability()
                    }
                }
            }
    }

    private fun finishPhotoUi() {
        photoCaptureInProgress =
            false

        updateCaptureButtonAvailability()
    }

    private fun updateCaptureButtonAvailability() {
        val enabled =
            when (captureMode) {
                CaptureMode.PHOTO ->
                    !photoCaptureInProgress &&
                        pendingPhotoProcesses.get() <
                        MAX_PENDING_PHOTO_PROCESSES

                CaptureMode.VIDEO ->
                    true
            }

        captureButton.isEnabled =
            enabled

        captureButton.alpha =
            if (enabled) {
                1f
            } else {
                0.72f
            }
    }

    private fun toggleVideoRecording() {
        val recording =
            activeRecording

        if (recording != null) {
            recording.stop()

            showStatus(
                "Saving video...",
                0L
            )

            return
        }

        if (!hasAudioPermission()) {
            pendingVideoAfterAudioPermission =
                true

            ActivityCompat
                .requestPermissions(
                    this,
                    arrayOf(
                        Manifest.permission
                            .RECORD_AUDIO
                    ),
                    AUDIO_PERMISSION_REQUEST_CODE
                )

            return
        }

        startVideoRecording(
            withAudio = true
        )
    }

    private fun startVideoRecording(
        withAudio: Boolean
    ) {
        val capture =
            videoCapture

        if (capture == null) {
            showStatus(
                "Video mode is not ready."
            )

            return
        }

        val fileName =
            SimpleDateFormat(
                "'Maclean_'yyyyMMdd_HHmmss_SSS'.mp4'",
                Locale.US
            ).format(Date())

        legacyVideoFile =
            null

        videoWatermarkEffect
            .refreshSnapshot()

        try {
            val pendingRecording =
                if (
                    Build.VERSION.SDK_INT >=
                    Build.VERSION_CODES.Q
                ) {
                    val values =
                        ContentValues().apply {
                            put(
                                MediaStore.Video
                                    .Media
                                    .DISPLAY_NAME,
                                fileName
                            )

                            put(
                                MediaStore.Video
                                    .Media
                                    .MIME_TYPE,
                                "video/mp4"
                            )

                            put(
                                MediaStore.Video
                                    .Media
                                    .RELATIVE_PATH,
                                "${Environment.DIRECTORY_MOVIES}/MacleanCamera"
                            )
                        }

                    capture.output
                        .prepareRecording(
                            this,
                            MediaStoreOutputOptions
                                .Builder(
                                    contentResolver,
                                    MediaStore.Video
                                        .Media
                                        .EXTERNAL_CONTENT_URI
                                )
                                .setContentValues(
                                    values
                                )
                                .build()
                        )

                } else {
                    val directory =
                        File(
                            Environment
                                .getExternalStoragePublicDirectory(
                                    Environment
                                        .DIRECTORY_MOVIES
                                ),
                            "MacleanCamera"
                        )

                    if (
                        !directory.exists() &&
                        !directory.mkdirs()
                    ) {
                        error(
                            "Video folder could not be created."
                        )
                    }

                    val file =
                        File(
                            directory,
                            fileName
                        )

                    legacyVideoFile =
                        file

                    capture.output
                        .prepareRecording(
                            this,
                            FileOutputOptions
                                .Builder(file)
                                .build()
                        )
                }

            val configuredRecording =
                if (withAudio) {
                    pendingRecording
                        .withAudioEnabled()
                } else {
                    pendingRecording
                }

            activeRecording =
                configuredRecording.start(
                    ContextCompat
                        .getMainExecutor(this)
                ) { event ->

                    when (event) {
                        is VideoRecordEvent
                            .Start -> {
                            setRecordingUi(
                                recording = true
                            )
                        }

                        is VideoRecordEvent
                            .Status -> {
                            if (
                                !isFinishing &&
                                !isDestroyed
                            ) {
                                val seconds =
                                    event.recordingStats
                                        .recordedDurationNanos /
                                        1_000_000_000L

                                recordingTimeText.text =
                                    "REC " +
                                        String.format(
                                            Locale.US,
                                            "%02d:%02d",
                                            seconds / 60,
                                            seconds % 60
                                        )
                            }
                        }

                        is VideoRecordEvent
                            .Finalize -> {

                            activeRecording =
                                null

                            if (
                                !isFinishing &&
                                !isDestroyed
                            ) {
                                setRecordingUi(
                                    recording = false
                                )
                            }

                            if (event.hasError()) {
                                val failedUri =
                                    event.outputResults
                                        .outputUri

                                if (
                                    failedUri !=
                                    Uri.EMPTY
                                ) {
                                    runCatching {
                                        contentResolver
                                            .delete(
                                                failedUri,
                                                null,
                                                null
                                            )
                                    }
                                }

                                legacyVideoFile
                                    ?.delete()

                                runOnUiThreadIfActive {
                                    showStatus(
                                        "Video recording failed."
                                    )
                                }

                            } else {
                                val outputUri =
                                    event.outputResults
                                        .outputUri

                                if (
                                    outputUri !=
                                    Uri.EMPTY
                                ) {
                                    lastSavedMediaUri =
                                        outputUri

                                    lastSavedMediaMimeType =
                                        "video/mp4"

                                    rememberLastMedia(
                                        outputUri,
                                        "video/mp4"
                                    )

                                    runOnUiThreadIfActive {
                                        updateGalleryThumbnail(
                                            outputUri,
                                            isVideo = true
                                        )

                                        showStatus(
                                            "Video saved."
                                        )
                                    }

                                } else {
                                    val legacyFile =
                                        legacyVideoFile

                                    if (
                                        legacyFile !=
                                        null
                                    ) {
                                        MediaScannerConnection
                                            .scanFile(
                                                applicationContext,
                                                arrayOf(
                                                    legacyFile
                                                        .absolutePath
                                                ),
                                                arrayOf(
                                                    "video/mp4"
                                                )
                                            ) {
                                                    _,
                                                    uri ->

                                                if (
                                                    uri != null
                                                ) {
                                                    lastSavedMediaUri =
                                                        uri

                                                    lastSavedMediaMimeType =
                                                        "video/mp4"

                                                    rememberLastMedia(
                                                        uri,
                                                        "video/mp4"
                                                    )

                                                    runOnUiThreadIfActive {
                                                        updateGalleryThumbnail(
                                                            uri,
                                                            isVideo = true
                                                        )

                                                        showStatus(
                                                            "Video saved."
                                                        )
                                                    }
                                                } else {
                                                    runOnUiThreadIfActive {
                                                        showStatus(
                                                            "Video saved, but gallery indexing failed."
                                                        )
                                                    }
                                                }
                                            }
                                    }
                                }
                            }

                            legacyVideoFile =
                                null
                        }
                    }
                }

        } catch (
            _: Exception
        ) {
            activeRecording =
                null

            legacyVideoFile
                ?.delete()

            legacyVideoFile =
                null

            setRecordingUi(
                recording = false
            )

            showStatus(
                "Could not start video recording."
            )
        }
    }

    private fun setRecordingUi(
        recording: Boolean
    ) {
        switchCameraButton.isEnabled =
            !recording

        settingsButton.isEnabled =
            !recording

        watermarkOverlay.isEnabled =
            !recording

        photoModeButton.isEnabled =
            !recording

        videoModeButton.isEnabled =
            !recording

        if (recording) {
            captureInner
                .setBackgroundResource(
                    R.drawable
                        .bg_video_recording
                )

            modeContainer.visibility =
                View.GONE

            recordingTimeText.text =
                "REC 00:00"

            recordingTimeText.visibility =
                View.VISIBLE

        } else {
            captureInner
                .setBackgroundResource(
                    if (
                        captureMode ==
                        CaptureMode.VIDEO
                    ) {
                        R.drawable
                            .bg_video_inner
                    } else {
                        R.drawable
                            .bg_capture_inner
                    }
                )

            recordingTimeText.visibility =
                View.GONE

            modeContainer.visibility =
                View.VISIBLE
        }

        updateCaptureButtonAvailability()
    }

    private fun saveBitmapToGallery(
        bitmap: Bitmap,
        capturedAtMillis: Long
    ): Uri {
        val fileName =
            SimpleDateFormat(
                "'Maclean_'yyyyMMdd_HHmmss_SSS'.jpg'",
                Locale.US
            ).format(
                Date(
                    capturedAtMillis
                )
            )

        return if (
            Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.Q
        ) {
            val values =
                ContentValues().apply {
                    put(
                        MediaStore.Images
                            .Media
                            .DISPLAY_NAME,
                        fileName
                    )

                    put(
                        MediaStore.Images
                            .Media
                            .MIME_TYPE,
                        "image/jpeg"
                    )

                    put(
                        MediaStore.Images
                            .Media
                            .RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/MacleanCamera"
                    )

                    put(
                        MediaStore.Images
                            .Media
                            .IS_PENDING,
                        1
                    )
                }

            val uri =
                contentResolver.insert(
                    MediaStore.Images
                        .Media
                        .EXTERNAL_CONTENT_URI,
                    values
                ) ?: error(
                    "Gallery could not create image."
                )

            try {
                contentResolver
                    .openOutputStream(uri)
                    ?.use { output ->

                        if (
                            !bitmap.compress(
                                Bitmap
                                    .CompressFormat
                                    .JPEG,
                                95,
                                output
                            )
                        ) {
                            error(
                                "JPEG encoding failed."
                            )
                        }
                    } ?: error(
                    "Gallery output could not be opened."
                )

                contentResolver.update(
                    uri,
                    ContentValues().apply {
                        put(
                            MediaStore.Images
                                .Media
                                .IS_PENDING,
                            0
                        )
                    },
                    null,
                    null
                )

                uri

            } catch (
                error: Exception
            ) {
                contentResolver.delete(
                    uri,
                    null,
                    null
                )

                throw error
            }

        } else {
            @Suppress("DEPRECATION")
            val directory =
                File(
                    Environment
                        .getExternalStoragePublicDirectory(
                            Environment
                                .DIRECTORY_PICTURES
                        ),
                    "MacleanCamera"
                )

            if (
                !directory.exists() &&
                !directory.mkdirs()
            ) {
                error(
                    "Photo folder could not be created."
                )
            }

            val file =
                File(
                    directory,
                    fileName
                )

            FileOutputStream(file)
                .use { output ->

                    if (
                        !bitmap.compress(
                            Bitmap
                                .CompressFormat
                                .JPEG,
                            95,
                            output
                        )
                    ) {
                        error(
                            "JPEG encoding failed."
                        )
                    }
                }

            scanLegacyMediaFile(
                file,
                "image/jpeg"
            )
        }
    }

    private fun scanLegacyMediaFile(
        file: File,
        mimeType: String
    ): Uri {
        val result =
            AtomicReference<Uri?>()

        val latch =
            CountDownLatch(1)

        MediaScannerConnection
            .scanFile(
                applicationContext,
                arrayOf(
                    file.absolutePath
                ),
                arrayOf(
                    mimeType
                )
            ) {
                    _,
                    uri ->

                result.set(uri)
                latch.countDown()
            }

        if (
            !latch.await(
                8,
                TimeUnit.SECONDS
            )
        ) {
            error(
                "Gallery indexing timed out."
            )
        }

        return result.get()
            ?: error(
                "Gallery could not index the saved media."
            )
    }

    private fun playShutterFeedback() {
        shutterFlashView.animate()
            .cancel()

        shutterFlashView.alpha =
            0.20f

        shutterFlashView.animate()
            .alpha(0f)
            .setDuration(110L)
            .start()
    }

    private fun rememberLastMedia(
        uri: Uri?,
        mimeType: String
    ) {
        if (
            uri == null ||
            uri == Uri.EMPTY
        ) {
            return
        }

        getSharedPreferences(
            PREFS_NAME,
            MODE_PRIVATE
        ).edit()
            .putString(
                KEY_LAST_MEDIA_URI,
                uri.toString()
            )
            .putString(
                KEY_LAST_MEDIA_MIME,
                mimeType
            )
            .apply()
    }

    private fun restoreLastMediaThumbnail() {
        val preferences =
            getSharedPreferences(
                PREFS_NAME,
                MODE_PRIVATE
            )

        val uriValue =
            preferences.getString(
                KEY_LAST_MEDIA_URI,
                null
            ) ?: return

        val mimeType =
            preferences.getString(
                KEY_LAST_MEDIA_MIME,
                null
            ) ?: return

        val uri =
            runCatching {
                Uri.parse(uriValue)
            }.getOrNull()

        if (
            uri == null ||
            mimeType.isBlank()
        ) {
            clearLastMediaReference(
                resetButton = true
            )

            return
        }

        lastSavedMediaUri =
            uri

        lastSavedMediaMimeType =
            mimeType

        updateGalleryThumbnail(
            uri,
            isVideo =
                mimeType.startsWith(
                    "video/"
                )
        )
    }

    private fun updateGalleryThumbnail(
        uri: Uri?,
        isVideo: Boolean
    ) {
        if (
            uri == null ||
            uri == Uri.EMPTY ||
            imageProcessorExecutor
                .isShutdown
        ) {
            return
        }

        try {
            imageProcessorExecutor
                .execute {

                    try {
                        val bitmap =
                            if (
                                Build.VERSION.SDK_INT >=
                                Build.VERSION_CODES.Q
                            ) {
                                contentResolver
                                    .loadThumbnail(
                                        uri,
                                        Size(
                                            240,
                                            240
                                        ),
                                        null
                                    )

                            } else if (isVideo) {
                                MediaMetadataRetriever()
                                    .use {
                                            retriever ->

                                        retriever.setDataSource(
                                            applicationContext,
                                            uri
                                        )

                                        retriever
                                            .getFrameAtTime(
                                                0L,
                                                MediaMetadataRetriever
                                                    .OPTION_CLOSEST_SYNC
                                            )
                                    }

                            } else {
                                contentResolver
                                    .openInputStream(uri)
                                    ?.use {
                                        BitmapFactory
                                            .decodeStream(it)
                                    }
                            }

                        if (bitmap == null) {
                            throw IllegalStateException(
                                "Thumbnail could not be decoded."
                            )
                        }

                        runOnUiThreadIfActive {
                            lastThumbnailBitmap
                                ?.takeIf {
                                    it !== bitmap
                                }
                                ?.recycle()

                            lastThumbnailBitmap =
                                bitmap

                            galleryButton
                                .imageTintList = null

                            galleryButton
                                .setImageBitmap(bitmap)

                            galleryButton
                                .scaleType =
                                ImageView
                                    .ScaleType
                                    .CENTER_CROP

                            galleryButton
                                .setPadding(
                                    0,
                                    0,
                                    0,
                                    0
                                )

                            galleryButton
                                .clipToOutline = true
                        }

                    } catch (
                        _: Exception
                    ) {
                        if (
                            uri ==
                            lastSavedMediaUri
                        ) {
                            clearLastMediaReference(
                                resetButton = true
                            )
                        }
                    }
                }

        } catch (
            _: RuntimeException
        ) {
            // Executor is shutting down.
        }
    }

    private fun clearLastMediaReference(
        resetButton: Boolean
    ) {
        lastSavedMediaUri =
            null

        lastSavedMediaMimeType =
            null

        getSharedPreferences(
            PREFS_NAME,
            MODE_PRIVATE
        ).edit()
            .remove(
                KEY_LAST_MEDIA_URI
            )
            .remove(
                KEY_LAST_MEDIA_MIME
            )
            .apply()

        if (resetButton) {
            runOnUiThreadIfActive {
                lastThumbnailBitmap
                    ?.recycle()

                lastThumbnailBitmap =
                    null

                galleryButton
                    .setImageResource(
                        R.drawable
                            .ic_gallery
                    )

                galleryButton
                    .imageTintList =
                    ColorStateList
                        .valueOf(
                            Color.rgb(
                                27,
                                36,
                                48
                            )
                        )

                galleryButton
                    .setPadding(
                        10,
                        10,
                        10,
                        10
                    )
            }
        }
    }

    private fun switchCamera() {
        if (
            activeRecording != null ||
            photoCaptureInProgress
        ) {
            return
        }

        val provider =
            cameraProvider ?: return

        val previousLens =
            lensFacing

        val newLens =
            if (
                lensFacing ==
                CameraSelector
                    .LENS_FACING_BACK
            ) {
                CameraSelector
                    .LENS_FACING_FRONT
            } else {
                CameraSelector
                    .LENS_FACING_BACK
            }

        val selector =
            CameraSelector.Builder()
                .requireLensFacing(
                    newLens
                )
                .build()

        try {
            if (
                !provider.hasCamera(
                    selector
                )
            ) {
                showStatus(
                    "Camera unavailable."
                )

                return
            }

            lensFacing =
                newLens

            flashEnabled =
                false

            if (!bindCurrentCameraMode()) {
                lensFacing =
                    previousLens

                bindCurrentCameraMode()

                showStatus(
                    "Unable to switch camera."
                )
            }

        } catch (
            _: Exception
        ) {
            lensFacing =
                previousLens

            bindCurrentCameraMode()

            showStatus(
                "Unable to switch camera."
            )
        }
    }

    private fun toggleFlash() {
        val camera =
            activeCamera

        if (camera == null) {
            showStatus(
                "Camera is not ready."
            )

            return
        }

        if (
            !camera.cameraInfo
                .hasFlashUnit()
        ) {
            flashEnabled =
                false

            updateFlashButton()

            showStatus(
                "Flash unavailable."
            )

            return
        }

        flashEnabled =
            !flashEnabled

        if (
            captureMode ==
            CaptureMode.PHOTO
        ) {
            imageCapture
                ?.flashMode =
                if (flashEnabled) {
                    ImageCapture
                        .FLASH_MODE_ON
                } else {
                    ImageCapture
                        .FLASH_MODE_OFF
                }

        } else {
            camera.cameraControl
                .enableTorch(
                    flashEnabled
                )
        }

        updateFlashButton()
    }

    private fun updateFlashButton() {
        flashButton
            .setBackgroundResource(
                if (flashEnabled) {
                    R.drawable
                        .bg_icon_button_active
                } else {
                    R.drawable
                        .bg_icon_button
                }
            )

        flashButton.imageTintList =
            ColorStateList
                .valueOf(
                    Color.WHITE
                )
    }

    private fun showDetailsDialog() {
        val view =
            layoutInflater.inflate(
                R.layout.dialog_details,
                null,
                false
            )

        val nameInput =
            view.findViewById<EditText>(
                R.id.nameInput
            )

        val workAreaInput =
            view.findViewById<EditText>(
                R.id.workAreaInput
            )

        val backgroundSwitch =
            view.findViewById<SwitchCompat>(
                R.id.watermarkBackgroundSwitch
            )

        val resetButton =
            view.findViewById<TextView>(
                R.id.resetWatermarkButton
            )


        val privacyPolicyButton =
            view.findViewById<TextView>(
                R.id.privacyPolicyButton
            )

        val removeButton =
            view.findViewById<TextView>(
                R.id.removeDetailsButton
            )

        val cancelButton =
            view.findViewById<TextView>(
                R.id.cancelDetailsButton
            )

        val saveButton =
            view.findViewById<TextView>(
                R.id.saveDetailsButton
            )

        nameInput.setText(
            getSavedName()
        )

        workAreaInput.setText(
            getSavedWorkArea()
        )

        backgroundSwitch.isChecked =
            watermarkSettings
                .backgroundEnabled

        val dialog =
            AlertDialog.Builder(this)
                .setView(view)
                .create()

        dialog.window
            ?.setBackgroundDrawable(
                ColorDrawable(
                    Color.TRANSPARENT
                )
            )

        dialog.setOnShowListener {
            dialog.window
                ?.setBackgroundDrawable(
                    ColorDrawable(
                        Color.TRANSPARENT
                    )
                )

            dialog.window
                ?.setSoftInputMode(
                    WindowManager
                        .LayoutParams
                        .SOFT_INPUT_ADJUST_RESIZE
                )

            dialog.window
                ?.attributes =
                dialog.window
                    ?.attributes
                    ?.apply {
                        dimAmount =
                            0.38f
                    }

            dialog.window
                ?.addFlags(
                    WindowManager
                        .LayoutParams
                        .FLAG_DIM_BEHIND
                )

            dialog.window
                ?.setLayout(
                    (
                        resources
                            .displayMetrics
                            .widthPixels *
                            0.90f
                    ).toInt(),
                    ViewGroup
                        .LayoutParams
                        .WRAP_CONTENT
                )
        }

        resetButton
            .setOnClickListener {
                watermarkSettings =
                    WatermarkSettings()

                backgroundSwitch
                    .isChecked =
                    watermarkSettings
                        .backgroundEnabled

                persistWatermarkSettings()
                updateWatermarkPreview()

                showStatus(
                    "Watermark reset."
                )
            }

        privacyPolicyButton
            .setOnClickListener {
                try {
                    startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(
                                PRIVACY_POLICY_URL
                            )
                        )
                    )
                } catch (
                    _: ActivityNotFoundException
                ) {
                    showStatus(
                        "No browser app found."
                    )
                } catch (
                    _: Exception
                ) {
                    showStatus(
                        "Unable to open privacy policy."
                    )
                }
            }

        removeButton
            .setOnClickListener {

                getSharedPreferences(
                    PREFS_NAME,
                    MODE_PRIVATE
                ).edit()
                    .remove(
                        KEY_USER_NAME
                    )
                    .remove(
                        KEY_WORK_AREA
                    )
                    .apply()

                updateWatermarkPreview()
                dialog.dismiss()
            }

        cancelButton
            .setOnClickListener {
                dialog.dismiss()
            }

        saveButton
            .setOnClickListener {

                getSharedPreferences(
                    PREFS_NAME,
                    MODE_PRIVATE
                ).edit()
                    .putString(
                        KEY_USER_NAME,
                        nameInput.text
                            .toString()
                            .trim()
                    )
                    .putString(
                        KEY_WORK_AREA,
                        workAreaInput.text
                            .toString()
                            .trim()
                    )
                    .apply()

                watermarkSettings =
                    watermarkSettings.copy(
                        backgroundEnabled =
                            backgroundSwitch
                                .isChecked
                    )

                persistWatermarkSettings()
                updateWatermarkPreview()
                dialog.dismiss()
            }

        dialog.show()
    }

    private fun getSavedName():
        String {

        return getSharedPreferences(
            PREFS_NAME,
            MODE_PRIVATE
        ).getString(
            KEY_USER_NAME,
            ""
        ).orEmpty()
            .trim()
    }

    private fun getSavedWorkArea():
        String {

        return getSharedPreferences(
            PREFS_NAME,
            MODE_PRIVATE
        ).getString(
            KEY_WORK_AREA,
            ""
        ).orEmpty()
            .trim()
    }

    private fun loadWatermarkSettings():
        WatermarkSettings {
        val preferences =
            getSharedPreferences(
                PREFS_NAME,
                MODE_PRIVATE
            )

        return WatermarkSettings(
            scale =
                preferences.getFloat(
                    KEY_WATERMARK_SCALE,
                    WatermarkSettings
                        .DEFAULT_SCALE
                ).coerceIn(
                    WatermarkSettings.MIN_SCALE,
                    WatermarkSettings.MAX_SCALE
                ),
            centerX =
                preferences.getFloat(
                    KEY_WATERMARK_CENTER_X,
                    WatermarkSettings
                        .DEFAULT_CENTER_X
                ).coerceIn(
                    0f,
                    1f
                ),
            centerY =
                preferences.getFloat(
                    KEY_WATERMARK_CENTER_Y,
                    WatermarkSettings
                        .DEFAULT_CENTER_Y
                ).coerceIn(
                    0f,
                    CaptureAreaConfig
                        .BOTTOM_FRACTION
                ),
            backgroundEnabled =
                preferences.getBoolean(
                    KEY_WATERMARK_BACKGROUND,
                    true
                )
        )
    }

    private fun persistWatermarkSettings() {
        getSharedPreferences(
            PREFS_NAME,
            MODE_PRIVATE
        ).edit()
            .putFloat(
                KEY_WATERMARK_SCALE,
                watermarkSettings.scale
            )
            .putFloat(
                KEY_WATERMARK_CENTER_X,
                watermarkSettings.centerX
            )
            .putFloat(
                KEY_WATERMARK_CENTER_Y,
                watermarkSettings.centerY
            )
            .putBoolean(
                KEY_WATERMARK_BACKGROUND,
                watermarkSettings
                    .backgroundEnabled
            )
            .apply()
    }

    private fun showStatus(
        message: String,
        durationMillis: Long =
            1500L
    ) {
        statusText.text =
            message

        statusText.visibility =
            View.VISIBLE

        statusText.removeCallbacks(
            hideStatusRunnable
        )

        if (
            durationMillis > 0L
        ) {
            statusText.postDelayed(
                hideStatusRunnable,
                durationMillis
            )
        }
    }

    private fun startClock() {
        mainHandler
            .removeCallbacks(
                clockRunnable
            )

        mainHandler.post(
            clockRunnable
        )
    }

    private fun openGallery() {
        val uri =
            lastSavedMediaUri

        val mimeType =
            lastSavedMediaMimeType

        if (
            uri == null ||
            uri == Uri.EMPTY ||
            mimeType.isNullOrBlank()
        ) {
            openGenericGallery()
            return
        }

        try {
            val intent =
                Intent(
                    Intent.ACTION_VIEW
                ).apply {
                    setDataAndType(
                        uri,
                        mimeType
                    )

                    clipData =
                        ClipData
                            .newRawUri(
                                "Maclean media",
                                uri
                            )

                    addFlags(
                        Intent
                            .FLAG_GRANT_READ_URI_PERMISSION
                    )
                }

            startActivity(intent)

        } catch (
            _: Exception
        ) {
            clearLastMediaReference(
                resetButton = true
            )

            openGenericGallery()
        }
    }

    private fun openGenericGallery() {
        try {
            val galleryIntent =
                Intent(
                    Intent.ACTION_VIEW,
                    MediaStore.Images
                        .Media
                        .EXTERNAL_CONTENT_URI
                ).apply {
                    type =
                        "image/*"
                }

            startActivity(
                galleryIntent
            )

        } catch (
            _: ActivityNotFoundException
        ) {
            showStatus(
                "No gallery app found."
            )
        }
    }

    private fun runOnUiThreadIfActive(
        action: () -> Unit
    ) {
        if (
            isFinishing ||
            isDestroyed
        ) {
            return
        }

        runOnUiThread {
            if (
                !isFinishing &&
                !isDestroyed
            ) {
                action()
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions:
            Array<out String>,
        grantResults:
            IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        when (requestCode) {
            PERMISSION_REQUEST_CODE -> {
                if (hasCameraPermission()) {
                    startCamera()
                }

                if (
                    hasLocationPermission()
                ) {
                    loadCurrentLocation()
                }
            }

            AUDIO_PERMISSION_REQUEST_CODE -> {
                if (
                    pendingVideoAfterAudioPermission
                ) {
                    pendingVideoAfterAudioPermission =
                        false

                    startVideoRecording(
                        withAudio =
                            hasAudioPermission()
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startClock()
    }

    override fun onStop() {
        mainHandler
            .removeCallbacks(
                clockRunnable
            )

        activeCamera
            ?.cameraControl
            ?.enableTorch(false)

        activeRecording?.stop()
        super.onStop()
    }

    override fun onDestroy() {
        mainHandler
            .removeCallbacks(
                clockRunnable
            )

        mainHandler
            .removeCallbacks(
                saveWatermarkRunnable
            )

        statusText
            .removeCallbacks(
                hideStatusRunnable
            )

        activeRecording?.close()
        activeRecording =
            null

        cameraProvider?.unbindAll()
        videoWatermarkEffect.close()
        videoEffectThread.quitSafely()
        imageProcessorExecutor.shutdown()

        lastThumbnailBitmap?.recycle()
        lastThumbnailBitmap =
            null

        super.onDestroy()
    }

}
