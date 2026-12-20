package com.example.animalobserving

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.graphics.PixelFormat
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.sqrt

private const val PREFS = "glitch_prefs"
private const val KEY_SENS = "sens"
private const val KEY_MODE = "mode"

class MainActivity : Activity() {

    private lateinit var btnToggle: Button
    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val d = resources.displayMetrics.density
        val pad = (20 * d).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }

        root.addView(TextView(this).apply {
            text = "Giả lập chảy mực / sọc xanh AMOLED"
            textSize = 20f
        })

        tvStatus = TextView(this).apply { setPadding(0, pad / 2, 0, pad / 2) }
        root.addView(tvStatus)

        root.addView(Button(this).apply {
            text = "Cấp quyền hiển thị trên ứng dụng khác"
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        })

        val tvSens = TextView(this).apply { setPadding(0, pad, 0, 0) }
        val sens = prefs.getInt(KEY_SENS, 5)
        tvSens.text = "Độ nhạy cú rơi: $sens/10"
        root.addView(tvSens)
        root.addView(SeekBar(this).apply {
            max = 9
            progress = sens - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    prefs.edit().putInt(KEY_SENS, p + 1).apply()
                    tvSens.text = "Độ nhạy cú rơi: ${p + 1}/10"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })

        root.addView(Switch(this).apply {
            setPadding(0, pad, 0, pad)
            isChecked = prefs.getInt(KEY_MODE, GlitchOverlayView.MODE_INK) == GlitchOverlayView.MODE_STRIPES
            text = if (isChecked) "Chế độ: Sọc xanh OLED" else "Chế độ: Chảy mực AMOLED"
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putInt(
                    KEY_MODE,
                    if (on) GlitchOverlayView.MODE_STRIPES else GlitchOverlayView.MODE_INK
                ).apply()
                text = if (on) "Chế độ: Sọc xanh OLED" else "Chế độ: Chảy mực AMOLED"
            }
        })

        btnToggle = Button(this).apply {
            setOnClickListener {
                if (DropService.running) {
                    stopService(Intent(this@MainActivity, DropService::class.java))
                    DropService.running = false
                } else {
                    if (!Settings.canDrawOverlays(this@MainActivity)) {
                        Toast.makeText(this@MainActivity, "Hãy cấp quyền hiển thị trước", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    if (Build.VERSION.SDK_INT >= 33) {
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                    }
                    startForegroundService(Intent(this@MainActivity, DropService::class.java))
                    DropService.running = true
                }
                refresh()
            }
        }
        root.addView(btnToggle)

        root.addView(Button(this).apply {
            text = "Thử hiệu ứng ngay"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Hãy cấp quyền hiển thị trước", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                startForegroundService(
                    Intent(this@MainActivity, DropService::class.java).setAction(DropService.ACTION_TEST)
                )
                DropService.running = true
                refresh()
            }
        })

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val perm = if (Settings.canDrawOverlays(this)) "đã cấp" else "CHƯA cấp"
        tvStatus.text = "Quyền hiển thị: $perm\nDịch vụ: ${if (DropService.running) "đang chạy" else "đang tắt"}"
        btnToggle.text = if (DropService.running) "TẮT" else "BẬT"
    }
}

class DropService : Service(), SensorEventListener {

    companion object {
        const val ACTION_TEST = "com.example.glitch.TEST"
        @Volatile var running = false
        private const val CHANNEL = "glitch"
        private const val AUTO_DISMISS_MS = 20_000L
    }

    private lateinit var sm: SensorManager
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: GlitchOverlayView? = null
    private var freeFallStart = 0L
    private var lastTrigger = 0L
    private val removeRunnable = Runnable { removeOverlay() }

    override fun onCreate() {
        super.onCreate()
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Glitch", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle("Đang theo dõi cú rơi")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }

        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TEST) showOverlay()
        return START_STICKY
    }

    override fun onSensorChanged(e: SensorEvent) {
        val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
        val s = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_SENS, 5)
        val freeFallLimit = 1.0f + s * 0.5f      // m/s², càng nhạy càng dễ coi là rơi
        val impactLimit = 40f - s * 2.5f          // m/s², càng nhạy ngưỡng va chạm càng thấp
        val now = SystemClock.elapsedRealtime()

        var hit = false
        if (g < freeFallLimit) {
            if (freeFallStart == 0L) freeFallStart = now
        } else {
            if (freeFallStart != 0L && now - freeFallStart >= 100) hit = true
            freeFallStart = 0L
        }
        if (g > impactLimit) hit = true

        if (hit && now - lastTrigger > 3000) {
            lastTrigger = now
            vibrate()
            showOverlay()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        v.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun showOverlay() {
        handler.post {
            if (!Settings.canDrawOverlays(this)) return@post
            removeOverlay()
            val mode = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getInt(KEY_MODE, GlitchOverlayView.MODE_INK)
            val view = GlitchOverlayView(this, mode)
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            lp.gravity = Gravity.TOP or Gravity.START
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            try {
                wm.addView(view, lp)
                overlay = view
                handler.postDelayed(removeRunnable, AUTO_DISMISS_MS)
            } catch (_: Exception) {
            }
        }
    }

    private fun removeOverlay() {
        handler.removeCallbacks(removeRunnable)
        overlay?.let {
            try { wm.removeView(it) } catch (_: Exception) {}
        }
        overlay = null
    }

    override fun onDestroy() {
        sm.unregisterListener(this)
        removeOverlay()
        running = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
