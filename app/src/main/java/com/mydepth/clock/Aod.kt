package com.mydepth.clock

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.animation.ValueAnimator
import java.util.Calendar

object AodPrefs {
    fun enabled(c: Context) = Store.prefs(c).getBoolean("aod_on", false)
    fun chargingOnly(c: Context) = Store.prefs(c).getBoolean("aod_charging", true)
    fun setEnabled(c: Context, v: Boolean) = Store.prefs(c).edit().putBoolean("aod_on", v).apply()
    fun setChargingOnly(c: Context, v: Boolean) = Store.prefs(c).edit().putBoolean("aod_charging", v).apply()

    /** 0 = glowing outline (default), 1 = dimmed photo. */
    fun style(c: Context) = Store.prefs(c).getInt("aod_style", 0)
    fun setStyle(c: Context, v: Int) = Store.prefs(c).edit().putInt("aod_style", v).apply()

    /** Lock-screen wake animation: 0 off, 1 glowing outline, 2 depth motion, 3 live motion (falls back to depth motion). */
    val wakeNames = listOf("Off", "Outline", "Depth motion", "Live motion")
    fun wakeStyle(c: Context) = Store.prefs(c).getInt("wake_style", 3)
    fun setWakeStyle(c: Context, v: Int) = Store.prefs(c).edit().putInt("wake_style", v).apply()

    /** Battery savers. */
    val timeoutNames = listOf("15 min", "30 min", "1 hour", "Never")
    private val timeoutMins = intArrayOf(15, 30, 60, 0)
    fun timeoutIndex(c: Context) = Store.prefs(c).getInt("aod_timeout", 1)
    fun setTimeoutIndex(c: Context, v: Int) = Store.prefs(c).edit().putInt("aod_timeout", v).apply()
    fun timeoutMs(c: Context): Long = timeoutMins[timeoutIndex(c).coerceIn(0, 3)] * 60_000L

    val minBatteryNames = listOf("Off", "15%", "30%", "50%")
    private val minBatteryVals = intArrayOf(0, 15, 30, 50)
    fun minBatteryIndex(c: Context) = Store.prefs(c).getInt("aod_min_batt", 2)
    fun setMinBatteryIndex(c: Context, v: Int) = Store.prefs(c).edit().putInt("aod_min_batt", v).apply()
    fun minBattery(c: Context) = minBatteryVals[minBatteryIndex(c).coerceIn(0, 3)]

    fun batteryLevel(c: Context): Int =
        (c.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    /** Too little battery (and not charging)? */
    fun batteryTooLow(c: Context): Boolean = !isCharging(c) && minBattery(c) > 0 && batteryLevel(c) in 0 until minBattery(c)

    fun isCharging(c: Context): Boolean =
        (c.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).isCharging

    fun startService(c: Context) {
        val i = Intent(c, AodService::class.java)
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
    }

    fun stopService(c: Context) { c.stopService(Intent(c, AodService::class.java)) }
}

/**
 * Background helper: when the screen turns off, it opens the dimmed depth clock screen.
 * Needs the "Display over other apps" permission so Android lets it open a screen from the background.
 */
class AodService : Service() {
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> maybeShowAod()
                Intent.ACTION_USER_PRESENT -> AodActivity.suppressed = false
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED)
        else registerReceiver(screenReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(7, n)
        }
        if (!AodPrefs.enabled(this)) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        try { unregisterReceiver(screenReceiver) } catch (e: Exception) {}
        super.onDestroy()
    }

    private fun maybeShowAod() {
        if (!AodPrefs.enabled(this)) return
        if (AodPrefs.chargingOnly(this) && !AodPrefs.isCharging(this)) return
        if (AodPrefs.batteryTooLow(this)) return
        if (AodActivity.suppressed) return
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) return
        // User pressed power while the AOD was showing -> let the screen really go off.
        if (AodActivity.visible || SystemClock.elapsedRealtime() - AodActivity.lastVisibleAt < 2500) return
        try {
            startActivity(
                Intent(this, AodActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            )
        } catch (e: Exception) {
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel("aod", "Always-On depth clock", NotificationManager.IMPORTANCE_MIN)
            )
            Notification.Builder(this, "aod")
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Always-On depth clock is ready")
                .setContentIntent(open)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Always-On depth clock is ready")
                .setContentIntent(open)
                .setPriority(Notification.PRIORITY_MIN)
                .setOngoing(true)
                .build()
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (AodPrefs.enabled(context)) try { AodPrefs.startService(context) } catch (e: Exception) {}
        try { Daily.schedule(context) } catch (e: Exception) {}
    }
}

/**
 * The Always-On screen: glowing outline of the subject + clock on black.
 * Unlock or double-tap: the outline smoothly turns into the full wallpaper, then this screen closes.
 */
class AodActivity : Activity() {
    companion object {
        @Volatile var visible = false
        @Volatile var lastVisibleAt = 0L
        /** Set when a battery saver closed Always-On; cleared on the next unlock. */
        @Volatile var suppressed = false
    }

    private fun saverStop() { suppressed = true; finishQuietly() }

