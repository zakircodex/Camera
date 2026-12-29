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
import android.util.Log
import android.util.Rational
import android.util.Size
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.annotation.RequiresApi
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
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
import androidx.exifinterface.media.ExifInterface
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

        private const val LOG_TAG =
            "MacleanCamera"

        private const val PREFS_NAME =
            WatermarkStore.PREFS_NAME

        private const val KEY_LAST_MEDIA_URI =
            "last_media_uri"

        private const val KEY_LAST_MEDIA_MIME =
            "last_media_mime"

        private const val MAX_PENDING_PHOTO_PROCESSES =
            2

    }

    /**
     * Video settings from best to simplest. Front cameras often support fewer
     * sizes than back cameras, so the next one is tried when one fails.
     */
    private enum class VideoSetup(
        val fullPicture: Boolean,
        val anyQuality: Boolean,
        val smallPreview: Boolean
    ) {
        BEST(true, false, false),
        ANY_SHAPE(false, false, false),
        ANY_QUALITY(false, true, false),
        SIMPLEST(false, true, true)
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

    private lateinit var siteButton:
        View

    private lateinit var siteText:
        TextView

    private lateinit var purposeText:
        TextView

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

    private lateinit var focusView:
        FocusBrightnessView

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

    private var profile =
        WatermarkProfile()

    private var logoFileInUse:
        String? = null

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

    /** Only the answer to the latest tap may turn the frame green. */
    private var focusRequest =
        0

    /** First entry of [VideoSetup] that works, for the current camera. */
    private var videoSetupIndex =
        0

    private var touchDownX =
        0f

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

        profile =
            WatermarkStore.loadProfile(this)

        watermarkSettings =
            WatermarkStore.loadSettings(
                this,
                profile.template
            )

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

        siteButton =
            findViewById(
                R.id.siteButton
            )

        siteText =
            findViewById(
                R.id.siteText
            )

        purposeText =
            findViewById(
                R.id.purposeText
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

        focusView =
            findViewById(
                R.id.focusView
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
            openCustomize(
                CustomizeActivity.TAB_COMPANY
            )
        }

        siteButton.setOnClickListener {
            showPurposeDialog()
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
                    touchDownX =
                        event.x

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
                    0.8f
            ).roundToInt()

        val requestedIndex =
            (
                exposureIndexAtTouchDown +
                    deltaIndex
            ).coerceIn(
                exposureMinIndex,
                exposureMaxIndex
            )

        focusView.showBrightness(
            touchDownX,
            touchDownY,
            brightnessLevel(
                requestedIndex
            )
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

    /** -1 is the darkest setting, 0 is normal and 1 is the brightest. */
    private fun brightnessLevel(
        index: Int
    ): Float =
        when {
            index > 0 ->
                index.toFloat() /
                    exposureMaxIndex

            index < 0 ->
                -index.toFloat() /
                    exposureMinIndex

            else ->
                0f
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
                    5,
                    TimeUnit.SECONDS
                )
                .build()

        val request =
            ++focusRequest

        focusView.showFocusing(
            x,
            y,
            brightnessLevel(
                currentExposureIndex
            ),
            canAdjust =
                exposureMinIndex !=
                    exposureMaxIndex
        )

        val answer =
            camera.cameraControl
                .startFocusAndMetering(
                    action
                )

        answer.addListener(
            {
                val sharp =
                    runCatching {
                        answer.get()
                            .isFocusSuccessful
                    }.getOrDefault(false)

                if (
                    sharp &&
                    request == focusRequest &&
                    !isDestroyed
                ) {
                    focusView.showFocused()
                }
            },
            ContextCompat
                .getMainExecutor(this)
        )
    }

    private fun configureExposure(
        camera: Camera
    ) {
        focusRequest++
        focusView.hideNow()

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
        if (
            captureMode ==
            CaptureMode.PHOTO
        ) {
            return bindCamera(
                VideoSetup.BEST
            )
        }

        val setups =
            VideoSetup.entries

        while (
            videoSetupIndex <
            setups.size
        ) {
            if (
                bindCamera(
                    setups[videoSetupIndex]
                )
            ) {
                return true
            }

            videoSetupIndex++
        }

        videoSetupIndex =
            0

        return false
    }

    /**
     * Some phones accept a video setting and report only later that the
     * camera cannot deliver it.
     */
    private fun watchVideoErrors(
        camera: Camera
    ) {
        val state =
            camera.cameraInfo
                .cameraState

        state.removeObservers(this)

        if (
            captureMode !=
            CaptureMode.VIDEO
        ) {
            return
        }

        state.observe(this) { value ->
            if (
                value.error?.code ==
                CameraState.ERROR_STREAM_CONFIG &&
                camera === activeCamera &&
                activeRecording == null &&
                videoSetupIndex <
                VideoSetup.entries
                    .lastIndex
            ) {
                Log.w(
                    LOG_TAG,
                    "Video setup $videoSetupIndex was refused",
                    value.error?.cause
                )

                state.removeObservers(this)
                videoSetupIndex++

                mainHandler.post {
                    if (
                        !isDestroyed &&
                        captureMode ==
                        CaptureMode.VIDEO &&
                        activeRecording == null
                    ) {
                        bindCurrentCameraMode()
                    }
                }
            }
        }
    }

    private fun bindCamera(
        videoSetup: VideoSetup
    ): Boolean {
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

        // Preview and photo show the same full 3:4 picture.
        val pictureShape =
            AspectRatioStrategy
                .RATIO_4_3_FALLBACK_AUTO_STRATEGY

        val preview =
            Preview.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(
                            pictureShape
                        )
                        .apply {
                            if (
                                videoSetup
                                    .smallPreview
                            ) {
                                setResolutionStrategy(
                                    ResolutionStrategy(
                                        Size(640, 480),
                                        ResolutionStrategy
                                            .FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                                    )
                                )
                            }
                        }
                        .build()
                )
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
                                .CAPTURE_MODE_MAXIMIZE_QUALITY
                        )
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setAspectRatioStrategy(
                                    pictureShape
                                )
                                .setResolutionStrategy(
                                    ResolutionStrategy
                                        .HIGHEST_AVAILABLE_STRATEGY
                                )
                                .build()
                        )
                        .setJpegQuality(
                            100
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
                    if (
                        videoSetup.anyQuality
                    ) {
                        QualitySelector.from(
                            Quality.HIGHEST
                        )
                    } else QualitySelector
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
                        .apply {
                            if (
                                videoSetup
                                    .fullPicture
                            ) {
                                setAspectRatio(
                                    AspectRatio
                                        .RATIO_4_3
                                )
                            }

                            if (
                                videoSetup
                                    .anyQuality
                            ) {
                                setVideoCapabilitiesSource(
                                    Recorder
                                        .VIDEO_CAPABILITIES_SOURCE_CODEC_CAPABILITIES
                                )
                            }
                        }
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
                 * Same 3:4 picture as in photo mode. If a phone only records
                 * 16:9, the middle of it is used.
                 */
                val videoViewPort =
                    ViewPort.Builder(
                        Rational(
                            CaptureAreaConfig
                                .ASPECT_WIDTH,
                            CaptureAreaConfig
                                .ASPECT_HEIGHT
                        ),
                        rotation
                    )
                        .setScaleType(
                            ViewPort.FILL_CENTER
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
                watchVideoErrors(it)
            }

            updateCaptureButtonAvailability()
            true

        } catch (
            error: Exception
        ) {
            Log.w(
                LOG_TAG,
                "Camera $lensFacing, $captureMode, $videoSetup failed",
                error
            )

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
        updateWatermarkPreview()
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
            profile = profile,
            location =
                currentLocationInfo,
            capturedAtMillis =
                capturedAtMillis,
            showSeconds =
                captureMode ==
                    CaptureMode.VIDEO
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
                            "Saving photo...",
                            0L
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
                        savePhoto(
                            bitmap,
                            tempPhoto,
                            data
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
                    error: Throwable
                ) {
                    // Throwable: a full memory is not an Exception.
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
                                "${Environment.DIRECTORY_MOVIES}/${albumPath(profile.site)}"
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
                            albumPath(profile.site)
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

                                showRecordingTime(
                                    seconds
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

    private fun showRecordingTime(
        seconds: Long
    ) {
        recordingTimeText.text =
            String.format(
                Locale.US,
                "%02d:%02d",
                seconds / 60,
                seconds % 60
            )

        // The red dot blinks once per second.
        recordingTimeText
            .compoundDrawablesRelative[0]
            ?.level =
            (seconds % 2).toInt()
    }

    private fun setRecordingUi(
        recording: Boolean
    ) {
        switchCameraButton.isEnabled =
            !recording

        settingsButton.isEnabled =
            !recording

        siteButton.isEnabled =
            !recording

        val sideAlpha =
            if (recording) {
                0.4f
            } else {
                1f
            }

        settingsButton.alpha =
            sideAlpha

        switchCameraButton.alpha =
            sideAlpha

        /**
         * The place is fixed while recording, otherwise the picture on the
         * screen would no longer match the video.
         */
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

            showRecordingTime(0L)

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

    /** Every site gets its own folder inside MacleanCamera. */
    private fun albumPath(
        site: String
    ): String {
        val folder =
            site.replace(
                Regex(
                    "[\\\\/:*?\"<>|\\p{Cntrl}]"
                ),
                " "
            )
                .replace(
                    Regex("\\s+"),
                    " "
                )
                .trim(' ', '.')

        return if (
            folder.isEmpty()
        ) {
            "MacleanCamera"
        } else {
            "MacleanCamera/$folder"
        }
    }

    /** Saves the photo with its card, and the camera's own file if wanted. */
    private fun savePhoto(
        bitmap: Bitmap,
        cameraFile: File,
        data: WatermarkData
    ): Uri {
        val name =
            SimpleDateFormat(
                "'Maclean_'yyyyMMdd_HHmmss_SSS",
                Locale.US
            ).format(
                Date(
                    data.capturedAtMillis
                )
            )

        if (data.profile.keepOriginal) {
            // Copied byte for byte: exactly what the camera delivered.
            savePhotoFile(
                "${name}_original.jpg",
                data.profile.site
            ) { target ->
                cameraFile.copyTo(
                    target,
                    overwrite = true
                )
            }
        }

        return savePhotoFile(
            "$name.jpg",
            data.profile.site
        ) { target ->
            FileOutputStream(target)
                .use { output ->
                    if (
                        !bitmap.compress(
                            Bitmap
                                .CompressFormat
                                .JPEG,
                            100,
                            output
                        )
                    ) {
                        error(
                            "JPEG encoding failed."
                        )
                    }
                }

            // A photo without these details is still a good photo.
            runCatching {
                PhotoDetails.copy(
                    source =
                        ExifInterface(
                            cameraFile
                        ),
                    target =
                        ExifInterface(
                            target
                        ),
                    data = data
                )
            }
        }
    }

    /** [write] fills a private file, which is then copied to the gallery. */
    private fun savePhotoFile(
        fileName: String,
        site: String,
        write: (File) -> Unit
    ): Uri {
        val finished =
            File.createTempFile(
                "maclean_finished_",
                ".jpg",
                cacheDir
            )

        try {
            write(finished)

            return if (
                Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.Q
            ) {
                insertPhoto(
                    finished,
                    fileName,
                    site
                )
            } else {
                @Suppress("DEPRECATION")
                val directory =
                    File(
                        Environment
                            .getExternalStoragePublicDirectory(
                                Environment
                                    .DIRECTORY_PICTURES
                            ),
                        albumPath(site)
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

                finished.copyTo(file)

                scanLegacyMediaFile(
                    file,
                    "image/jpeg"
                )
            }

        } finally {
            finished.delete()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun insertPhoto(
        source: File,
        fileName: String,
        site: String
    ): Uri {
        val uri =
            contentResolver.insert(
                MediaStore.Images
                    .Media
                    .EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(
                        MediaStore.MediaColumns
                            .DISPLAY_NAME,
                        fileName
                    )

                    put(
                        MediaStore.MediaColumns
                            .MIME_TYPE,
                        "image/jpeg"
                    )

                    put(
                        MediaStore.MediaColumns
                            .RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/${albumPath(site)}"
                    )

                    put(
                        MediaStore.MediaColumns
                            .IS_PENDING,
                        1
                    )
                }
            ) ?: error(
                "Gallery could not create image."
            )

        try {
            contentResolver
                .openOutputStream(uri)
                ?.use { output ->
                    source.inputStream()
                        .use {
                            it.copyTo(output)
                        }
                } ?: error(
                "Gallery output could not be opened."
            )

            contentResolver.update(
                uri,
                ContentValues().apply {
                    put(
                        MediaStore.MediaColumns
                            .IS_PENDING,
                        0
                    )
                },
                null,
                null
            )

            return uri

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

            videoSetupIndex =
                0

            flashEnabled =
                false

            if (!bindCurrentCameraMode()) {
                lensFacing =
                    previousLens

                videoSetupIndex =
                    0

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

    /** Picks up what was changed on the Customise screen. */
    private fun applyProfile(
        newProfile: WatermarkProfile
    ) {
        profile =
            newProfile

        watermarkSettings =
            WatermarkStore.loadSettings(
                this,
                newProfile.template
            )

        if (
            logoFileInUse !=
            newProfile.logoFile
        ) {
            logoFileInUse =
                newProfile.logoFile

            watermarkOverlay.setLogo(
                LogoStore.load(
                    this,
                    newProfile.logoFile
                )
            )
        }

        siteText.text =
            newProfile.site.ifBlank {
                "Add a site"
            }

        purposeText.text =
            newProfile.purpose.ifBlank {
                "Choose a reason"
            }

        videoWatermarkEffect
            .refreshSnapshot()

        updateWatermarkPreview()
    }

    private fun openCustomize(
        tab: Int
    ) {
        if (
            activeRecording != null
        ) {
            return
        }

        persistWatermarkSettings()

        CustomizeActivity.open(
            context = this,
            tab = tab,
            picture =
                currentPreviewPicture(),
            location =
                currentLocationInfo
        )
    }

    /** A small copy of what the camera sees. */
    private fun currentPreviewPicture():
        Bitmap? {
        return runCatching {
            val full =
                cameraPreview.bitmap
                    ?: return null

            val width =
                minOf(
                    720,
                    full.width
                )

            Bitmap.createScaledBitmap(
                full,
                width,
                full.height * width /
                    full.width,
                true
            )
        }.getOrNull()
    }

    private fun showPurposeDialog() {
        if (
            activeRecording != null
        ) {
            return
        }

        val purposes =
            CustomizeActivity.PURPOSES

        AlertDialog.Builder(this)
            .setTitle(
                "Why is this photo taken?"
            )
            .setSingleChoiceItems(
                purposes.toTypedArray(),
                purposes.indexOf(
                    profile.purpose
                )
            ) { dialog, index ->

                val changed =
                    profile.copy(
                        purpose =
                            purposes[index]
                    )

                persistWatermarkSettings()

                WatermarkStore.saveProfile(
                    this,
                    changed
                )

                applyProfile(changed)
                dialog.dismiss()
            }
            .setPositiveButton(
                "Change site"
            ) { _, _ ->
                openCustomize(
                    CustomizeActivity.TAB_SITE
                )
            }
            .setNegativeButton(
                "Cancel",
                null
            )
            .show()
    }

    private fun persistWatermarkSettings() {
        mainHandler
            .removeCallbacks(
                saveWatermarkRunnable
            )

        WatermarkStore.saveSettings(
            this,
            profile.template,
            watermarkSettings
        )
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

        applyProfile(
            WatermarkStore.loadProfile(this)
        )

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
