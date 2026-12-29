package com.maclean.camera

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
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
import android.util.Range
import android.util.Rational
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.annotation.RequiresApi
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraEffect
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MirrorMode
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
import androidx.core.view.doOnLayout
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.Lifecycle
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

        private const val VIDEO_START_LIMIT_MILLIS =
            3500L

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
        val smallPreview: Boolean,
        /** Screen and video use one camera stream: works on weak cameras. */
        val sharedStream: Boolean
    ) {
        BEST(true, false, false, false),
        ANY_SHAPE(false, false, false, false),
        SHARED(true, false, false, true),
        SHARED_ANY_QUALITY(false, true, true, true),
        SIMPLEST(false, true, true, false)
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

    private lateinit var captureFrame:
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

    /** Only created for cameras that need [VideoSetup.sharedStream]. */
    private var sharedStreamEffect:
        VideoWatermarkEffect? = null

    private val videoProblems =
        mutableListOf<String>()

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

    private val videoBrightness =
        VideoBrightness()

    private var exposureStep =
        0f

    private lateinit var focusChecker:
        FocusChecker

    /** Only the answer to the latest tap counts. */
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
            createVideoEffect(
                CameraEffect.VIDEO_CAPTURE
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

    private fun createVideoEffect(
        targets: Int
    ): VideoWatermarkEffect =
        VideoWatermarkEffect(
            context = this,
            handler =
                videoEffectHandler,
            targets = targets,
            dataProvider = {
                createWatermarkData(
                    System.currentTimeMillis()
                )
            },
            settingsProvider = {
                watermarkSettings
            },
            onError = { error ->
                Log.w(
                    LOG_TAG,
                    "Video watermark error",
                    error
                )

                runOnUiThreadIfActive {
                    showStatus(
                        "Video watermark error."
                    )
                }
            }
        )

    private fun refreshVideoCard() {
        videoWatermarkEffect
            .refreshSnapshot()

        sharedStreamEffect
            ?.refreshSnapshot()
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

        captureFrame =
            findViewById(
                R.id.captureFrame
            )

        focusView =
            findViewById(
                R.id.focusView
            )

        focusChecker =
            FocusChecker(
                previewView =
                    cameraPreview,
                onFocused = {
                    focusView.showFocused()
                },
                onFailed = {
                    focusView.showNotFocused()
                },
                onLost = {
                    focusView.showFocusLost()
                },
                onCameraResult =
                    videoBrightness::onCameraResult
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

                sharedStreamEffect
                    ?.refreshSnapshot()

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

        focusChecker.brightnessChanged()

        camera.cameraControl
            .setExposureCompensationIndex(
                requestedIndex
            )

        videoBrightness.changed(
            requestedIndex *
                exposureStep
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
                    10,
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

        val canFocus =
            camera.cameraInfo
                .isFocusMeteringSupported(
                    FocusMeteringAction
                        .Builder(
                            point,
                            FocusMeteringAction
                                .FLAG_AF
                        )
                        .build()
                )

        val answer =
            camera.cameraControl
                .startFocusAndMetering(
                    action
                )

        if (!canFocus) {
            // CameraX would call this a success, but nothing was focused.
            focusChecker.stop()
            focusView.showFixedFocus()
            return
        }

        focusChecker.start(x, y)

        answer.addListener(
            {
                val success =
                    runCatching {
                        answer.get()
                            .isFocusSuccessful
                    }.getOrDefault(false)

                if (
                    request == focusRequest
                ) {
                    focusChecker
                        .cameraAnswered(
                            success
                        )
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
        focusChecker.stop()
        focusView.hideNow()

        val state =
            camera.cameraInfo
                .exposureState

        val range =
            state
                .exposureCompensationRange

        exposureStep =
            state
                .exposureCompensationStep
                .toFloat()

        videoBrightness.attach(
            camera,
            video =
                captureMode ==
                    CaptureMode.VIDEO
        )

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

                    // The picture's shape is known after the first layout.
                    captureFrame.doOnLayout {
                        if (
                            !isDestroyed &&
                            !bindCurrentCameraMode()
                        ) {
                            showStatus(
                                "Camera could not start."
                            )
                        }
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

    /** Leaves a setup that started but shows no picture. */
    private val videoStartCheck =
        Runnable {
            if (
                captureMode ==
                CaptureMode.VIDEO &&
                activeRecording == null &&
                lifecycle.currentState
                    .isAtLeast(
                        Lifecycle.State.RESUMED
                    ) &&
                cameraPreview
                    .previewStreamState
                    .value !=
                PreviewView.StreamState
                    .STREAMING
            ) {
                tryNextVideoSetup(
                    "no picture"
                )
            }
        }

    private fun tryNextVideoSetup(
        problem: String
    ) {
        videoProblems.add(
            "${VideoSetup.entries[videoSetupIndex]}: $problem"
        )

        Log.w(
            LOG_TAG,
            "Video setup failed: ${videoProblems.last()}"
        )

        videoSetupIndex++

        if (
            videoSetupIndex <=
            VideoSetup.entries.lastIndex &&
            bindCurrentCameraMode()
        ) {
            return
        }

        // Nothing worked: go back to a camera and mode that do.
        showVideoProblem()

        videoSetupIndex =
            0

        if (
            lensFacing ==
            CameraSelector
                .LENS_FACING_FRONT
        ) {
            lensFacing =
                CameraSelector
                    .LENS_FACING_BACK
        } else {
            captureMode =
                CaptureMode.PHOTO

            updateCaptureModeUi()
        }

        bindCurrentCameraMode()
    }

    private fun appVersion(): String =
        runCatching {
            packageManager
                .getPackageInfo(
                    packageName,
                    0
                )
                .versionName
        }.getOrNull()
            .orEmpty()

    private fun showVideoProblem() {
        val details =
            "Maclean Camera ${appVersion()}, " +
                "${Build.MANUFACTURER} ${Build.MODEL}, " +
                "Android ${Build.VERSION.RELEASE}, " +
                "lens $lensFacing\n" +
                videoProblems
                    .joinToString("\n")

        videoProblems.clear()

        AlertDialog.Builder(this)
            .setTitle(
                "This camera could not start video"
            )
            .setMessage(details)
            .setPositiveButton(
                "Copy details"
            ) { _, _ ->
                getSystemService(
                    ClipboardManager::class.java
                ).setPrimaryClip(
                    ClipData.newPlainText(
                        "Maclean Camera",
                        details
                    )
                )
            }
            .setNegativeButton(
                "Close",
                null
            )
            .show()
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

        mainHandler.removeCallbacks(
            videoStartCheck
        )

        if (
            captureMode !=
            CaptureMode.VIDEO
        ) {
            return
        }

        mainHandler.postDelayed(
            videoStartCheck,
            VIDEO_START_LIMIT_MILLIS
        )

        state.observe(this) { value ->
            val error =
                value.error

            if (
                error?.code ==
                CameraState.ERROR_STREAM_CONFIG &&
                camera === activeCamera &&
                activeRecording == null
            ) {
                state.removeObservers(this)

                mainHandler.post {
                    if (
                        !isDestroyed &&
                        camera === activeCamera &&
                        captureMode ==
                        CaptureMode.VIDEO &&
                        activeRecording == null
                    ) {
                        tryNextVideoSetup(
                            "refused by the camera " +
                                error.cause
                                    ?.message
                                    .orEmpty()
                                    .take(160)
                        )
                    }
                }
            }
        }
    }

    /**
     * 30 pictures per second, but fewer in the dark. A fixed 30 leaves no room
     * to make a dark video brighter.
     */
    private fun videoFrameRates(
        provider: ProcessCameraProvider,
        selector: CameraSelector
    ): Range<Int>? =
        runCatching {
            provider
                .getCameraInfo(selector)
                .supportedFrameRateRanges
                .filter {
                    it.upper == 30 &&
                        it.lower in 14..29
                }
                .minByOrNull {
                    it.lower
                }
        }.getOrNull()

    /** Width divided by height of the picture on the screen. */
    private fun pictureRatio(): Float =
        captureFrame.width
            .coerceAtLeast(1)
            .toFloat() /
            captureFrame.height
                .coerceAtLeast(1)

    @OptIn(
        ExperimentalCamera2Interop::class
    )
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

        val screenRatio =
            pictureRatio()

        val wideVideo =
            captureMode ==
                CaptureMode.VIDEO &&
                screenRatio <
                CaptureAreaConfig
                    .VIDEO_SHAPE_LIMIT

        // Photos always use the whole sensor, which is 4:3.
        val pictureShape =
            if (wideVideo) {
                AspectRatioStrategy
                    .RATIO_16_9_FALLBACK_AUTO_STRATEGY
            } else {
                AspectRatioStrategy
                    .RATIO_4_3_FALLBACK_AUTO_STRATEGY
            }

        val previewBuilder =
            Preview.Builder()

        val cameraOptions =
            Camera2Interop
                .Extender(previewBuilder)
                .setSessionCaptureCallback(
                    focusChecker.captureCallback
                )

        val selector =
            CameraSelector.Builder()
                .requireLensFacing(
                    lensFacing
                )
                .build()

        if (
            captureMode ==
            CaptureMode.VIDEO
        ) {
            // Brightness works in photo mode. This asks the camera to treat
            // light in video the same way as there.
            cameraOptions
                .setCaptureRequestOption(
                    CaptureRequest
                        .CONTROL_CAPTURE_INTENT,
                    CameraMetadata
                        .CONTROL_CAPTURE_INTENT_PREVIEW
                )

            videoFrameRates(
                provider,
                selector
            )?.let {
                cameraOptions
                    .setCaptureRequestOption(
                        CaptureRequest
                            .CONTROL_AE_TARGET_FPS_RANGE,
                        it
                    )
            }
        }

        val preview =
            previewBuilder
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
                refreshVideoCard()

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
                                    if (wideVideo) {
                                        AspectRatio
                                            .RATIO_16_9
                                    } else {
                                        AspectRatio
                                            .RATIO_4_3
                                    }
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

                /**
                 * With one shared stream the front picture is mirrored for
                 * the screen before the card is drawn. The video has to be
                 * mirrored as well, or the card would be written backwards.
                 */
                val newVideoCapture =
                    VideoCapture.Builder(
                        recorder
                    )
                        .setTargetRotation(
                            rotation
                        )
                        .setMirrorMode(
                            if (
                                videoSetup
                                    .sharedStream
                            ) {
                                MirrorMode
                                    .MIRROR_MODE_ON_FRONT_ONLY
                            } else {
                                MirrorMode
                                    .MIRROR_MODE_OFF
                            }
                        )
                        .build()

                val videoEffect =
                    if (
                        videoSetup.sharedStream
                    ) {
                        sharedStreamEffect
                            ?: createVideoEffect(
                                CameraEffect.PREVIEW or
                                    CameraEffect
                                        .VIDEO_CAPTURE
                            ).also {
                                sharedStreamEffect =
                                    it
                            }
                    } else {
                        videoWatermarkEffect
                    }

                /** The video shows exactly what the screen shows. */
                val videoViewPort =
                    ViewPort.Builder(
                        Rational(
                            captureFrame.width
                                .coerceAtLeast(1),
                            captureFrame.height
                                .coerceAtLeast(1)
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
                            videoEffect.effect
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

            // The shared stream already contains the card. The view stays there
            // unseen, so the card can still be dragged and pinched.
            watermarkOverlay.alpha =
                if (
                    captureMode ==
                    CaptureMode.VIDEO &&
                    videoSetup.sharedStream
                ) {
                    0f
                } else {
                    1f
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

            if (
                captureMode ==
                CaptureMode.VIDEO
            ) {
                videoProblems.add(
                    "$videoSetup: ${error.javaClass.simpleName} " +
                        error.message
                            .orEmpty()
                            .take(160)
                )
            }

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

        videoSetupIndex =
            0

        videoProblems.clear()

        if (!bindCurrentCameraMode()) {
            if (
                newMode ==
                CaptureMode.VIDEO
            ) {
                showVideoProblem()
            }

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
                    refreshVideoCard()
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
                    refreshVideoCard()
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

        val capturedRatio =
            pictureRatio()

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
                            capturedSettings,
                            capturedRatio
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
            WatermarkSettings,
        ratio: Float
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
                                settings,
                                ratio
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

        refreshVideoCard()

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

            videoProblems.clear()

            if (!bindCurrentCameraMode()) {
                if (
                    captureMode ==
                    CaptureMode.VIDEO
                ) {
                    showVideoProblem()
                }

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

        refreshVideoCard()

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

        val dialog =
            AppCompatDialog(
                this,
                R.style.MacleanSheet
            )

        val view =
            layoutInflater.inflate(
                R.layout.dialog_purpose,
                null,
                false
            )

        view.findViewById<TextView>(
            R.id.purposeSite
        ).text =
            if (
                profile.site.isBlank()
            ) {
                "No site added yet"
            } else {
                "Site: ${profile.site}"
            }

        fillPurposes(
            view.findViewById(
                R.id.purposeRows
            )
        ) { purpose ->
            val changed =
                profile.copy(
                    purpose = purpose
                )

            persistWatermarkSettings()

            WatermarkStore.saveProfile(
                this,
                changed
            )

            applyProfile(changed)
            dialog.dismiss()
        }

        view.findViewById<View>(
            R.id.purposeCancel
        ).setOnClickListener {
            dialog.dismiss()
        }

        view.findViewById<View>(
            R.id.purposeChangeSite
        ).setOnClickListener {
            dialog.dismiss()

            openCustomize(
                CustomizeActivity.TAB_SITE
            )
        }

        dialog.setContentView(view)
        dialog.show()

        dialog.window?.apply {
            setGravity(
                Gravity.BOTTOM
            )

            val margin =
                (
                    12 *
                        resources
                            .displayMetrics
                            .density
                ).toInt()

            setLayout(
                rootContainer.width -
                    margin * 2,
                ViewGroup.LayoutParams
                    .WRAP_CONTENT
            )

            attributes =
                attributes.apply {
                    y = margin
                }
        }
    }

    /** Two large buttons per row; the current reason is filled in. */
    private fun fillPurposes(
        rows: LinearLayout,
        onPick: (String) -> Unit
    ) {
        val gap =
            (
                10 *
                    resources
                        .displayMetrics
                        .density
            ).toInt()

        CustomizeActivity.PURPOSES
            .chunked(2)
            .forEach { pair ->
                val row =
                    LinearLayout(this)

                pair.forEachIndexed {
                        index,
                        purpose ->

                    val button =
                        layoutInflater.inflate(
                            R.layout.view_option,
                            row,
                            false
                        ) as TextView

                    button.text =
                        purpose

                    button.isSelected =
                        purpose ==
                            profile.purpose

                    button.setOnClickListener {
                        onPick(purpose)
                    }

                    if (index > 0) {
                        (
                            button.layoutParams as
                                LinearLayout.LayoutParams
                        ).marginStart = gap
                    }

                    row.addView(button)
                }

                rows.addView(
                    row,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams
                            .MATCH_PARENT,
                        ViewGroup.LayoutParams
                            .WRAP_CONTENT
                    ).apply {
                        topMargin = gap
                    }
                )
            }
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

        mainHandler
            .removeCallbacks(
                videoStartCheck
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

        focusChecker.stop()

        activeRecording?.close()
        activeRecording =
            null

        cameraProvider?.unbindAll()
        videoWatermarkEffect.close()
        sharedStreamEffect?.close()
        videoEffectThread.quitSafely()
        imageProcessorExecutor.shutdown()

        lastThumbnailBitmap?.recycle()
        lastThumbnailBitmap =
            null

        super.onDestroy()
    }

}
