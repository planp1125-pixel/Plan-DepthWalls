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
import java.util.Calendar

object AodPrefs {
    fun enabled(c: Context) = Store.prefs(c).getBoolean("aod_on", false)
    fun chargingOnly(c: Context) = Store.prefs(c).getBoolean("aod_charging", true)
    fun setEnabled(c: Context, v: Boolean) = Store.prefs(c).edit().putBoolean("aod_on", v).apply()
    fun setChargingOnly(c: Context, v: Boolean) = Store.prefs(c).edit().putBoolean("aod_charging", v).apply()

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
            if (intent.action == Intent.ACTION_SCREEN_OFF) maybeShowAod()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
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
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && AodPrefs.enabled(context)) {
            try { AodPrefs.startService(context) } catch (e: Exception) {}
        }
    }
}

/** The dimmed always-on screen. Double-tap or unlock to leave. Shifts slightly every minute to protect the screen. */
class AodActivity : Activity() {
    companion object {
        @Volatile var visible = false
        @Volatile var lastVisibleAt = 0L
    }

    private lateinit var aodView: AodView

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_OFF -> finish()
                Intent.ACTION_POWER_DISCONNECTED -> if (AodPrefs.chargingOnly(context)) finish()
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.attributes = window.attributes.apply { screenBrightness = 0.03f }
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        aodView = AodView(this) { finish() }
        aodView.cfg = Store.loadConfig(this)
        setContentView(aodView)
        hideSystemBars()

        Thread {
            val (b, f) = Store.loadImages(this)
            runOnUiThread { aodView.setImages(b, f) }
        }.start()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else registerReceiver(receiver, filter)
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

    override fun onResume() { super.onResume(); visible = true; lastVisibleAt = SystemClock.elapsedRealtime() }

    override fun onPause() {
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
    private var bg: Bitmap? = null
    private var fg: Bitmap? = null
    private val renderer = DepthRenderer()
    private val dim = android.graphics.Paint().apply { color = Color.argb(110, 0, 0, 0) }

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

    fun setImages(b: Bitmap?, f: Bitmap?) { bg = b; fg = f; invalidate() }

    override fun onTouchEvent(event: MotionEvent): Boolean = detector.onTouchEvent(event)

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        // Burn-in protection: small shift each minute, slightly zoomed so edges stay covered.
        val minute = Calendar.getInstance().get(Calendar.MINUTE)
        val step = width * 0.012f
        val dx = ((minute % 5) - 2) * step / 2f
        val dy = (((minute / 5) % 5) - 2) * step / 2f
        canvas.save()
        canvas.scale(1.04f, 1.04f, width / 2f, height / 2f)
        canvas.translate(dx, dy)
        renderer.draw(canvas, width, height, bg, fg, cfg, Calendar.getInstance(), DateFormat.is24HourFormat(context))
        canvas.restore()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim)
    }
}
