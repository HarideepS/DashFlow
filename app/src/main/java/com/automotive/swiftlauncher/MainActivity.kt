package com.automotive.swiftlauncher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.RadioGroup
import android.widget.RadioButton
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.automotive.swiftlauncher.databinding.ActivityMainBinding
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PreferenceHelper
    private lateinit var weatherService: WeatherService
    private lateinit var brightnessHelper: BrightnessHelper
    private lateinit var audioManager: AudioManager
    private lateinit var mediaSessionHelper: MediaSessionHelper
    private lateinit var speedometerHelper: SpeedometerHelper
    private lateinit var obdManager: Elm327ObdManager

    private var lastObdSnapshot = ObdSnapshot()
    private var lastObdState = ObdConnectionState.IDLE
    private var onBluetoothPermissionGranted: (() -> Unit)? = null

    private var sensorManager: SensorManager? = null
    private var gSensorRegistered = false
    private var usingRawAccelFallback = false
    private val gravityEst = floatArrayOf(0f, 0f, 9.81f)
    private var smoothedGLoad = 0f
    private var peakGLoad = 0f
    private var zeroPlugStartMs = 0L
    private var zeroPlugLastGpsMs = 0L
    private var zeroPlugTripKm = 0.0
    private var zeroPlugPeakSpeedKmh = 0

    private val gLoadListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val (ax, ay, az) = if (usingRawAccelFallback) {
                val alpha = 0.8f
                gravityEst[0] = alpha * gravityEst[0] + (1f - alpha) * event.values[0]
                gravityEst[1] = alpha * gravityEst[1] + (1f - alpha) * event.values[1]
                gravityEst[2] = alpha * gravityEst[2] + (1f - alpha) * event.values[2]
                Triple(
                    event.values[0] - gravityEst[0],
                    event.values[1] - gravityEst[1],
                    event.values[2] - gravityEst[2]
                )
            } else {
                Triple(event.values[0], event.values[1], event.values[2])
            }
            val linearG = sqrt(ax * ax + ay * ay + az * az) / 9.80665f
            val clamped = if (linearG < 0.03f) 0f else linearG.coerceIn(0f, 3.0f)
            smoothedGLoad = smoothedGLoad * 0.72f + clamped * 0.28f
            if (smoothedGLoad > peakGLoad) peakGLoad = smoothedGLoad

            if (prefs.carPreset == PreferenceHelper.PRESET_COCKPIT &&
                prefs.cockpitMode != PreferenceHelper.COCKPIT_MODE_OBD2
            ) {
                binding.virtualCockpitView.gLoad = smoothedGLoad
                binding.virtualCockpitView.peakGLoad = peakGLoad
                updateZeroPlugOverlayStats()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private var targetRebindKey: String? = null
    private var targetTileSlot: Int? = null
    private var reopenTileCustomizerAfterPick: Boolean = false
    private var lastNonZeroVolume: Int = 8
    private var lastKnownSpeedKmh: Int = -1
    private var bootPicked: ((String, String) -> Unit)? = null
    private var photoPicked: ((Uri) -> Unit)? = null
    private val store by lazy { getSharedPreferences("swift_launcher_prefs", MODE_PRIVATE) }
    private val carNames = mapOf(
        PreferenceHelper.PRESET_HATCHBACK to "Maruti Suzuki Swift",
        "wagonr" to "Maruti Suzuki WagonR",
        "dzire" to "Maruti Suzuki Dzire",
        "bolero" to "Mahindra Bolero"
    )

    private fun showGestureHint() {
        if (!store.getBoolean("gestureHelpSeen", false)) {
            Toast.makeText(this, "Tap the car to customize. Hold an app tile to change it.", Toast.LENGTH_LONG).show()
            store.edit().putBoolean("gestureHelpSeen", true).apply()
        }
    }

    // Activity Result Launcher for re-binding tiles or picking boot auto-launch app
    private val appPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val selectedPkg = result.data?.getStringExtra(AppDrawerActivity.EXTRA_SELECTED_PACKAGE)
            val selectedLabel = result.data?.getStringExtra(AppDrawerActivity.EXTRA_SELECTED_LABEL)
            if (selectedPkg != null) {
                val slot = targetTileSlot
                if (slot != null) {
                    val resolvedLabel = selectedLabel ?: selectedPkg
                    targetTileSlot = null
                    if (reopenTileCustomizerAfterPick) {
                        reopenTileCustomizerAfterPick = false
                        showTileCustomizerDialog(
                            slot = slot,
                            overridePkg = selectedPkg,
                            overrideLabel = resolvedLabel,
                            overrideIconMode = PreferenceHelper.ICON_MODE_APP
                        )
                    } else {
                        prefs.saveTileConfig(
                            slot,
                            TileConfig(selectedPkg, resolvedLabel, PreferenceHelper.ICON_MODE_APP)
                        )
                        renderCustomTiles()
                        Toast.makeText(this, "Tile mapped to: $resolvedLabel", Toast.LENGTH_SHORT).show()
                    }
                } else if(targetRebindKey == "navigation_package") {
                    targetRebindKey=null
                    showPage(true)
                    pendingNavigation = selectedPkg
                } else if (targetRebindKey == PreferenceHelper.KEY_BOOT_LAUNCH_PKG) {
                    targetRebindKey = null
                    bootPicked?.invoke(selectedPkg, selectedLabel ?: selectedPkg)
                }
            }
        }
    }

    // Activity Result Launcher for picking custom car image from gallery
    private val imagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            photoPicked?.invoke(uri)
        }
    }

    // Activity Result Launcher for Bluetooth OBD-II permission (requested only when user configures Cockpit OBD)
    private val bluetoothPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            onBluetoothPermissionGranted?.invoke()
            onBluetoothPermissionGranted = null
        } else {
            Toast.makeText(this, "Bluetooth permission needed to connect ELM327 adapter", Toast.LENGTH_LONG).show()
        }
    }

    // Activity Result Launcher for GPS speedometer location permission
    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            if (prefs.showSpeedometer) speedometerHelper.start()
        } else {
            Toast.makeText(this, "Location permission needed for live GPS speed", Toast.LENGTH_SHORT).show()
        }
        refreshAccessChecklist()
    }

    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiManager.WIFI_STATE_CHANGED_ACTION -> updateWifiState()
                "android.media.VOLUME_CHANGED_ACTION" -> updateVolumeState()
            }
        }
    }

    private var mediaState = MediaUiState()
    private var navigationPage = false
    private var splitActive = false

    private fun showPage(navigation: Boolean) {
        navigationPage = navigation
        extraGrid?.visibility = if (navigation) View.GONE else View.VISIBLE
        binding.rowTopCards.visibility = if (navigation || extraGrid != null) View.GONE else View.VISIBLE
        binding.rowBottomCards.visibility = binding.rowTopCards.visibility
        binding.navigationPane.visibility = if (navigation) View.VISIBLE else View.GONE
        binding.navDot.alpha = if (navigation) 1f else 0.35f
        binding.appsDot.alpha = if (navigation) 0.35f else 1f
        binding.navDot.setTextColor(ink)
        binding.appsDot.setTextColor(ink)
        binding.navDot.isSelected = navigation
        binding.appsDot.isSelected = !navigation
        binding.navigationPane.text = "Choose navigation app"
    }

    // Launch after the picker has returned focus to our task.
    private var pendingNavigation: String? = null

    override fun onPostResume() {
        super.onPostResume()
        val selected = pendingNavigation ?: return
        pendingNavigation = null
        launchSplit(selected)
    }

    private fun launchSplit(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null || pkg == packageName) {
            openAppPicker("navigation_package")
            return
        }
        if (Build.VERSION.SDK_INT < 32 && !isInMultiWindowMode) {
            Toast.makeText(this, "Select Split screen in Recents, then choose your navigation app.", Toast.LENGTH_LONG).show()
            return
        }
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
        try {
            startActivity(intent.addFlags(flags))
        } catch (_: android.content.ActivityNotFoundException) {
            openAppPicker("navigation_package")
        } catch (_: SecurityException) {
            Toast.makeText(this, "This app cannot be launched. Hold the tile to change apps.", Toast.LENGTH_LONG).show()
        }
    }

    private fun checkSplitPlacement() {
        if (Build.VERSION.SDK_INT < 32) return
        val hintKey = if (leftDrive) "splitHintLeft" else "splitHintRight"
        if (store.getBoolean(hintKey, false)) return
        binding.root.postDelayed({
            if (isDestroyed || isFinishing || !isInMultiWindowMode || !binding.root.isShown ||
                store.getBoolean(hintKey, false)) return@postDelayed
            val side = misplacedNavigationTarget(leftDrive, windowManager.currentWindowMetrics.bounds,
                windowManager.maximumWindowMetrics.bounds) ?: return@postDelayed
            store.edit().putBoolean(hintKey, true).apply()
            Toast.makeText(this, "Double-tap the divider to move navigation $side on supported devices.", Toast.LENGTH_LONG).show()
        }, 1200)
    }

    override fun onMultiWindowModeChanged(active: Boolean, config: android.content.res.Configuration) {
        super.onMultiWindowModeChanged(active, config)
        if (::binding.isInitialized) updateSplit(active)
    }

    private fun updateSplit(active: Boolean) {
        val leaving = splitActive && !active
        splitActive = active
        if (active) checkSplitPlacement()
        if (leaving) showPage(false)
        val orientation = if (active) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        if (requestedOrientation != orientation) requestedOrientation = orientation
        binding.exitSplit.visibility = if (active) View.VISIBLE else View.GONE
        binding.textVehicleName.visibility = if (active) View.GONE else View.VISIBLE
        binding.editBadge.visibility = if (active) View.GONE else View.VISIBLE
        binding.vehicleInfoContainer.isClickable = !active
        if (active) {
            binding.textLicensePlate.visibility = View.GONE
            stopService(Intent(this, FloatingMuteService::class.java))
        } else if (leaving) {
            applyVehicleCustomizations()
            FloatingMuteService.sync(this)
        }
        sizeDashboard(binding.root.width, binding.root.height)
        binding.rightPanelContainer.visibility = if (active) View.GONE else View.VISIBLE
        binding.guidelineCenter.setGuidelinePercent(if (leftDrive) { if (active) 0f else 0.42f } else if (active) 1f else 0.58f)
        binding.btnHomeCockpit.visibility = if (active) View.GONE else View.VISIBLE
        binding.playingBars.visibility = if (active) View.GONE else View.VISIBLE
        renderMediaState(mediaState)
    }

    private fun sizeDashboard(width: Int, height: Int) {
        val density = resources.displayMetrics.density
        val narrow = splitActive && width / density < 365
        val short = splitActive && height / density < 310
        with(binding) {
            textDayDate.visibility = if (narrow) View.GONE else View.VISIBLE
            weatherContainer.visibility = if (short || narrow) View.GONE else View.VISIBLE
            textClock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                if (narrow) 27f * density else resources.getDimension(R.dimen.clock_text_size))
            val showTitle = !narrow || width / density >= 300
            mediaTrackInfo.visibility = if (showTitle) View.VISIBLE else View.GONE
            mediaControllerBar.gravity = android.view.Gravity.CENTER
            for (button in listOf(btnMediaPrev, btnMediaNext)) {
                val params = button.layoutParams
                val buttonWidth = ((if (narrow) 42 else 52) * density).roundToInt()
                if (params.width != buttonWidth) {
                    params.width = buttonWidth
                    button.layoutParams = params
                }
            }
        }
    }

    private fun returnToDashboard() {
        showPage(false)
        if (!isInMultiWindowMode) return
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                requestFullscreenMode(Activity.FULLSCREEN_MODE_REQUEST_ENTER, null)
            } catch (_: IllegalStateException) {
                // Some window managers require a manual divider gesture.
            }
        }
        binding.root.postDelayed({
            if (!isDestroyed && isInMultiWindowMode) {
                Toast.makeText(this, "Drag the divider across Maps to expand DashFlow.", Toast.LENGTH_LONG).show()
            }
        }, 900)
    }

    private var swipeX = 0f
    private var swipeY = 0f
    private var pageGesture = false

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (!::binding.isInitialized) return super.dispatchTouchEvent(event)
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            if (binding.cockpitContainer.visibility == View.VISIBLE || splitActive) return super.dispatchTouchEvent(event)
            val area = binding.rightPanelContainer
            val bounds = android.graphics.Rect()
            area.getGlobalVisibleRect(bounds)
            pageGesture = bounds.contains(event.rawX.toInt(), event.rawY.toInt())
            swipeX = event.rawX
            swipeY = event.rawY
        }
        if (pageGesture && event.actionMasked == android.view.MotionEvent.ACTION_MOVE) {
            val dx = event.rawX - swipeX
            val threshold = 42 * resources.displayMetrics.density
            if ((if(navigationPage) dx > threshold else dx < -threshold) &&
                kotlin.math.abs(dx) > 2 * kotlin.math.abs(event.rawY - swipeY)) {
                val cancel = android.view.MotionEvent.obtain(event)
                cancel.action = android.view.MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
                pageGesture = false
                showPage(!navigationPage)
                return true
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("navigationPage", navigationPage && !splitActive)
        outState.putBoolean("pickingNavigation", targetRebindKey == "navigation_package")
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(PreferenceHelper.wrapWithCustomDpi(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.getBoolean("pickingNavigation") == true) targetRebindKey = "navigation_package"
        hideSystemUI()

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PreferenceHelper(this)
        weatherService = WeatherService(this)
        brightnessHelper = BrightnessHelper(this)
        brightnessHelper.onChanged = { binding.labelBrightness.text = it }
        if (!prefs.autoNightDimming) {
            val mode = store.getString("pref_brightness", null)
            if (mode != null) brightnessHelper.restore(mode)
            else binding.labelBrightness.text = brightnessHelper.systemLabel()
        }
        showGestureHint()
        audioManager = applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        mediaSessionHelper = MediaSessionHelper(this) { state ->
            runOnUiThread { renderMediaState(state) }
        }
        speedometerHelper = SpeedometerHelper(this) { kmh, loc ->
            lastKnownSpeedKmh = kmh
            runOnUiThread {
                renderSpeedometer()
                updateZeroPlugGps(kmh, loc)
                if (loc != null && loc.hasBearing()) {
                    binding.virtualCockpitView.headingDegrees = loc.bearing
                    binding.textCockpitHeading.text = "▲ ${bearingToCompass(loc.bearing)}"
                }
            }
        }
        obdManager = Elm327ObdManager(this) { state, statusText, snap ->
            runOnUiThread { renderCockpitTelemetry(state, statusText, snap) }
        }

        val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (currentVol > 0) {
            lastNonZeroVolume = currentVol
        }

        setupClockAndDate()
        setupTelemetryAndMedia()
        setupVehicleDisplay()
        binding.navigationPane.setOnClickListener { openAppPicker("navigation_package") }
        binding.accessWarning.setOnClickListener { showAccessChecklist() }
        binding.navigationPane.setOnLongClickListener { openAppPicker("navigation_package"); true }
        binding.exitSplit.setOnClickListener { returnToDashboard() }
        binding.root.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r-l != oldR-oldL || b-t != oldB-oldT) sizeDashboard(r-l,b-t)
        }
        binding.appsDot.setOnClickListener { showPage(false) }
        binding.navDot.setOnClickListener { showPage(true) }
        binding.navDot.setOnLongClickListener { openAppPicker("navigation_package"); true }
        showPage(savedInstanceState?.getBoolean("navigationPage") == true)
        setupCockpitMode()
        setupCards()
        configureDashboard()
        showPage(navigationPage)
        setupToggles()
        loadWeather()
    }

    override fun onResume() {
        super.onResume()
        if (privacyPopup?.isShowing == true) {
            privacyPopup?.dismiss()
            showPrivacy()
        }
        hideSystemUI()
        updateWifiState()
        updateVolumeState()
        updateDateText()
        applyVehicleCustomizations()
        applyTelemetrySettings()
        updateSplit(isInMultiWindowMode)
        refreshAccessChecklist()
        renderCustomTiles()

        if (prefs.autoNightDimming) {
            brightnessHelper.applySunBasedDimming(weatherService.isNightTimeNow())
        }

    }

    override fun onStart() {
        super.onStart()
        mediaSessionHelper.start()
        if ((prefs.showSpeedometer || prefs.carPreset == PreferenceHelper.PRESET_COCKPIT) &&
            speedometerHelper.hasLocationPermission()
        ) {
            speedometerHelper.start()
        }
        if (!isInMultiWindowMode) FloatingMuteService.sync(this)

        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction("android.media.VOLUME_CHANGED_ACTION")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(systemStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            // AndroidX declares this signature permission in the merged manifest.
            registerReceiver(systemStateReceiver, filter, "$packageName.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", null)
        }
    }

    override fun onStop() {
        super.onStop()

        mediaSessionHelper.stop()
        speedometerHelper.stop()
        stopGLoadSensor()
        obdManager.stop()
        try {
            unregisterReceiver(systemStateReceiver)
        } catch (_: Exception) {}
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Intercept standard steering-wheel / hardware media keys while on the launcher
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                mediaSessionHelper.togglePlayPause()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                mediaSessionHelper.skipToNext()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                mediaSessionHelper.skipToPrevious()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun setupClockAndDate() {
        applyClockFormat(prefs.is24HourFormat)
        updateDateText()

        // Tapping the time / date area toggles 12h vs 24h format
        binding.clockContainer.setOnClickListener {
            prefs.is24HourFormat = !prefs.is24HourFormat
            applyClockFormat(prefs.is24HourFormat)
            val msg = if (prefs.is24HourFormat) "24-hour clock enabled" else "12-hour clock (AM/PM) enabled"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.weatherContainer.setOnClickListener {
            if (prefs.weatherMode == WeatherMode.OFF) {
                showPrivacy()
                return@setOnClickListener
            }
            Toast.makeText(this, "Updating weather...", Toast.LENGTH_SHORT).show()
            loadWeather()
        }
    }

    private fun setupTelemetryAndMedia() {
        binding.speedometerContainer.setOnClickListener {
            if (!speedometerHelper.hasLocationPermission()) {
                locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            } else {
                prefs.speedUnitMph = !prefs.speedUnitMph
                renderSpeedometer()
                val unit = if (prefs.speedUnitMph) "MPH" else "KM/H"
                Toast.makeText(this, "Speed unit: $unit", Toast.LENGTH_SHORT).show()
            }
        }

        binding.mediaTrackInfo.setOnClickListener {
            mediaSessionHelper.openPlayerApp()
        }
        binding.btnMediaPrev.setOnClickListener {
            mediaSessionHelper.skipToPrevious()
        }
        binding.btnMediaPlayPause.setOnClickListener {
            mediaSessionHelper.togglePlayPause()
        }
        binding.btnMediaNext.setOnClickListener {
            mediaSessionHelper.skipToNext()
        }
    }

    private fun applyTelemetrySettings() {
        binding.speedometerContainer.visibility = if (prefs.showSpeedometer) View.VISIBLE else View.GONE
        renderSpeedometer()
        applyAccentColor()
    }

    private fun parseAccentColor(hex: String = prefs.accentColor): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            Color.parseColor(PreferenceHelper.DEFAULT_ACCENT_COLOR)
        }
    }

    private fun createTintedPillDrawable(
        accentColor: Int,
        fillAlpha: Int = 44,
        strokeAlpha: Int = 255,
        strokeDp: Float = 1.5f
    ): Drawable {
        val fillColor = Color.argb(
            fillAlpha,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor)
        )
        val strokeColor = Color.argb(
            strokeAlpha,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor)
        )
        val radiusPx = 14f * resources.displayMetrics.density
        val strokePx = (strokeDp * resources.displayMetrics.density).roundToInt()
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            setStroke(strokePx, strokeColor)
        }
        val rippleColor = ColorStateList.valueOf(Color.argb(38, 255, 255, 255))
        return RippleDrawable(rippleColor, shape, null)
    }

    private fun applyAccentColor() {
        val parsedColor = homeAccent()
        binding.editBadge.setColorFilter(parsedColor)
        binding.playingBars.clearColorFilter()
        binding.textDayDate.setTextColor(parsedColor)
        binding.textSpeedUnit.setTextColor(parsedColor)
        binding.labelHomeCockpit.setTextColor(parsedColor)
        binding.speedometerContainer.background = createTintedPillDrawable(
            parsedColor,
            fillAlpha = 20,
            strokeAlpha = 120,
            strokeDp = 1f
        )
        binding.contours.setColorFilter(parsedColor)
        binding.btnMediaPlayPause.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(parsedColor)
        }
        binding.btnMediaPlayPause.setColorFilter(if (silver) Color.WHITE else Color.parseColor("#101622"))
        binding.chevronSettings.setColorFilter(parsedColor)
        binding.chevronAllApps.setColorFilter(parsedColor)
        binding.virtualCockpitView.accentColor = parseAccentColor()
        updateWifiState()
    }

    private fun renderSpeedometer() {
        binding.textSpeedUnit.text = if (prefs.speedUnitMph) "MPH" else "KM/H"
        if (!speedometerHelper.hasLocationPermission() || lastKnownSpeedKmh < 0) {
            binding.textSpeedValue.text = "--"
        } else {
            val displaySpeed = if (prefs.speedUnitMph) {
                (lastKnownSpeedKmh * 0.621371f).roundToInt()
            } else {
                lastKnownSpeedKmh
            }
            binding.textSpeedValue.text = displaySpeed.toString()
        }
    }

    private fun renderMediaState(state: MediaUiState) {
        mediaState = state
        val cover = state.artwork?.takeUnless { it.isRecycled || it.allocationByteCount > 16 * 1024 * 1024 }
        binding.playingBars.apply {
            if (cover != null) {
                clearColorFilter()
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(cover)
            } else {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setImageResource(R.drawable.ic_bars)
                setColorFilter(homeAccent())
            }
        }
        if (!state.hasActiveSession) {
            binding.mediaControllerBar.visibility = if(splitActive) View.VISIBLE else View.GONE
            binding.textMediaTitle.text = "Media"
            binding.textMediaArtist.visibility = View.GONE
            binding.btnMediaPlayPause.setImageResource(R.drawable.ic_media_play)
            if (!mediaSessionHelper.hasNotificationAccess()) {
                binding.textCockpitMedia.text = "♫ Tap for Media Access"
                binding.textCockpitMedia.setTextColor(Color.parseColor("#94A3B8"))
            } else {
                binding.textCockpitMedia.text = ""
            }
            return
        }
        binding.mediaControllerBar.visibility = View.VISIBLE
        binding.textMediaTitle.text = state.title
        binding.textMediaArtist.text = state.artist.ifEmpty { "Now Playing" }
        binding.textMediaArtist.visibility = View.VISIBLE
        binding.btnMediaPlayPause.setImageResource(
            if (state.isPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play
        )
        val icon = if (state.isPlaying) "♫" else "⏸"
        val label = if (state.artist.isNotEmpty()) "$icon ${state.title} · ${state.artist}" else "$icon ${state.title}"
        binding.textCockpitMedia.text = label
        binding.textCockpitMedia.setTextColor(
            Color.parseColor(if (state.isPlaying) "#F1F5F9" else "#94A3B8")
        )
    }

    private fun applyClockFormat(is24Hour: Boolean) {
        binding.meridiem.visibility = if (is24Hour) View.GONE else View.VISIBLE
        if (is24Hour) {
            binding.textClock.format12Hour = "HH:mm"
            binding.textClock.format24Hour = "HH:mm"
            binding.textCockpitClock.format12Hour = "HH:mm"
            binding.textCockpitClock.format24Hour = "HH:mm"
        } else {
            binding.textClock.format12Hour = "hh:mm"
            binding.textClock.format24Hour = "hh:mm"
            binding.textCockpitClock.format12Hour = "hh:mm a"
            binding.textCockpitClock.format24Hour = "hh:mm a"
        }
    }

    private fun updateDateText() {
        val dayFormat = SimpleDateFormat("EEEE", Locale.getDefault())
        binding.textDayDate.text = dayFormat.format(Date())
    }

    private fun setupVehicleDisplay() {
        applyVehicleCustomizations()

        // Tapping the car or vehicle info badge opens the Vehicle Customizer
        binding.imageCar.setOnClickListener {
            showVehicleSettingsDialog()
        }
        binding.vehicleInfoContainer.setOnClickListener {
            showVehicleSettingsDialog()
        }
    }

    fun applyVehicleCustomizations() {
        // 1. Vehicle Model Name
        binding.textVehicleName.text = prefs.vehicleName.uppercase(Locale.getDefault())

        // 2. License Plate / Tag
        val plate = prefs.licensePlate.trim()
        if (plate.isNotEmpty()) {
            binding.textLicensePlate.visibility = View.VISIBLE
            binding.textLicensePlate.text = plate.uppercase(Locale.getDefault())
        } else {
            binding.textLicensePlate.visibility = View.GONE
        }

        // 3. Display Scaling
        // Reserve space for the largest preset, including tall roofs and aerials.
        val factor = if (prefs.carPreset in carNames) prefs.carScale / 1.15f else prefs.carScale
        binding.imageCar.scaleX = factor
        binding.imageCar.scaleY = factor

        // 4. Car Visual vs Full-Screen Cockpit Mode
        val isCockpit = prefs.carPreset == PreferenceHelper.PRESET_COCKPIT
        binding.cockpitContainer.visibility = if (isCockpit) View.VISIBLE else View.GONE
        binding.virtualCockpitView.speedUnitMph = prefs.speedUnitMph
        binding.virtualCockpitView.showTripInCenter = prefs.cockpitCenterTripMode
        binding.virtualCockpitView.huBatteryVoltage = readHuBatteryVoltage()
        binding.virtualCockpitView.accentColor = try {
            Color.parseColor(prefs.accentColor)
        } catch (_: Exception) {
            Color.parseColor(PreferenceHelper.DEFAULT_ACCENT_COLOR)
        }

        val useZeroPlug = prefs.cockpitMode != PreferenceHelper.COCKPIT_MODE_OBD2
        binding.virtualCockpitView.zeroPlugMode = useZeroPlug
        binding.virtualCockpitView.huBatteryPct = readHuBatteryPct()

        if (isCockpit) {
            startGLoadSensor()
            if (speedometerHelper.hasLocationPermission()) {
                speedometerHelper.start()
            }
            if (!useZeroPlug) {
                if (!prefs.obdSimulatorEnabled && prefs.obdDeviceAddress.isEmpty()) {
                    lastObdSnapshot = ObdSnapshot()
                }
                obdManager.start()
            } else {
                lastObdSnapshot = ObdSnapshot()
                obdManager.stop()
                renderZeroPlugTelemetry()
            }
            return
        } else {
            lastObdSnapshot = ObdSnapshot()
            stopGLoadSensor()
            obdManager.stop()
        }

        if (prefs.carPreset == PreferenceHelper.PRESET_CUSTOM && prefs.customCarPath.isNotBlank()) {
            val file = File(prefs.customCarPath)
            if (file.exists()) {
                val bitmap = loadCustomCarBitmap(file.absolutePath)
                if (bitmap != null) {
                    binding.imageCar.setImageBitmap(bitmap)
                    return
                }
            }
        }

        val resId = when (prefs.carPreset) {
            "wagonr" -> R.drawable.car_wagonr
            "dzire" -> R.drawable.car_dzire
            "bolero" -> R.drawable.car_bolero
            PreferenceHelper.PRESET_SEDAN -> R.drawable.car_preset_sedan
            PreferenceHelper.PRESET_SUV -> R.drawable.car_preset_suv
            PreferenceHelper.PRESET_SPORTS -> R.drawable.car_preset_sports
            PreferenceHelper.PRESET_EV -> R.drawable.car_preset_ev
            else -> R.drawable.car_swift
        }
        binding.imageCar.setImageResource(resId)
    }

    private fun startGLoadSensor() {
        if (gSensorRegistered) return
        if (zeroPlugStartMs == 0L) zeroPlugStartMs = SystemClock.elapsedRealtime()
        val mgr = sensorManager ?: (getSystemService(Context.SENSOR_SERVICE) as? SensorManager)?.also {
            sensorManager = it
        } ?: return
        val linear = mgr.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val sensor = if (linear != null) {
            usingRawAccelFallback = false
            linear
        } else {
            usingRawAccelFallback = true
            mgr.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        } ?: return
        gSensorRegistered = mgr.registerListener(gLoadListener, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    private fun stopGLoadSensor() {
        if (!gSensorRegistered) return
        sensorManager?.unregisterListener(gLoadListener)
        gSensorRegistered = false
    }

    private fun updateZeroPlugGps(kmh: Int?, loc: Location?) {
        val nowMs = SystemClock.elapsedRealtime()
        if (kmh != null && kmh > 0) {
            if (kmh > zeroPlugPeakSpeedKmh) zeroPlugPeakSpeedKmh = kmh
            if (zeroPlugLastGpsMs > 0L) {
                val dtHours = (nowMs - zeroPlugLastGpsMs).coerceIn(0L, 5000L) / 3_600_000.0
                if (kmh > 2) zeroPlugTripKm += kmh * dtHours
            }
            zeroPlugLastGpsMs = nowMs
        } else {
            zeroPlugLastGpsMs = 0L
        }

        if (prefs.carPreset == PreferenceHelper.PRESET_COCKPIT &&
            prefs.cockpitMode != PreferenceHelper.COCKPIT_MODE_OBD2
        ) {
            binding.virtualCockpitView.gpsHasFix = (loc != null || kmh != null)
            binding.virtualCockpitView.gpsSpeedKmh = kmh
            updateZeroPlugOverlayStats()
        }
    }

    private fun updateZeroPlugOverlayStats() {
        val elapsedSec = if (zeroPlugStartMs > 0L) {
            ((SystemClock.elapsedRealtime() - zeroPlugStartMs) / 1000L).toInt().coerceAtLeast(0)
        } else 0
        binding.virtualCockpitView.zeroPlugTripKm = zeroPlugTripKm
        binding.virtualCockpitView.zeroPlugElapsedSec = elapsedSec
        binding.virtualCockpitView.zeroPlugPeakSpeedKmh = zeroPlugPeakSpeedKmh

        binding.textCockpitTrip.text = if (prefs.speedUnitMph) {
            String.format(Locale.US, "trip %.1f mi", zeroPlugTripKm * 0.621371)
        } else {
            String.format(Locale.US, "trip %.1f km", zeroPlugTripKm)
        }
        val peakSpdStr = if (zeroPlugPeakSpeedKmh > 0) {
            if (prefs.speedUnitMph) "${(zeroPlugPeakSpeedKmh * 0.621371f).roundToInt()} mph" else "$zeroPlugPeakSpeedKmh km/h"
        } else "--"
        binding.textCockpitPeak.text = String.format(Locale.US, "peak %.2fG · %s", peakGLoad, peakSpdStr)
    }

    private fun renderZeroPlugTelemetry() {
        binding.virtualCockpitView.zeroPlugMode = true
        binding.virtualCockpitView.gpsSpeedKmh = lastKnownSpeedKmh
        binding.virtualCockpitView.gLoad = smoothedGLoad
        binding.virtualCockpitView.peakGLoad = peakGLoad
        binding.virtualCockpitView.huBatteryVoltage = readHuBatteryVoltage()
        binding.virtualCockpitView.huBatteryPct = readHuBatteryPct()
        binding.virtualCockpitView.updateTelemetry(ObdConnectionState.IDLE, ObdSnapshot())

        binding.btnCockpitMil.visibility = View.GONE
        binding.btnCockpitObdStatus.text = "ZERO-PLUG · GPS+G"
        binding.btnCockpitObdStatus.setTextColor(Color.parseColor("#38BDF8"))
        updateZeroPlugOverlayStats()
    }

    private fun setupCockpitMode() {
        binding.btnHomeCockpit.setOnClickListener {
            if (prefs.carPreset != PreferenceHelper.PRESET_COCKPIT) {
                prefs.lastCarPreset = prefs.carPreset
            }
            prefs.carPreset = PreferenceHelper.PRESET_COCKPIT
            applyVehicleCustomizations()
        }

        binding.virtualCockpitView.onCenterTapped = {
            prefs.cockpitCenterTripMode = !prefs.cockpitCenterTripMode
            binding.virtualCockpitView.showTripInCenter = prefs.cockpitCenterTripMode
            val modeName = if (prefs.cockpitCenterTripMode) "Trip & Telemetry Stats" else "Compass & Navigation"
            Toast.makeText(this, "Center view: $modeName", Toast.LENGTH_SHORT).show()
        }

        binding.btnExitCockpit.setOnClickListener {
            val fallback = prefs.lastCarPreset.takeIf { it != PreferenceHelper.PRESET_COCKPIT }
                ?: PreferenceHelper.PRESET_HATCHBACK
            prefs.carPreset = fallback
            applyVehicleCustomizations()
        }

        binding.btnCockpitObdStatus.setOnClickListener {
            showObdSetupDialog()
        }

        binding.btnCockpitMil.setOnClickListener {
            showReadOnlyDtcDialog()
        }

        val cockpitMediaGesture = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (!mediaSessionHelper.hasNotificationAccess()) {
                        mediaSessionHelper.openNotificationAccessSettings()
                    } else {
                        mediaSessionHelper.togglePlayPause()
                    }
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    mediaSessionHelper.openPlayerApp()
                }

                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    val startX = e1?.x ?: return false
                    val dx = e2.x - startX
                    val dy = e2.y - (e1.y)
                    if (abs(dx) > 45f && abs(dx) > abs(dy)) {
                        if (dx < 0f) {
                            mediaSessionHelper.skipToNext()
                            Toast.makeText(this@MainActivity, "⏭ Next", Toast.LENGTH_SHORT).show()
                        } else {
                            mediaSessionHelper.skipToPrevious()
                            Toast.makeText(this@MainActivity, "⏮ Previous", Toast.LENGTH_SHORT).show()
                        }
                        return true
                    }
                    return false
                }
            }
        )
        binding.textCockpitMedia.setOnTouchListener { _, event ->
            cockpitMediaGesture.onTouchEvent(event)
        }
    }

    fun renderCockpitTelemetry(
        state: ObdConnectionState,
        statusText: String,
        snap: ObdSnapshot
    ) {
        lastObdState = state
        lastObdSnapshot = snap
        binding.virtualCockpitView.huBatteryVoltage = readHuBatteryVoltage()
        binding.virtualCockpitView.updateTelemetry(state, snap)

        binding.btnCockpitObdStatus.text = when (state) {
            ObdConnectionState.CONNECTED -> "OBD-II: Connected"
            ObdConnectionState.CONNECTING -> "OBD-II: Connecting..."
            ObdConnectionState.SIMULATOR -> "SIMULATOR"
            ObdConnectionState.ERROR -> "OBD-II: Permission"
            ObdConnectionState.DISCONNECTED -> if (prefs.obdDeviceAddress.isEmpty()) "OBD-II: Setup" else "OBD-II: Reconnecting"
            ObdConnectionState.IDLE -> "OBD-II: Idle"
        }
        binding.btnCockpitObdStatus.setTextColor(
            when (state) {
                ObdConnectionState.CONNECTED -> Color.parseColor("#34D399")
                ObdConnectionState.SIMULATOR -> Color.parseColor("#FBBF24")
                ObdConnectionState.ERROR, ObdConnectionState.DISCONNECTED -> Color.parseColor("#F87171")
                else -> Color.parseColor("#CBD5E1")
            }
        )

        val isLive = state == ObdConnectionState.CONNECTED || state == ObdConnectionState.SIMULATOR
        val nowMs = System.currentTimeMillis()
        val freshDtc = isLive && ObdProtocol.isFresh(snap.dtcTsMs, nowMs)
        val hasMil = freshDtc && (snap.milOn == true || snap.storedDtcs.isNotEmpty())
        if (hasMil) {
            binding.btnCockpitMil.visibility = View.VISIBLE
            val cnt = snap.storedDtcs.size.takeIf { it > 0 } ?: (snap.dtcCount ?: 0)
            binding.btnCockpitMil.text = "MIL · $cnt DTC"
        } else {
            binding.btnCockpitMil.visibility = View.GONE
        }

        val distDisplay = if (prefs.speedUnitMph) {
            String.format(Locale.US, "trip %.1f mi", snap.tripDistanceKm * 0.621371)
        } else {
            String.format(Locale.US, "trip %.1f km", snap.tripDistanceKm)
        }
        binding.textCockpitTrip.text = distDisplay

        val peakRpmStr = if (snap.peakRpm > 0) "${snap.peakRpm}" else "--"
        val peakSpdStr = if (snap.peakSpeedKmh > 0) {
            if (prefs.speedUnitMph) "${(snap.peakSpeedKmh * 0.621371f).roundToInt()} mph" else "${snap.peakSpeedKmh} km/h"
        } else {
            "--"
        }
        binding.textCockpitPeak.text = "peak $peakRpmStr RPM · $peakSpdStr"
    }

    private fun showStyledDarkDialog(builder: AlertDialog.Builder): AlertDialog {
        val dialog = builder.create()
        styleDashboardDialog(dialog)
        return dialog
    }

    private fun styleDashboardDialog(dialog: AlertDialog) {
        dialog.show()
        val accent = parseAccentColor()
        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f
                setColor(Color.parseColor("#111720"))
                setStroke(2, Color.parseColor("#2A364B"))
            }
        )
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            setTextColor(accent)
            isAllCaps = false
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            isAllCaps = false
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.apply {
            setTextColor(Color.parseColor("#38BDF8"))
            isAllCaps = false
        }
    }

    private fun styleDarkButton(btn: Button, accentBorder: Boolean = false, selected: Boolean = false) {
        val accent = parseAccentColor()
        btn.setTextColor(
            when {
                selected -> accent
                accentBorder -> Color.parseColor("#F8FAFC")
                else -> Color.parseColor("#E2E8F0")
            }
        )
        btn.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f
            setColor(Color.parseColor(if (selected) "#132A2E" else "#1E293B"))
            setStroke(2, if (selected || accentBorder) accent else Color.parseColor("#334155"))
        }
        btn.setPadding(24, 14, 24, 14)
        btn.isAllCaps = false
    }

    private fun showObdPlugRequiredDialog() {
        val msg = TextView(this).apply {
            text = "OBD-II Mode requires a Bluetooth ELM327 adapter plugged into your car's OBD-II port to read live ECU RPM, Coolant Temp, Voltage & Fault Codes.\n\nNo adapter is currently paired. You can pair your ELM327 plug now or switch to Zero-Plug (GPS + G-Load) without any hardware."
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
            setPadding(48, 28, 48, 16)
        }
        val builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("OBD-II Adapter Required")
            .setView(msg)
            .setPositiveButton("Pair ELM327") { _, _ ->
                ensureBluetoothAndPickDevice {
                    prefs.cockpitMode = PreferenceHelper.COCKPIT_MODE_OBD2
                    applyVehicleCustomizations()
                }
            }
            .setNeutralButton("Use Zero-Plug (GPS+G)") { _, _ ->
                prefs.cockpitMode = PreferenceHelper.COCKPIT_MODE_ZERO_PLUG
                applyVehicleCustomizations()
            }
            .setNegativeButton("Keep OBD-II Layout", null)
        showStyledDarkDialog(builder)
    }

    private fun showObdSetupDialog() {
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(48, 36, 48, 24)
        }

        // Two-option Cockpit Mode Switcher: OBD-II (RPM + Speed) vs Zero-Plug (GPS + G-Load)
        var selectedMode = prefs.cockpitMode
        var selectedAccentHex = prefs.accentColor
        val originalAccentHex = prefs.accentColor
        val modeRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 16)
        }
        val btnModeObd = Button(this).apply {
            text = "OBD-II\n(RPM + Speed)"
            textSize = 12f
            layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 10
            }
        }
        val btnModeZeroPlug = Button(this).apply {
            text = "Zero-Plug\n(GPS + G-Load)"
            textSize = 12f
            layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 10
            }
        }

        // 5-Color Cluster Swatches matching mockup
        val clusterColors = listOf("#10B981", "#EF4444", "#3B82F6", "#06B6D4", "#F59E0B")
        val swatchViews = mutableListOf<Pair<String, View>>()
        val colorRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 18)
        }
        val colorLabel = TextView(this).apply {
            text = "Cluster Color:"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setPadding(0, 0, 20, 0)
        }
        colorRow.addView(colorLabel)

        val btnPickDevice = Button(this).apply {
            text = "Select Paired Bluetooth ELM327"
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 12
                bottomMargin = 12
            }
        }

        fun refreshModeButtons() {
            val obdSelected = selectedMode == PreferenceHelper.COCKPIT_MODE_OBD2
            styleDarkButton(btnModeObd, accentBorder = obdSelected, selected = obdSelected)
            styleDarkButton(btnModeZeroPlug, accentBorder = !obdSelected, selected = !obdSelected)
            styleDarkButton(btnPickDevice, accentBorder = true, selected = false)
            for ((hex, dot) in swatchViews) {
                val isSelected = hex.equals(selectedAccentHex, ignoreCase = true)
                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(hex))
                    if (isSelected) setStroke(6, Color.WHITE) else setStroke(2, Color.parseColor("#334155"))
                }
            }
        }

        val dotPx = (28 * resources.displayMetrics.density).roundToInt()
        val dotGap = (10 * resources.displayMetrics.density).roundToInt()
        for (hex in clusterColors) {
            val dot = View(this).apply {
                layoutParams = android.widget.LinearLayout.LayoutParams(dotPx, dotPx).apply {
                    marginEnd = dotGap
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedAccentHex = hex
                    prefs.accentColor = hex
                    applyAccentColor()
                    refreshModeButtons()
                }
            }
            swatchViews.add(hex to dot)
            colorRow.addView(dot)
        }

        btnModeObd.setOnClickListener {
            selectedMode = PreferenceHelper.COCKPIT_MODE_OBD2
            refreshModeButtons()
        }
        btnModeZeroPlug.setOnClickListener {
            selectedMode = PreferenceHelper.COCKPIT_MODE_ZERO_PLUG
            refreshModeButtons()
        }
        refreshModeButtons()
        modeRow.addView(btnModeObd)
        modeRow.addView(btnModeZeroPlug)
        container.addView(modeRow)
        container.addView(colorRow)

        val infoText = TextView(this).apply {
            val adapterLabel = prefs.obdDeviceName.ifEmpty { prefs.obdDeviceAddress.ifEmpty { "None selected" } }
            text = "OBD-II Adapter: $adapterLabel\nStatus: $lastObdState"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
        }
        container.addView(infoText)

        btnPickDevice.setOnClickListener {
            ensureBluetoothAndPickDevice {
                selectedMode = PreferenceHelper.COCKPIT_MODE_OBD2
                refreshModeButtons()
                infoText.text = "OBD-II Adapter: ${prefs.obdDeviceName}\nSaved — tap Apply to connect"
            }
        }
        container.addView(btnPickDevice)

        val checkSim = CheckBox(this).apply {
            text = "Use Synthetic ECU Simulator (Dev / Preview only)"
            isChecked = prefs.obdSimulatorEnabled
            setTextColor(Color.parseColor("#FBBF24"))
            buttonTintList = ColorStateList.valueOf(Color.parseColor("#FBBF24"))
            setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    selectedMode = PreferenceHelper.COCKPIT_MODE_OBD2
                } else {
                    // Unticking stops simulator immediately on Apply (and returns to Zero-Plug if no physical adapter is paired)
                    prefs.obdSimulatorEnabled = false
                    lastObdSnapshot = ObdSnapshot()
                    obdManager.stop()
                    if (prefs.obdDeviceAddress.isEmpty()) {
                        selectedMode = PreferenceHelper.COCKPIT_MODE_ZERO_PLUG
                    }
                }
                refreshModeButtons()
            }
        }
        container.addView(checkSim)

        val ccLabel = TextView(this).apply {
            text = "Engine Displacement (cc) for MAP Mileage Estimate:"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setPadding(0, 16, 0, 4)
        }
        container.addView(ccLabel)

        val editCc = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(prefs.engineDisplacementCc.toString())
            setTextColor(Color.WHITE)
        }
        container.addView(editCc)

        val builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Cockpit Mode & OBD-II")
            .setView(container)
            .setPositiveButton("Apply") { _, _ ->
                prefs.cockpitMode = selectedMode
                prefs.accentColor = selectedAccentHex
                applyAccentColor()
                prefs.obdSimulatorEnabled = checkSim.isChecked
                if (!checkSim.isChecked) {
                    lastObdSnapshot = ObdSnapshot()
                    obdManager.stop()
                }
                val cc = editCc.text.toString().toIntOrNull()?.coerceIn(400, 8000) ?: 1197
                prefs.engineDisplacementCc = cc
                applyVehicleCustomizations()
                if (selectedMode == PreferenceHelper.COCKPIT_MODE_OBD2 &&
                    prefs.obdDeviceAddress.isEmpty() && !prefs.obdSimulatorEnabled
                ) {
                    showObdPlugRequiredDialog()
                }
            }
            .setNegativeButton("Cancel") { _, _ ->
                prefs.accentColor = originalAccentHex
                applyAccentColor()
            }
        showStyledDarkDialog(builder)
    }

    private fun ensureBluetoothAndPickDevice(onPicked: () -> Unit) {
        if (!obdManager.hasBluetoothPermissions()) {
            onBluetoothPermissionGranted = { showPairedObdPicker(onPicked) }
            val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                arrayOf(Manifest.permission.BLUETOOTH)
            }
            bluetoothPermissionLauncher.launch(perms)
            return
        }
        showPairedObdPicker(onPicked)
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun showPairedObdPicker(onPicked: () -> Unit) {
        if (!obdManager.isBluetoothAvailableAndEnabled()) {
            Toast.makeText(this, "Enable Bluetooth first and pair your ELM327 dongle", Toast.LENGTH_LONG).show()
            return
        }
        val devices = obdManager.getPairedDevices()
        if (devices.isEmpty()) {
            Toast.makeText(this, "No paired Bluetooth devices found", Toast.LENGTH_LONG).show()
            return
        }
        val labels = devices.map { "${it.name ?: "Unknown"} (${it.address})" }.toTypedArray()
        val builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Choose Paired OBD-II Adapter")
            .setItems(labels) { _, which ->
                val chosen = devices[which]
                prefs.obdDeviceAddress = chosen.address
                prefs.obdDeviceName = chosen.name ?: chosen.address
                prefs.obdSimulatorEnabled = false
                onPicked()
            }
            .setNegativeButton("Cancel", null)
        showStyledDarkDialog(builder)
    }

    private fun showReadOnlyDtcDialog() {
        val dtcs = lastObdSnapshot.storedDtcs
        val body = if (dtcs.isEmpty()) {
            "Check Engine Light (MIL) is reported active, but no Mode 03 fault codes were returned yet."
        } else {
            "Stored Fault Codes (Read-Only):\n\n" + dtcs.joinToString("\n") { "• $it" } +
                "\n\nDashFlow only reads fault codes and never clears ECU diagnostics."
        }
        val builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("ECU Fault Codes (Read-Only)")
            .setMessage(body)
            .setPositiveButton("Close", null)
        showStyledDarkDialog(builder)
    }

    private fun readHuBatteryVoltage(): Double? {
        return try {
            val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val mv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
            if (mv > 0) mv / 1000.0 else null
        } catch (_: Exception) {
            null
        }
    }

    private fun readHuBatteryPct(): Int? {
        return try {
            val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else null
        } catch (_: Exception) {
            null
        }
    }

    private fun bearingToCompass(bearing: Float): String {
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((bearing % 360f) + 360f) % 360f / 45f).roundToInt() % 8
        return dirs[idx]
    }

    private fun loadCustomCarBitmap(path: String): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, options)
            var sampleSize = 1
            while (options.outWidth / sampleSize > 1024 || options.outHeight / sampleSize > 600) {
                sampleSize *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(path, decodeOptions)
        } catch (_: Exception) {
            null
        }
    }

    private fun showVehicleSettingsDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_launcher_settings, null)
        val editVehicleName = dialogView.findViewById<EditText>(R.id.editVehicleName)
        val editLicensePlate = dialogView.findViewById<EditText>(R.id.editLicensePlate)
        val editCity = dialogView.findViewById<EditText>(R.id.editCity)
        val textCarVisualStatus = dialogView.findViewById<TextView>(R.id.textCarVisualStatus)
        val btnClearCustomImage = dialogView.findViewById<Button>(R.id.btnClearCustomImage)
        val checkShowSpeedometer = dialogView.findViewById<CheckBox>(R.id.checkShowSpeedometer)
        val checkSpeedMph = dialogView.findViewById<CheckBox>(R.id.checkSpeedMph)
        val checkCockpitMode = dialogView.findViewById<CheckBox>(R.id.checkCockpitMode)
        val checkAutoDimming = dialogView.findViewById<CheckBox>(R.id.checkAutoDimming)
        val checkFloatingMute = dialogView.findViewById<CheckBox>(R.id.checkFloatingMute)
        val seekUiScale = dialogView.findViewById<SeekBar>(R.id.seekUiScale)
        val textUiScaleValue = dialogView.findViewById<TextView>(R.id.textUiScaleValue)
        val btnResetUiScale = dialogView.findViewById<Button>(R.id.btnResetUiScale)
        val btnEnableMediaAccess = dialogView.findViewById<Button>(R.id.btnEnableMediaAccess)
        val textBootLaunchApp = dialogView.findViewById<TextView>(R.id.textBootLaunchApp)

        var draftBoot = prefs.bootLaunchPackage
        var draftLabel = prefs.bootLaunchLabel
        var draftPhoto = prefs.customCarPath
        var selectedPreset = prefs.carPreset
        var previousNonCockpitPreset = if (prefs.carPreset != PreferenceHelper.PRESET_COCKPIT) prefs.carPreset else prefs.lastCarPreset
        var selectedScale = prefs.carScale
        var selectedUiScale = prefs.uiScale.coerceIn(0.70f, 1.30f)
        var selectedAccent = prefs.accentColor

        fun updateUiScaleLabel() {
            val pct = (selectedUiScale * 100f).roundToInt()
            textUiScaleValue.text = if (abs(selectedUiScale - 1.0f) < 0.01f) {
                "Whole-Launcher DPI Scale: $pct% (Native)"
            } else {
                "Whole-Launcher DPI Scale: $pct%"
            }
        }
        seekUiScale.progress = ((selectedUiScale - 0.70f) / 0.05f).roundToInt().coerceIn(0, 12)
        updateUiScaleLabel()

        seekUiScale.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                selectedUiScale = 0.70f + (progress * 0.05f)
                updateUiScaleLabel()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        btnResetUiScale.setOnClickListener {
            selectedUiScale = 1.0f
            seekUiScale.progress = 6
            updateUiScaleLabel()
        }

        editVehicleName.setText(prefs.vehicleName)
        editLicensePlate.setText(prefs.licensePlate)
        editCity.setText(prefs.cityName)
        checkShowSpeedometer.isChecked = prefs.showSpeedometer
        checkSpeedMph.isChecked = prefs.speedUnitMph
        checkAutoDimming.isChecked = prefs.autoNightDimming
        checkFloatingMute.isChecked = prefs.floatingMuteEnabled

        btnEnableMediaAccess.text = "Permissions and feature access"
        textBootLaunchApp.text = "Auto-Launch on Cold Boot: ${prefs.bootLaunchLabel}"

        val sectionHeaders = listOf(
            R.id.sectionHeader1,
            R.id.sectionHeader2,
            R.id.sectionHeader3,
            R.id.sectionHeader4,
            R.id.sectionHeader5
        ).map { dialogView.findViewById<TextView>(it) }
        val btnPickCustomImage = dialogView.findViewById<Button>(R.id.btnPickCustomImage)
        val btnSaveSettings = dialogView.findViewById<Button>(R.id.btnSaveSettings)

        val presetButtons = mapOf(
            "wagonr" to dialogView.findViewById<Button>(R.id.btnPresetWagonR),
            "dzire" to dialogView.findViewById<Button>(R.id.btnPresetDzire),
            "bolero" to dialogView.findViewById<Button>(R.id.btnPresetBolero),
            PreferenceHelper.PRESET_HATCHBACK to dialogView.findViewById<Button>(R.id.btnPresetHatchback),
            PreferenceHelper.PRESET_SEDAN to dialogView.findViewById<Button>(R.id.btnPresetSedan),
            PreferenceHelper.PRESET_SUV to dialogView.findViewById<Button>(R.id.btnPresetSuv),
            PreferenceHelper.PRESET_SPORTS to dialogView.findViewById<Button>(R.id.btnPresetSports),
            PreferenceHelper.PRESET_EV to dialogView.findViewById<Button>(R.id.btnPresetEv),
            PreferenceHelper.PRESET_COCKPIT to dialogView.findViewById<Button>(R.id.btnPresetCockpit)
        )
        val sizeButtons = listOf(
            0.85f to dialogView.findViewById<Button>(R.id.btnSizeSmall),
            1.0f to dialogView.findViewById<Button>(R.id.btnSizeNormal),
            1.15f to dialogView.findViewById<Button>(R.id.btnSizeLarge)
        )
        val accentButtons = mapOf(
            R.id.btnAccentBlue to "#76B4FF",
            R.id.btnAccentCyan to "#00E5FF",
            R.id.btnAccentEmerald to "#10B981",
            R.id.btnAccentRed to "#EF4444",
            R.id.btnAccentAmber to "#F59E0B"
        )

        fun updateDialogSelectionsAndTheme() {
            val accentColor = parseAccentColor(selectedAccent)
            val accentStateList = ColorStateList.valueOf(accentColor)
            val subtleFill = ColorStateList.valueOf(
                Color.argb(36, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            )
            val defaultStroke = ColorStateList.valueOf(Color.parseColor("#2F3A50"))
            val transparentFill = ColorStateList.valueOf(Color.TRANSPARENT)

            sectionHeaders.forEach { it.setTextColor(accentColor) }
            checkShowSpeedometer.buttonTintList = accentStateList
            checkSpeedMph.buttonTintList = accentStateList
            checkCockpitMode.buttonTintList = accentStateList
            checkAutoDimming.buttonTintList = accentStateList
            checkFloatingMute.buttonTintList = accentStateList
            seekUiScale.progressTintList = accentStateList
            seekUiScale.thumbTintList = accentStateList
            btnResetUiScale.setTextColor(accentColor)
            btnSaveSettings.backgroundTintList = accentStateList
            btnSaveSettings.setTextColor(Color.parseColor("#101622"))
            (btnPickCustomImage as? MaterialButton)?.apply {
                setTextColor(accentColor)
                strokeColor = accentStateList
            }
            (btnEnableMediaAccess as? MaterialButton)?.apply {
                setTextColor(accentColor)
                strokeColor = accentStateList
            }

            val normalizedPreset = if (selectedPreset == "swift") PreferenceHelper.PRESET_HATCHBACK else selectedPreset
            presetButtons.forEach { (key, btn) ->
                val active = (key == normalizedPreset)
                (btn as? MaterialButton)?.apply {
                    strokeColor = if (active) accentStateList else defaultStroke
                    backgroundTintList = if (active) subtleFill else transparentFill
                }
            }

            sizeButtons.forEach { (scale, btn) ->
                val active = kotlin.math.abs(selectedScale - scale) < 0.05f
                (btn as? MaterialButton)?.apply {
                    strokeColor = if (active) accentStateList else defaultStroke
                    backgroundTintList = if (active) subtleFill else transparentFill
                }
            }

            accentButtons.forEach { (btnId, hex) ->
                val btn = dialogView.findViewById<Button>(btnId)
                val btnColor = parseAccentColor(hex)
                val active = hex.equals(selectedAccent, ignoreCase = true)
                (btn as? MaterialButton)?.apply {
                    strokeColor = ColorStateList.valueOf(btnColor)
                    backgroundTintList = if (active) {
                        ColorStateList.valueOf(
                            Color.argb(56, Color.red(btnColor), Color.green(btnColor), Color.blue(btnColor))
                        )
                    } else {
                        transparentFill
                    }
                }
            }
        }

        fun updateVisualStatusUI() {
            if (selectedPreset == PreferenceHelper.PRESET_CUSTOM && draftPhoto.isNotBlank()) {
                textCarVisualStatus.text = "Active visual: Custom Gallery Photo"
                btnClearCustomImage.visibility = View.VISIBLE
            } else {
                val label = carNames[selectedPreset] ?: when (selectedPreset) {
                    PreferenceHelper.PRESET_SEDAN -> "Sedan (Sport Silhouette)"
                    PreferenceHelper.PRESET_SUV -> "SUV (Crossover Silhouette)"
                    PreferenceHelper.PRESET_SPORTS -> "Sports GT (Supercar Silhouette)"
                    PreferenceHelper.PRESET_EV -> "Cyber EV (Electric Silhouette)"
                    PreferenceHelper.PRESET_COCKPIT -> "Virtual Cockpit (OBD-II)"
                    else -> "Hatchback"
                }
                textCarVisualStatus.text = "Active visual: $label"
                btnClearCustomImage.visibility = View.GONE
            }
            checkCockpitMode.setOnCheckedChangeListener(null)
            checkCockpitMode.isChecked = (selectedPreset == PreferenceHelper.PRESET_COCKPIT)
            checkCockpitMode.setOnCheckedChangeListener { _, isChecked ->
                selectedPreset = if (isChecked) {
                    PreferenceHelper.PRESET_COCKPIT
                } else {
                    previousNonCockpitPreset.takeIf { it != PreferenceHelper.PRESET_COCKPIT }
                        ?: PreferenceHelper.PRESET_HATCHBACK
                }
                updateVisualStatusUI()
            }
            updateDialogSelectionsAndTheme()
        }
        updateVisualStatusUI()

        presetButtons.forEach { (presetKey, btn) ->
            btn.setOnClickListener {
                val typed = editVehicleName.text.toString().trim()
                val autoName = typed.isBlank() || carNames.values.any { it.equals(typed, true) } ||
                    typed.equals("Hatchback", true) || typed.equals("Swift", true) ||
                    typed.equals("Suzuki Swift", true)
                if (autoName) carNames[presetKey]?.let { editVehicleName.setText(it) }
                if (presetKey != PreferenceHelper.PRESET_COCKPIT) {
                    previousNonCockpitPreset = presetKey
                }
                selectedPreset = presetKey
                updateVisualStatusUI()
            }
        }

        btnPickCustomImage.setOnClickListener {
            // Keep the draft alive while the photo picker is foregrounded.
            imagePickerLauncher.launch("image/*")
        }

        btnClearCustomImage.setOnClickListener {
            selectedPreset = PreferenceHelper.PRESET_HATCHBACK
            draftPhoto = ""
            updateVisualStatusUI()
        }

        sizeButtons.forEach { (scale, btn) ->
            btn.setOnClickListener {
                selectedScale = scale
                updateDialogSelectionsAndTheme()
            }
        }

        accentButtons.forEach { (btnId, hex) ->
            dialogView.findViewById<Button>(btnId).setOnClickListener {
                selectedAccent = hex
                updateDialogSelectionsAndTheme()
            }
        }

        dialogView.findViewById<Button>(R.id.btnPrivacy).setOnClickListener { showPrivacy() }
        btnEnableMediaAccess.setOnClickListener {
            showAccessChecklist()
        }

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
            .setView(dialogView)
            .create()

        val tabs = listOf(R.id.tab0, R.id.tab1, R.id.tab2, R.id.tab3)
        val layoutChoice = choices(dialogView.findViewById(R.id.page1), "App layout", layouts, gridIndex)
        val finishChoice = choices(dialogView.findViewById(R.id.page1), "Dashboard theme", listOf("Dark", "Silver Mist"), if (silver) 1 else 0)
        val sideChoice = choices(dialogView.findViewById(R.id.page2), "Steering wheel position", listOf("Right-hand drive", "Left-hand drive"), if (leftDrive) 1 else 0)
        val pages = listOf(R.id.page0, R.id.page1, R.id.page2, R.id.page3)
        fun selectTab(index: Int) {
            dialogView.findFocus()?.clearFocus()
            tabs.forEachIndexed { i, id ->
                val tab = dialogView.findViewById<TextView>(id)
                tab.background = if (i == index) createTintedPillDrawable(parseAccentColor(selectedAccent)) else null
                tab.setTextColor(if (i == index) Color.WHITE else Color.parseColor("#BCC8DC"))
                tab.isSelected = i == index
                dialogView.findViewById<View>(pages[i]).visibility = if (i == index) View.VISIBLE else View.GONE
            }
            dialogView.findViewById<View>(R.id.sectionScroll).scrollTo(0, 0)
        }
        tabs.forEachIndexed { index,id -> dialogView.findViewById<View>(id).setOnClickListener { selectTab(index) } }
        selectTab(0)
        bootPicked = { pkg,label ->
            draftBoot = pkg
            draftLabel = label
            textBootLaunchApp.text = "Auto-Launch on Cold Boot: $label"
        }
        var tempPhoto: File? = null
        var closed = false
        photoPicked = { uri ->
            btnSaveSettings.isEnabled = false
            btnPickCustomImage.isEnabled = false
            lifecycleScope.launch {
                var staged: File? = null
                try {
                    val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val tmp = File.createTempFile("picked-", ".img", cacheDir)
                        staged = tmp
                        requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                            tmp.outputStream().use { out ->
                                val buffer = ByteArray(8192)
                                var total = 0
                                while (true) {
                                    val size = input.read(buffer)
                                    if (size < 0) break
                                    total += size
                                    require(total <= 32 * 1024 * 1024)
                                    out.write(buffer, 0, size)
                                }
                            }
                        }
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(tmp.path, opts)
                        require(opts.outWidth > 0 && opts.outHeight > 0)
                        tmp
                    }
                    if (!closed) {
                        tempPhoto?.delete()
                        tempPhoto = file
                        staged = null
                        draftPhoto = file.path
                        selectedPreset = PreferenceHelper.PRESET_CUSTOM
                        updateVisualStatusUI()
                    }
                } catch (e: Exception) {
                    if (!closed) Toast.makeText(this@MainActivity, "Cannot read that photo", Toast.LENGTH_SHORT).show()
                } finally {
                    staged?.delete()
                    btnSaveSettings.isEnabled = true
                    btnPickCustomImage.isEnabled = true
                }
            }
        }
        dialog.setOnDismissListener {
            closed = true
            tempPhoto?.delete()
            bootPicked = null
            photoPicked = null
        }

        dialogView.findViewById<Button>(R.id.btnPickBootApp).setOnClickListener {
            openAppPicker(PreferenceHelper.KEY_BOOT_LAUNCH_PKG)
        }
        dialogView.findViewById<Button>(R.id.btnClearBootApp).setOnClickListener {
            draftBoot = ""
            draftLabel = "None (Stay on DashFlow)"
            textBootLaunchApp.text = "Auto-Launch on Cold Boot: None (Stay on DashFlow)"
        }

        dialogView.findViewById<Button>(R.id.btnCancelSettings).setOnClickListener {
            dialog.dismiss()
        }

        dialogView.findViewById<Button>(R.id.btnSaveSettings).setOnClickListener {
            val newName = editVehicleName.text.toString().trim()
            val newPlate = editLicensePlate.text.toString().trim()
            val newCity = editCity.text.toString().trim()

            val uiScaleChanged = abs(prefs.uiScale - selectedUiScale) >= 0.01f
            val pendingPhoto = tempPhoto
            if (pendingPhoto != null && draftPhoto == pendingPhoto.path && selectedPreset == PreferenceHelper.PRESET_CUSTOM) {
                val dest = File(filesDir, "custom_car_display.png")
                if (!pendingPhoto.renameTo(dest)) {
                    Toast.makeText(this, "Unable to save photo", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                draftPhoto = dest.path
            } else if (pendingPhoto != null && draftPhoto == pendingPhoto.path) {
                draftPhoto = prefs.customCarPath
            }
            prefs.customCarPath = draftPhoto
            prefs.bootLaunchPackage = draftBoot
            prefs.bootLaunchLabel = draftLabel
            prefs.vehicleName = if (newName.isNotBlank()) newName else PreferenceHelper.DEFAULT_VEHICLE_NAME
            prefs.licensePlate = newPlate
            if (selectedPreset != PreferenceHelper.PRESET_COCKPIT) {
                prefs.lastCarPreset = selectedPreset
            } else if (prefs.carPreset != PreferenceHelper.PRESET_COCKPIT) {
                prefs.lastCarPreset = prefs.carPreset
            }
            prefs.carPreset = selectedPreset
            prefs.carScale = selectedScale
            prefs.uiScale = selectedUiScale
            prefs.accentColor = selectedAccent
            prefs.showSpeedometer = checkShowSpeedometer.isChecked
            prefs.speedUnitMph = checkSpeedMph.isChecked
            if (prefs.autoNightDimming && !checkAutoDimming.isChecked) {
                brightnessHelper.restore(store.getString("pref_brightness", null) ?: "AUTO")
            }
            prefs.autoNightDimming = checkAutoDimming.isChecked
            prefs.floatingMuteEnabled = checkFloatingMute.isChecked

            if (!splitActive) FloatingMuteService.sync(this)
            refreshAccessChecklist()
            if (prefs.showSpeedometer && speedometerHelper.hasLocationPermission()) {
                speedometerHelper.start()
            } else {
                speedometerHelper.stop()
            }

            if (prefs.autoNightDimming) {
                brightnessHelper.applySunBasedDimming(weatherService.isNightTimeNow())
            }

            val cityChanged = newCity.isNotBlank() && !newCity.equals(prefs.cityName, ignoreCase = true)
            if (cityChanged) {
                prefs.cityName = newCity
                loadWeather()
            }

            applyVehicleCustomizations()
            applyTelemetrySettings()
            dialog.dismiss()
            val changed = gridIndex != layoutChoice() || silver != (finishChoice() == 1) || leftDrive != (sideChoice() == 1)
            store.edit().putInt("layoutIndex", layoutChoice()).putBoolean("silver", finishChoice() == 1)
                .putBoolean("leftDrive", sideChoice() == 1).apply()
            if (uiScaleChanged || changed) {
                Toast.makeText(this, "Applying dashboard...", Toast.LENGTH_SHORT).show()
                recreate()
            } else {
                Toast.makeText(this, "Vehicle settings applied!", Toast.LENGTH_SHORT).show()
            }
        }

        dialog.show()
        val maxDialogWidth = (resources.displayMetrics.density * 780).toInt()
        val targetWidth = minOf((resources.displayMetrics.widthPixels * 0.84f).toInt(), maxDialogWidth)
        val maxHeight = (resources.displayMetrics.heightPixels * 0.90f).toInt()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.window?.setLayout(targetWidth, maxHeight)
    }

    private val layouts = listOf("Classic", "Balanced", "Extended", "Compact")
    private val gridIndex by lazy { store.getInt("layoutIndex", 0).coerceIn(0, 3) }
    private val silver by lazy { store.getBoolean("silver", false) }
    private val leftDrive by lazy { store.getBoolean("leftDrive", false) }
    private val ink get() = if (silver) Color.rgb(29, 34, 45) else Color.WHITE
    private val extras = mutableListOf<Triple<Int, ImageView, TextView>>()
    private var extraGrid: LinearLayout? = null
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun homeAccent() = if (silver && prefs.accentColor == PreferenceHelper.DEFAULT_ACCENT_COLOR) Color.rgb(24, 97, 198) else if (silver) androidx.core.graphics.ColorUtils.blendARGB(
        parseAccentColor(), Color.BLACK, 0.38f) else parseAccentColor()

    private fun choices(parent: LinearLayout, title: String, options: List<String>, selected: Int): () -> Int {
        val group = RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
        options.forEach { label ->
            val item = RadioButton(this).apply {
                id = View.generateViewId()
                text = label
                setTextColor(Color.WHITE)
                buttonTintList = ColorStateList.valueOf(parseAccentColor())
                setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            group.addView(item, RadioGroup.LayoutParams(0, dp(46), 1f))
        }
        group.check(group.getChildAt(selected).id)
        parent.addView(group, 0)
        parent.addView(TextView(this).apply { text = title; setTextColor(parseAccentColor()) }, 0)
        return { group.indexOfChild(group.findViewById<View>(group.checkedRadioButtonId)) }
    }

    private fun dockSurface(active: Boolean): Drawable {
        val tint = homeAccent()
        val surface = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(if (active) androidx.core.graphics.ColorUtils.setAlphaComponent(tint, 38) else Color.TRANSPARENT)
        }
        return RippleDrawable(ColorStateList.valueOf(0x19000000), surface, null)
    }

    private fun frost(view: View) {
        val surface = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(249,250,252), Color.rgb(241,243,246))).apply {
            cornerRadius = dp(13).toFloat()
            setStroke(1, 0x70FFFFFF)
        }
        view.background = RippleDrawable(ColorStateList.valueOf(0x22000000), surface, null)
        view.elevation = 0f
    }

    private fun configureDashboard() = with(binding) {
        // Swap panel anchors without changing text, artwork or widget ordering.
        rootLayout.layoutDirection = View.LAYOUT_DIRECTION_LTR
        if (leftDrive) {
            fun anchor(view: View, edit: androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.() -> Unit) {
                view.layoutParams = (view.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams).apply(edit)
            }
            anchor(rightPanelContainer) {
                startToEnd = -1
                startToStart = 0
                endToEnd = -1
                endToStart = guidelineCenter.id
                marginEnd = resources.getDimensionPixelSize(R.dimen.panel_gap)
            }
            anchor(clockContainer) { startToStart = -1; startToEnd = guidelineCenter.id }
            for (panel in listOf(carFrameContainer, vehicleInfoContainer, mediaControllerBar, togglesContainer)) {
                anchor(panel) {
                    startToStart = -1
                    startToEnd = guidelineCenter.id
                    endToStart = -1
                    endToEnd = 0
                    marginEnd = 0
                }
            }
            anchor(speedometerContainer) { endToStart = -1; endToEnd = 0; marginEnd = 0 }
        }
        playingBars.apply {
            layoutParams = layoutParams.apply { width = dp(34); height = dp(34) }
            background = GradientDrawable().apply { cornerRadius = dp(6).toFloat(); setColor(0x18000000) }
            clipToOutline = true
        }
        if (silver) {
            root.setBackgroundColor(Color.rgb(203,206,210))
            rootLayout.background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(229,232,236), Color.rgb(202,207,214)))
            listOf(cardAndroidAuto, cardCarPlay, cardYouTube, cardSettings, cardAllApps,
                navigationPane, btnHomeCockpit, mediaControllerBar, togglesContainer, exitSplit).forEach { frost(it) }
            togglesContainer.setPadding(dp(4), dp(4), dp(4), dp(4))
            for (button in listOf(btnBluetooth, btnVolume, btnBrightness)) {
                button.background = dockSurface(false)
            }
            listOf(textClock, meridiem, textWeather, textSpeedValue, textVehicleName,
                textMediaArtist, textMediaTitle, labelWifi, labelBluetooth, labelBrightness, labelVolume,
                textCardAA, textCardCarPlay, textCardYouTube, textCardSettings, textCardAllApps,
                navigationPane, exitSplit).forEach { it.setTextColor(ink) }
            listOf(iconBluetooth, iconBrightness, iconCardSettings, iconCardAllApps, iconHomeCockpit,
                btnMediaPrev, btnMediaNext).forEach { it.setColorFilter(ink) }
        }
        for (icon in listOf(iconCardSettings, iconCardAllApps)) {
            icon.imageTintList = ColorStateList.valueOf(ink)
        }
        if (gridIndex != 0) buildGrid()
    }

    private fun buildGrid() = with(binding) {
        // Stable slot IDs preserve customizations when switching grid sizes.
        val order = when (gridIndex) {
            1 -> listOf(1,2,4,5)
            2 -> listOf(1,2,4,5,6,3)
            else -> listOf(1,2,4,5,6,3,7)
        } + listOf(-1,-2)
        val columns = if (gridIndex == 3) 3 else 2
        val grid = AppTileGrid(this@MainActivity, columns)
        extraGrid = grid
        rightPanelContainer.addView(grid, 0, LinearLayout.LayoutParams(-1, 0, 2f))
        val existing = mapOf(1 to cardAndroidAuto, 2 to cardCarPlay, 3 to cardYouTube,
            -1 to cardSettings, -2 to cardAllApps)
        order.chunked(columns).forEach { items ->
            val row = grid.addRow()
            items.forEach { slot ->
                val tile = existing[slot] ?: LinearLayout(this@MainActivity).apply {
                    setBackgroundResource(R.drawable.bg_card_frosted_square)
                    if (silver) frost(this)
                    isFocusable = true
                    val icon = ImageView(context)
                    val label = TextView(context).apply { setTextColor(ink) }
                    addView(icon)
                    addView(label)
                    extras.add(Triple(slot, icon, label))
                    setOnClickListener { launchTileOrPrompt(slot, prefs.getTileConfig(slot)) }
                    setOnLongClickListener { showTileCustomizerDialog(slot); true }
                }
                (tile.parent as? android.view.ViewGroup)?.removeView(tile)
                grid.addTile(row, tile)
            }
        }
        renderCustomTiles()
    }

    private fun setupCards() {
        val tileSlots = listOf(
            Triple(1, binding.cardAndroidAuto, binding.iconCardAA to binding.textCardAA),
            Triple(2, binding.cardCarPlay, binding.iconCardCarPlay to binding.textCardCarPlay),
            Triple(3, binding.cardYouTube, binding.iconCardYouTube to binding.textCardYouTube)
        )

        tileSlots.forEach { (slot, cardView, _) ->
            cardView.setOnClickListener {
                val config = prefs.getTileConfig(slot)
                launchTileOrPrompt(slot, config)
            }
            cardView.setOnLongClickListener {
                showTileCustomizerDialog(slot)
                true
            }
        }
        renderCustomTiles()

        // Universal Rectangle Tiles: System Settings (long-press opens Dashboard Customizer) & All Apps
        binding.cardSettings.setOnClickListener {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
        binding.cardSettings.setOnLongClickListener {
            showVehicleSettingsDialog()
            true
        }

        binding.cardAllApps.setOnClickListener {
            val intent = Intent(this, AppDrawerActivity::class.java)
            startActivity(intent)
        }
    }

    private fun renderCustomTiles() {
        val tileViews = listOf(
            Triple(1, binding.iconCardAA, binding.textCardAA),
            Triple(2, binding.iconCardCarPlay, binding.textCardCarPlay),
            Triple(3, binding.iconCardYouTube, binding.textCardYouTube)
        )
        (tileViews + extras).forEach { (slot, iconView, textView) ->
            val config = prefs.getTileConfig(slot)
            textView.text = config.label
            iconView.clearColorFilter()
            iconView.imageTintList = null

            when (config.iconMode) {
                PreferenceHelper.ICON_MODE_AA -> {
                    iconView.setImageResource(R.drawable.ic_aa_custom)
                }
                PreferenceHelper.ICON_MODE_CARPLAY -> {
                    iconView.setImageResource(R.drawable.ic_carplay_custom)
                }
                PreferenceHelper.ICON_MODE_YOUTUBE -> {
                    iconView.setImageResource(R.drawable.ic_youtube)
                    iconView.setColorFilter(Color.parseColor("#FF0000"))
                }
                else -> {
                    try {
                        val appIcon = packageManager.getApplicationIcon(config.packageName)
                        iconView.setImageDrawable(appIcon)
                    } catch (_: Exception) {
                        iconView.setImageResource(when (slot) {
                            4 -> R.drawable.ic_radio_mist
                            5 -> R.drawable.ic_music_mist
                            6 -> R.drawable.ic_map_mist
                            7 -> R.drawable.ic_phone_mist
                            else -> R.drawable.ic_apps
                        })
                        iconView.setColorFilter(when (slot) {
                            4 -> Color.rgb(143, 92, 238)
                            5 -> Color.rgb(240, 57, 106)
                            6 -> Color.rgb(47, 146, 225)
                            7 -> Color.rgb(22, 179, 96)
                            else -> ink
                        })
                    }
                }
            }
        }
    }

    private fun showTileCustomizerDialog(
        slot: Int,
        overridePkg: String? = null,
        overrideLabel: String? = null,
        overrideIconMode: String? = null
    ) {
        val current = prefs.getTileConfig(slot)
        var selectedPkg = overridePkg ?: current.packageName
        var selectedIconMode = overrideIconMode ?: current.iconMode

        val dialogView = layoutInflater.inflate(R.layout.dialog_customize_tile, null)
        val textTitle = dialogView.findViewById<TextView>(R.id.textTileDialogTitle)
        val textBoundAppInfo = dialogView.findViewById<TextView>(R.id.textBoundAppInfo)
        val editTileLabel = dialogView.findViewById<EditText>(R.id.editTileLabel)
        val btnChangeTileApp = dialogView.findViewById<Button>(R.id.btnChangeTileApp)
        val btnResetTile = dialogView.findViewById<Button>(R.id.btnResetTile)
        val btnCancelTile = dialogView.findViewById<Button>(R.id.btnCancelTile)
        val btnSaveTile = dialogView.findViewById<Button>(R.id.btnSaveTile)

        val sectionHeaders = listOf(
            R.id.tileSectionApp,
            R.id.tileSectionLabel,
            R.id.tileSectionIcon
        ).map { dialogView.findViewById<TextView>(it) }

        val iconButtons = mapOf(
            PreferenceHelper.ICON_MODE_APP to dialogView.findViewById<Button>(R.id.btnIconModeApp),
            PreferenceHelper.ICON_MODE_AA to dialogView.findViewById<Button>(R.id.btnIconModeAA),
            PreferenceHelper.ICON_MODE_CARPLAY to dialogView.findViewById<Button>(R.id.btnIconModeCarPlay),
            PreferenceHelper.ICON_MODE_YOUTUBE to dialogView.findViewById<Button>(R.id.btnIconModeYouTube)
        )

        textTitle.text = "Customize Tile #$slot"
        editTileLabel.setText(overrideLabel ?: current.label)

        fun resolveAppDisplayName(pkg: String): String {
            return try {
                val appInfo = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(appInfo).toString()
            } catch (_: Exception) {
                "Not installed"
            }
        }
        textBoundAppInfo.text = "${resolveAppDisplayName(selectedPkg)} ($selectedPkg)"

        val accentColor = parseAccentColor()
        val accentStateList = ColorStateList.valueOf(accentColor)
        val subtleFill = ColorStateList.valueOf(
            Color.argb(36, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        )
        val defaultStroke = ColorStateList.valueOf(Color.parseColor("#2F3A50"))
        val transparentFill = ColorStateList.valueOf(Color.TRANSPARENT)

        sectionHeaders.forEach { it.setTextColor(accentColor) }
        btnSaveTile.backgroundTintList = accentStateList
        btnSaveTile.setTextColor(Color.parseColor("#101622"))
        (btnChangeTileApp as? MaterialButton)?.apply {
            setTextColor(accentColor)
            strokeColor = accentStateList
        }

        fun updateIconModeUI() {
            iconButtons.forEach { (mode, btn) ->
                val active = mode == selectedIconMode
                (btn as? MaterialButton)?.apply {
                    strokeColor = if (active) accentStateList else defaultStroke
                    backgroundTintList = if (active) subtleFill else transparentFill
                }
            }
        }
        updateIconModeUI()

        iconButtons.forEach { (mode, btn) ->
            btn.setOnClickListener {
                selectedIconMode = mode
                updateIconModeUI()
            }
        }

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
            .setView(dialogView)
            .create()

        btnChangeTileApp.setOnClickListener {
            dialog.dismiss()
            openTileAppPicker(slot, reopenCustomizer = true)
        }

        btnResetTile.setOnClickListener {
            val def = prefs.resetTileConfig(slot)
            renderCustomTiles()
            dialog.dismiss()
            Toast.makeText(this, "Tile #$slot reset to ${def.label}", Toast.LENGTH_SHORT).show()
        }

        btnCancelTile.setOnClickListener {
            dialog.dismiss()
        }

        btnSaveTile.setOnClickListener {
            val newLabel = editTileLabel.text.toString().trim().ifEmpty {
                PreferenceHelper.defaultTileConfig(slot).label
            }
            prefs.saveTileConfig(slot, TileConfig(selectedPkg, newLabel, selectedIconMode))
            renderCustomTiles()
            dialog.dismiss()
            Toast.makeText(this, "Tile updated: $newLabel", Toast.LENGTH_SHORT).show()
        }

        dialog.show()
        val maxDialogWidth = (resources.displayMetrics.density * 560).toInt()
        val targetWidth = minOf((resources.displayMetrics.widthPixels * 0.80f).toInt(), maxDialogWidth)
        val maxHeight = (resources.displayMetrics.heightPixels * 0.90f).toInt()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.window?.setLayout(targetWidth, maxHeight)
    }

    private fun setupToggles() {
        // Wi-Fi Toggle
        binding.btnWifi.setOnClickListener {
            toggleWifiAction()
        }
        binding.btnWifi.setOnLongClickListener {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            true
        }

        // Bluetooth Settings
        binding.btnBluetooth.setOnClickListener {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }

        // Screen Brightness Cycle
        binding.btnBrightness.setOnClickListener {
            val mode = brightnessHelper.cycleBrightness()
            store.edit().putString("pref_brightness", mode.name).apply()
        }
        binding.btnBrightness.setOnLongClickListener {
            brightnessHelper.requestWriteSettingsPermissionIfNeeded()
            true
        }

        // Media Volume Toggle (Mute / Unmute)
        binding.btnVolume.setOnClickListener {
            toggleVolumeMute()
        }
        binding.btnVolume.setOnLongClickListener {
            startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
            true
        }
    }

    private data class AccessRow(
        val title: String,
        val details: String,
        val granted: Boolean,
        val enabled: Boolean = true,
        val request: () -> Unit
    )

    private var accessList: android.widget.LinearLayout? = null

    private fun accessRows() = listOf(
        AccessRow("Precise location", "GPS speed runs locally. Nearby weather separately shares rounded coordinates with Open-Meteo only if selected.",
            speedometerHelper.hasLocationPermission(), prefs.showSpeedometer) {
            if (store.getBoolean("askedLocation", false) &&
                !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
                openAppInfoSettings()
            } else {
                store.edit().putBoolean("askedLocation", true).apply()
                locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION))
            }
        },
        AccessRow("Notification access", "Android grants broad notification access. DashFlow uses media sessions for track details and playback controls.",
            mediaSessionHelper.hasNotificationAccess()) { mediaSessionHelper.openNotificationAccessSettings() },
        AccessRow("Modify system settings", "Lets brightness controls change the device display brightness.",
            Settings.System.canWrite(this)) { brightnessHelper.requestWriteSettingsPermissionIfNeeded() },
        AccessRow("Display over other apps", "Keeps the floating mute button available over other apps.",
            Settings.canDrawOverlays(this), prefs.floatingMuteEnabled) { openOverlayPermissionSettings() }
    )

    private fun refreshAccessChecklist() {
        val rows = accessRows()
        val missing = rows.count { it.enabled && !it.granted }
        binding.accessWarning.visibility = if (missing > 0) View.VISIBLE else View.GONE
        binding.accessWarning.text = "!  $missing"
        binding.accessWarning.contentDescription = "Review permissions. Missing access for $missing features."
        val list = accessList ?: return
        list.removeAllViews()
        val inset = (resources.displayMetrics.density * 12).roundToInt()
        for (row in rows) {
            val status = when {
                row.granted -> "Granted"
                !row.enabled -> "Feature off"
                else -> "Grant access"
            }
            val item = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(inset, inset, inset, inset)
                if (!row.granted) {
                    isFocusable = true
                    setOnClickListener { row.request() }
                }
            }
            item.addView(TextView(this).apply {
                text = "${row.title}  ·  $status"
                textSize = 16f
                setTextColor(Color.parseColor(if (row.granted) "#80DABF" else "#91C3FF"))
            })
            item.addView(TextView(this).apply {
                text = row.details
                textSize = 14f
                setTextColor(Color.parseColor("#D5DDEA"))
            })
            list.addView(item)
        }
    }

    private fun showAccessChecklist() {
        val list = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        accessList = list
        refreshAccessChecklist()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Permissions and feature access")
            .setView(android.widget.ScrollView(this).apply { addView(list) })
            .setNeutralButton("App info") { _, _ -> openAppInfoSettings() }
            .setPositiveButton("Done", null)
            .setOnDismissListener { accessList = null }
            .show()
    }

    private fun openAppInfoSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {}
    }

    private fun openOverlayPermissionSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Enable 'Display over other apps' in Settings", Toast.LENGTH_LONG).show()
        }
    }

    private fun toggleVolumeMute() {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (current > 0) {
            lastNonZeroVolume = current
            prefs.lastMediaVolume = current
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
            Toast.makeText(this, "Muted", Toast.LENGTH_SHORT).show()
        } else {
            val saved = if (prefs.lastMediaVolume > 0) prefs.lastMediaVolume else lastNonZeroVolume
            val target = if (saved > 0) saved else (audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 0.6).toInt()
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI or AudioManager.FLAG_PLAY_SOUND)
            Toast.makeText(this, "Unmuted ($target)", Toast.LENGTH_SHORT).show()
        }
        updateVolumeState()
    }

    private fun updateVolumeState() {
        try {
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (current == 0) {
                binding.iconVolume.setImageResource(R.drawable.ic_volume_mute)
                binding.labelVolume.text = "Muted"
                binding.iconVolume.setColorFilter(if (silver) Color.DKGRAY else ContextCompat.getColor(this, R.color.text_secondary))
            } else {
                binding.iconVolume.setImageResource(R.drawable.ic_volume_up)
                binding.labelVolume.text = "Volume"
                binding.iconVolume.setColorFilter(ink)
            }
        } catch (_: Exception) {}
    }

    private fun toggleWifiAction() {
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val panelIntent = Intent(Settings.Panel.ACTION_WIFI)
                startActivity(panelIntent)
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
        } else {
            try {
                val isEnabled = wifiManager.isWifiEnabled
                wifiManager.isWifiEnabled = !isEnabled
                Toast.makeText(
                    this,
                    if (!isEnabled) "Wi-Fi Enabled" else "Wi-Fi Disabled",
                    Toast.LENGTH_SHORT
                ).show()
                updateWifiState()
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
        }
    }

    private fun updateWifiState() {
        try {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val isEnabled = wifiManager.isWifiEnabled
            val accentColor = homeAccent()
            if (isEnabled) {
                binding.btnWifi.background = if (silver) dockSurface(true) else createTintedPillDrawable(accentColor)
                binding.iconWifi.setColorFilter(accentColor)
            } else {
                if (silver) binding.btnWifi.background = dockSurface(false) else binding.btnWifi.setBackgroundResource(R.drawable.bg_toggle_pill)
                binding.iconWifi.setColorFilter(ink)
            }
        } catch (_: Exception) {}
    }

    private val nearbyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && prefs.weatherMode == WeatherMode.NEARBY) {
            loadWeather()
        } else if (!granted && prefs.weatherMode == WeatherMode.NEARBY) {
            prefs.weatherMode = WeatherMode.CITY
            Toast.makeText(this, "Location unavailable. Using your saved city.", Toast.LENGTH_LONG).show()
            loadWeather()
        }
    }

    private var privacyPopup: AlertDialog? = null

    private fun showPrivacy() {
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(10))
        }
        fun info(message: String) {
            list.addView(TextView(this).apply {
                text = message
                textSize = 14f
                setTextColor(Color.rgb(210,218,232))
                setPadding(0, dp(8), 0, dp(6))
            })
        }
        fun action(label: String, click: () -> Unit) {
            list.addView(Button(this).apply {
                text = label
                styleDarkButton(this)
                filterTouchesWhenObscured = true
                setOnClickListener { click() }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
        info("Weather · Open-Meteo over HTTPS. Changes apply immediately. GPS speed works in every mode.")
        val modes = RadioGroup(this)
        for ((mode, label) in listOf(
            WeatherMode.CITY to "Saved city · send city or city coordinates",
            WeatherMode.NEARBY to "Nearby · share location rounded to 0.1°",
            WeatherMode.OFF to "Off · no weather requests"
        )) {
            modes.addView(RadioButton(this).apply {
                id = View.generateViewId()
                tag = mode
                filterTouchesWhenObscured = true
                text = label
                minHeight = dp(44)
                setTextColor(Color.WHITE)
                buttonTintList = ColorStateList.valueOf(Color.rgb(123,185,255))
                isChecked = prefs.weatherMode == mode
            })
        }
        list.addView(modes)
        info("Nearby uses the last known location. If unavailable, the saved city is used. Open-Meteo also receives your IP address.")
        val popup = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Privacy & security")
            .setView(android.widget.ScrollView(this).apply { addView(list) })
            .setPositiveButton("Done", null).create()
        modes.setOnCheckedChangeListener { group, id ->
            val mode = group.findViewById<RadioButton>(id)?.tag as? WeatherMode ?: return@setOnCheckedChangeListener
            if (mode == prefs.weatherMode) return@setOnCheckedChangeListener
            prefs.weatherMode = mode
            if (mode == WeatherMode.NEARBY && !hasWeatherLocation()) {
                weatherJob?.cancel()
                popup.dismiss()
                nearbyPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            } else loadWeather()
        }
        info("On this device · Vehicle details, custom photo, shortcuts, hidden app choices, paired adapter selection and weather cache. Hidden apps are still accessible. Live OBD readings stay local.")
        info("Tap an access type to manage it in Android. Special access may have its own settings page.")
        fun manage(label: String, granted: Boolean, open: () -> Unit) {
            action(label + if (granted) " · Granted" else " · Not granted", open)
        }
        manage("Location (approximate or precise)", hasWeatherLocation()) { openAppInfoSettings() }
        manage("Precise GPS speed", speedometerHelper.hasLocationPermission()) { openAppInfoSettings() }
        manage("Bluetooth connection", obdManager.hasBluetoothPermissions()) { openAppInfoSettings() }
        manage("Notification access", mediaSessionHelper.hasNotificationAccess()) { mediaSessionHelper.openNotificationAccessSettings() }
        manage("Display over other apps", Settings.canDrawOverlays(this)) { openOverlayPermissionSettings() }
        manage("Modify system settings", Settings.System.canWrite(this)) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            } catch (_: Exception) { openAppInfoSettings() }
        }
        info("Internet and launcher app visibility are built in. Turn off weather above to stop DashFlow’s online requests. Other apps manage their own data.")
        action("Delete all DashFlow data") {
            val confirm = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Reset DashFlow?")
                .setMessage("Permanently erase this launcher’s settings, saved photo copy, hidden app choices and cache. DashFlow will close. Other apps and original photos stay on the device.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete data") { _, _ ->
                    val cleared = runCatching { getSystemService(android.app.ActivityManager::class.java)
                        .clearApplicationUserData() }.getOrDefault(false)
                    if (!cleared) openAppInfoSettings()
                }.create()
            styleDashboardDialog(confirm)
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                filterTouchesWhenObscured = true
                setTextColor(Color.rgb(255, 135, 135))
            }
        }
        privacyPopup = popup
        popup.setOnDismissListener { if (privacyPopup === popup) privacyPopup = null }
        styleDashboardDialog(popup)
    }

    private fun hasWeatherLocation() = ContextCompat.checkSelfPermission(this,
        Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private var weatherJob: kotlinx.coroutines.Job? = null

    private fun loadWeather() {
        weatherJob?.cancel()
        val off = prefs.weatherMode == WeatherMode.OFF
        binding.iconWeather.visibility = if (off) View.GONE else View.VISIBLE
        val cached = if (off) "Weather off" else prefs.cachedWeather
        binding.textWeather.text = cached
        binding.textCockpitWeather.text = cached
        if (off) return
        updateWeatherIcon(prefs.weatherCode)

        weatherJob = lifecycleScope.launch {
            val loc = if (prefs.weatherMode == WeatherMode.NEARBY && hasWeatherLocation())
                speedometerHelper.getLastKnownLocation() else null
            val result = weatherService.fetchWeather(loc?.latitude, loc?.longitude)
            binding.textWeather.text = result.displayText
            binding.textCockpitWeather.text = result.displayText
            updateWeatherIcon(result.weatherCode)
            if (prefs.autoNightDimming) {
                brightnessHelper.applySunBasedDimming(weatherService.isNightTimeNow())
            }
        }
    }

    private fun updateWeatherIcon(code: Int) {
        val iconRes = when (code) {
            0 -> R.drawable.ic_weather_sunny
            1, 2, 3 -> R.drawable.ic_weather_cloudy
            51, 53, 55, 61, 63, 65, 80, 81, 82 -> R.drawable.ic_weather_drizzle
            else -> R.drawable.ic_weather_drizzle
        }
        binding.iconWeather.setImageResource(iconRes)
    }

    private fun launchTileOrPrompt(slot: Int, config: TileConfig) {
        if (config.packageName.isBlank()) {
            openTileAppPicker(slot, reopenCustomizer = false)
            return
        }
        val launchIntent = packageManager.getLaunchIntentForPackage(config.packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
        } else {
            Toast.makeText(
                this,
                "${config.label} not installed — choose an app for this tile.",
                Toast.LENGTH_LONG
            ).show()
            openTileAppPicker(slot, reopenCustomizer = false)
        }
    }

    private fun openTileAppPicker(slot: Int, reopenCustomizer: Boolean) {
        targetRebindKey = null
        targetTileSlot = slot
        reopenTileCustomizerAfterPick = reopenCustomizer
        val intent = Intent(this, AppDrawerActivity::class.java).apply {
            action = AppDrawerActivity.ACTION_PICK_APP
        }
        appPickerLauncher.launch(intent)
    }

    private fun openAppPicker(rebindKey: String) {
        targetTileSlot = null
        reopenTileCustomizerAfterPick = false
        targetRebindKey = rebindKey
        val intent = Intent(this, AppDrawerActivity::class.java).apply {
            action = AppDrawerActivity.ACTION_PICK_APP
        }
        appPickerLauncher.launch(intent)
    }

    private fun hideSystemUI() {
        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemUI()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (splitActive) returnToDashboard() else if (navigationPage) showPage(false)
    }
}

// Only infer the opposite pane for a full-height, edge-aligned dashboard.
internal fun misplacedNavigationTarget(leftDrive: Boolean, dashboard: android.graphics.Rect,
                                       display: android.graphics.Rect): String? {
    if (display.isEmpty || dashboard.isEmpty || dashboard.height() < display.height() * 0.8 ||
        dashboard.width() > display.width() * 0.85) return null
    val margin = display.width() / 10
    return when {
        leftDrive && dashboard.left <= display.left + margin -> "left"
        !leftDrive && dashboard.right >= display.right - margin -> "right"
        else -> null
    }
}
