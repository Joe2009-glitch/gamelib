package com.gamehub

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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

fun clock(): String = Calendar.getInstance().let { "%02d:%02d".format(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }

fun battery(ctx: Context): Int {
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val l = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val s = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    return if (l < 0 || s <= 0) -1 else l * 100 / s
}