    private lateinit var aodView: AodView
    private var leaving = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> revealAndLeave()
                Intent.ACTION_SCREEN_OFF -> finishQuietly()
                Intent.ACTION_POWER_DISCONNECTED -> if (AodPrefs.chargingOnly(context)) revealAndLeave()
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN)
        setBrightness(0.03f)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        aodView = AodView(this) { revealAndLeave() }
        aodView.cfg = Store.loadConfig(this)
        aodView.style = AodPrefs.style(this)
        setContentView(aodView)
        hideSystemBars()

        Thread {
            val (b, f) = Store.loadImages(this)
            val o = try { OutlineMaker.make(b, f) } catch (e: Throwable) { null }
            runOnUiThread { aodView.setImages(b, f, o); aodView.fadeIn() }
        }.start()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else registerReceiver(receiver, filter)
    }

    // ---------------- battery savers ----------------
    private val saverHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var sensors: android.hardware.SensorManager? = null
    private var near = false
    private var faceDown = false
    private var coveredSince = 0L

    private val minuteCheck = object : Runnable {
        override fun run() {
            if (AodPrefs.batteryTooLow(this@AodActivity)) { saverStop(); return }
            saverHandler.postDelayed(this, 60_000)
        }
    }

    private val sensorListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            when (e.sensor.type) {
                android.hardware.Sensor.TYPE_PROXIMITY -> near = e.values[0] < minOf(e.sensor.maximumRange, 3f)
                android.hardware.Sensor.TYPE_ACCELEROMETER -> faceDown = e.values[2] < -8f
            }
            val covered = near || faceDown
            if (covered && coveredSince == 0L) coveredSince = SystemClock.elapsedRealtime()
            if (!covered) coveredSince = 0L
            // In a pocket or face-down for 2 s: stop, so the screen can really turn off.
            if (covered && SystemClock.elapsedRealtime() - coveredSince > 2000) saverStop()
        }
        override fun onAccuracyChanged(s: android.hardware.Sensor, a: Int) {}
    }

    /** Ask the screen for its slowest refresh rate (e.g. 60 Hz instead of 120/144 Hz). */
    @Suppress("DEPRECATION")
    private fun lowestRefreshRate() {
        if (Build.VERSION.SDK_INT < 23) return
        try {
            val d = windowManager.defaultDisplay
            val cur = d.mode
            val slow = d.supportedModes
                .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                .minByOrNull { it.refreshRate } ?: return
            window.attributes = window.attributes.apply { preferredDisplayModeId = slow.modeId }
        } catch (e: Exception) {}
    }

    private fun startSavers() {
        lowestRefreshRate()
        val timeout = AodPrefs.timeoutMs(this)
        if (timeout > 0 && !AodPrefs.isCharging(this)) saverHandler.postDelayed({ saverStop() }, timeout)
        saverHandler.postDelayed(minuteCheck, 60_000)
        sensors = getSystemService(android.hardware.SensorManager::class.java)
        sensors?.let { sm ->
            sm.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY)?.let { sm.registerListener(sensorListener, it, android.hardware.SensorManager.SENSOR_DELAY_NORMAL) }
            sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(sensorListener, it, 1_000_000) }
        }
    }

    private fun stopSavers() {
        saverHandler.removeCallbacksAndMessages(null)
        try { sensors?.unregisterListener(sensorListener) } catch (e: Exception) {}
        sensors = null
    }

    private fun setBrightness(v: Float) {
        window.attributes = window.attributes.apply { screenBrightness = v }
    }

    private fun revealAndLeave() {
        if (leaving) return
        leaving = true
        setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        aodView.reveal { finishQuietly() }
    }

    @Suppress("DEPRECATION")
    private fun finishQuietly() {
        if (isFinishing) return
        finish()
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }

    override fun onResume() {
        super.onResume(); visible = true; lastVisibleAt = SystemClock.elapsedRealtime()
        startSavers()
    }

    override fun onPause() {
        stopSavers()
        visible = false
        lastVisibleAt = SystemClock.elapsedRealtime()
        super.onPause()
    }

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (e: Exception) {}
        super.onDestroy()
    }
}

class AodView(ctx: Context, private val onExit: () -> Unit) : View(ctx) {
    var cfg = ClockConfig()
    var style = 0
    private var bg: Bitmap? = null
    private var fg: Bitmap? = null
    private var outline: OutlineSet? = null
    private val renderer = DepthRenderer()

    private var enter = 0f      // 0 -> 1 fade in from black
    private var revealT = 0f    // 0 = Always-On look, 1 = full wallpaper
    private var revealing = false

    private val ticker = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 60_000 - (System.currentTimeMillis() % 60_000) + 50)
        }
    }

    private val detector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onDoubleTap(e: MotionEvent): Boolean { onExit(); return true }
    })

    fun setImages(b: Bitmap?, f: Bitmap?, o: OutlineSet?) { bg = b; fg = f; outline = o; invalidate() }

    fun fadeIn() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 600
            interpolator = DecelerateInterpolator()
            addUpdateListener { enter = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun reveal(done: () -> Unit) {
        if (revealing) return
        revealing = true
        enter = 1f
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 750
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { revealT = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { postDelayed({ done() }, 120) }
            })
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = detector.onTouchEvent(event)

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        // Burn-in protection: small shift each minute; shift and zoom go away as the photo is revealed.
        val minute = Calendar.getInstance().get(Calendar.MINUTE)
        val step = width * 0.012f
        val k = 1f - revealT
        val dx = ((minute % 5) - 2) * step / 2f * k
        val dy = (((minute / 5) % 5) - 2) * step / 2f * k
        val zoom = 1f + 0.05f * k
        renderer.drawTransition(
            canvas, width, height, bg, fg, outline, cfg,
            Calendar.getInstance(), DateFormat.is24HourFormat(context),
            style, enter * (1f - revealT), revealT, zoom, dx, dy
        )
    }
}
