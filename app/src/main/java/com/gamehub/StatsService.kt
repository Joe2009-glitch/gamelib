package com.gamehub

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.*
import android.view.*
import android.widget.TextView

class StatsService : Service() {
    private lateinit var wm: WindowManager
    private var tv: TextView? = null
    private val h = Handler(Looper.getMainLooper())
    private var frames = 0
    private var hz = 0
    private val choreo by lazy { Choreographer.getInstance() }
    private val frameCb = object : Choreographer.FrameCallback {
        override fun doFrame(t: Long) { frames++; choreo.postFrameCallback(this) }
    }
    private val tick = object : Runnable {
        override fun run() {
            hz = frames; frames = 0
            val am = getSystemService(ActivityManager::class.java)
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val usedMb = (mi.totalMem - mi.availMem) / 1048576
            val totMb = mi.totalMem / 1048576
            val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val temp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            val lvl = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
            val thermal = if (Build.VERSION.SDK_INT >= 29)
                getSystemService(PowerManager::class.java).currentThermalStatus else 0
            val sp = getSharedPreferences("hub", 0)
            val lines = ArrayList<String>()
            if (sp.getBoolean("flag_ov_hz", true)) lines.add("ECRAN $hz Hz")
            if (sp.getBoolean("flag_ov_ram", true)) lines.add("RAM $usedMb/$totMb Mo")
            if (sp.getBoolean("flag_ov_temp", true)) lines.add("TEMP ${"%.1f".format(temp)}°C (th.$thermal)")
            if (sp.getBoolean("flag_ov_bat", true)) lines.add("BAT $lvl%")
            tv?.text = lines.joinToString(if (sp.getBoolean("flag_ov_compact", false)) "  |  " else "\n")
            tv?.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
            h.postDelayed(this, 1000)
        }
    }
    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("stats", "Stats", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "stats").setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("GameHub : stats en direct").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        wm = getSystemService(WindowManager::class.java)
        tv = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = getSharedPreferences("hub", 0).getString("s_ovsize", "12")?.toFloatOrNull() ?: 12f; typeface = Typeface.MONOSPACE
            setBackgroundColor(0x99000000.toInt()); setPadding(16, 8, 16, 8)
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = when (getSharedPreferences("hub", 0).getString("s_ovpos", "tl")) {
                "tr" -> Gravity.TOP or Gravity.END
                "bl" -> Gravity.BOTTOM or Gravity.START
                "br" -> Gravity.BOTTOM or Gravity.END
                else -> Gravity.TOP or Gravity.START
            }
            x = 16; y = 48
        }
        wm.addView(tv, lp)
        choreo.postFrameCallback(frameCb)
        h.post(tick)
    }
    override fun onDestroy() {
        h.removeCallbacks(tick); choreo.removeFrameCallback(frameCb)
        tv?.let { wm.removeView(it) }
        super.onDestroy()
    }
}
