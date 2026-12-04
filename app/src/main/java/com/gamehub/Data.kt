package com.gamehub

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.BatteryManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import java.util.Calendar
import kotlin.math.max

data class Game(val pkg: String, val name: String, val icon: ImageBitmap, val color: Color, val cover: ImageBitmap?)

class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("hub", 0)
    var games: List<String>
        get() = p.getString("games", "")!!.split(",").filter { it.isNotBlank() }
        set(v) { p.edit().putString("games", v.joinToString(",")).apply() }
    var layout: String
        get() { val v = p.getString("layout", "bigpicture")!!; return if (v in setOf("bigpicture", "wheel", "wiicar", "wiigrid")) v else "bigpicture" }
        set(v) { p.edit().putString("layout", v).apply() }
    var overlay: Boolean get() = p.getBoolean("overlay", false); set(v) { p.edit().putBoolean("overlay", v).apply() }
    var adaptive: Boolean get() = p.getBoolean("adaptive", true); set(v) { p.edit().putBoolean("adaptive", v).apply() }
    var wiiDark: Boolean get() = p.getBoolean("wiidark", false); set(v) { p.edit().putBoolean("wiidark", v).apply() }
    var strength: Float get() = p.getFloat("strength", 0.3f); set(v) { p.edit().putFloat("strength", v).apply() }
    var wheelCount: Int get() = p.getInt("wheelCount", 7); set(v) { p.edit().putInt("wheelCount", v).apply() }
    var wall: String? get() = p.getString("wall", null); set(v) { p.edit().putString("wall", v).apply() }
    var favs: Set<String>
        get() = p.getString("favs", "")!!.split(",").filter { it.isNotBlank() }.toSet()
        set(v) { p.edit().putString("favs", v.joinToString(",")).apply() }
    var orient: String get() = p.getString("orient", "landscape")!!; set(v) { p.edit().putString("orient", v).apply() }
    var sort: String get() = p.getString("sort", "az")!!; set(v) { p.edit().putString("sort", v).apply() }
    var shortcutLabel: String get() = p.getString("sclabel", "GameHub")!!; set(v) { p.edit().putString("sclabel", v).apply() }
    var seen: Set<String>
        get() = p.getString("seen", "")!!.split(",").filter { it.isNotBlank() }.toSet()
        set(v) { p.edit().putString("seen", v.joinToString(",")).apply() }
    fun flag(k: String, d: Boolean): Boolean = p.getBoolean("flag_$k", d)
    fun putFlag(k: String, v: Boolean) { p.edit().putBoolean("flag_$k", v).apply() }
    fun played(pkg: String): Long = p.getLong("played_$pkg", 0L)
    fun putPlayed(pkg: String, v: Long) { p.edit().putLong("played_$pkg", v).apply() }
    fun pending(): Pair<String?, Long> = Pair(p.getString("pend_pkg", null), p.getLong("pend_t", 0L))
    fun setPending(pkg: String?, t: Long) { p.edit().putString("pend_pkg", pkg).putLong("pend_t", t).apply() }
    fun dndPrev(): Int = p.getInt("dnd_prev", -1)
    fun putDndPrev(v: Int) { p.edit().putInt("dnd_prev", v).apply() }
    var syncTs: Long get() = p.getLong("syncts", 0L); set(v) { p.edit().putLong("syncts", v).apply() }
    var accent: Int get() = p.getInt("accent", 0); set(v) { p.edit().putInt("accent", v).apply() }
    var uiScale: Float get() = p.getFloat("uiscale", 1f); set(v) { p.edit().putFloat("uiscale", v).apply() }
    var bright: Float get() = p.getFloat("bright", 0.6f); set(v) { p.edit().putFloat("bright", v).apply() }
    fun str(k: String, d: String): String = p.getString("s_$k", d) ?: d
    fun putStr(k: String, v: String) { p.edit().putString("s_$k", v).apply() }
    fun last(pkg: String): Long = p.getLong("last_$pkg", 0L)
    fun setLast(pkg: String, t: Long) { p.edit().putLong("last_$pkg", t).apply() }
    fun cover(pkg: String): String? = p.getString("cover_$pkg", null)
    fun setCover(pkg: String, v: String?) { p.edit().putString("cover_$pkg", v).apply() }
}

fun decodeUri(ctx: Context, uri: String, maxDim: Int): Bitmap? = runCatching {
    val u = Uri.parse(uri)
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, o) }
    var s = 1
    while (max(o.outWidth, o.outHeight) / s > maxDim) s *= 2
    ctx.contentResolver.openInputStream(u)!!.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s })
    }
}.getOrNull()

fun launchPkg(ctx: Context, pkg: String): Boolean {
    val pm = ctx.packageManager
    var i: Intent? = pm.getLaunchIntentForPackage(pkg) ?: pm.getLeanbackLaunchIntentForPackage(pkg)
    if (i == null) {
        val r = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).setPackage(pkg), 0).firstOrNull()
        if (r != null) i = Intent(Intent.ACTION_MAIN).setClassName(pkg, r.activityInfo.name)
    }
    val intent = i ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { ctx.startActivity(intent); true }.getOrDefault(false)
}

fun clock(h12: Boolean = false): String = Calendar.getInstance().let {
    val h = it.get(Calendar.HOUR_OF_DAY)
    val m = it.get(Calendar.MINUTE)
    if (h12) "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM") else "%02d:%02d".format(h, m)
}

fun battery(ctx: Context): Int {
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val l = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val s = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    return if (l < 0 || s <= 0) -1 else l * 100 / s
}

val FLAG_DEFAULTS = mapOf(
    "playtime" to true, "haptic" to true, "sounds" to false, "dnd" to false, "autoadd" to false,
    "immersive" to true, "keepon" to false, "ov_ram" to true, "ov_temp" to true, "ov_bat" to true, "ov_hz" to true,
    "names" to true, "round" to true, "clock12" to false, "hud_status" to true, "hintbar" to true,
    "confirm" to false, "custombright" to false, "ov_compact" to false
)

fun orientationConst(v: String): Int = when (v) {
    "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    "auto" -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
    else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}
