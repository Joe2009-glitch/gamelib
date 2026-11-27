package com.gamehub

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.*
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Stable
class Hub(val ctx: Context) {
    val store = Store(ctx)
    var games by mutableStateOf(store.games)
    var layout by mutableStateOf(store.layout)
    var overlay by mutableStateOf(store.overlay)
    var adaptive by mutableStateOf(store.adaptive)
    var wiiDark by mutableStateOf(store.wiiDark)
    var strength by mutableFloatStateOf(store.strength)
    var wheelCount by mutableIntStateOf(store.wheelCount)
    var wall by mutableStateOf(store.wall)
    var favs by mutableStateOf(store.favs)
    var lastMap by mutableStateOf(store.games.associateWith { store.last(it) }.filterValues { it > 0L })
    var all by mutableStateOf(emptyList<Game>())
    var loaded by mutableStateOf(false)
    var tab by mutableIntStateOf(0)
    var sel by mutableIntStateOf(0)
    var screen by mutableStateOf("home")
    var menuFor by mutableStateOf<Game?>(null)
    var mainMenu by mutableStateOf(false)
    var coverVer by mutableIntStateOf(0)
    var coverFor: String? = null

    val visible: List<Game> by derivedStateOf {
        when (tab) {
            1 -> all.filter { (lastMap[it.pkg] ?: 0L) > 0L }.sortedByDescending { lastMap[it.pkg] ?: 0L }.take(15)
            2 -> all.filter { it.pkg in favs }
            else -> all
        }
    }
    val cur: Int get() = visible.size.let { if (it == 0) 0 else sel.coerceIn(0, it - 1) }
    val light: Boolean get() = (layout == "wiicar" || layout == "wiigrid") && !wiiDark
    val fg: Color get() = if (light) WII_TEXT else Color.White

    suspend fun reload() {
        val pm = ctx.packageManager
        val list = withContext(Dispatchers.Default) {
            games.mapNotNull { pkg ->
                runCatching {
                    val bmp = pm.getApplicationIcon(pkg).toBitmap(192, 192)
                    val p = Palette.from(bmp).generate()
                    val c = Color(p.getVibrantColor(p.getDominantColor(0xFF3A3F8F.toInt())))
                    Game(pkg, pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString(), bmp.asImageBitmap(), c,
                        store.cover(pkg)?.let { decodeUri(ctx, it, 720)?.asImageBitmap() })
                }.getOrNull()
            }.sortedBy { it.name.lowercase() }
        }
        all = list
        loaded = true
    }

    fun select(i: Int) { sel = i }
    fun applyTab(t: Int) { tab = t; sel = 0 }
    fun isFav(pkg: String) = pkg in favs
    fun toggleFav(g: Game) { favs = if (g.pkg in favs) favs - g.pkg else favs + g.pkg; store.favs = favs }

    fun tabTitle(): String = when (tab) {
        1 -> "Jeux récents"
        2 -> "Favoris · ${visible.size}"
        else -> "Tous les jeux · ${visible.size}"
    }

    fun lastText(g: Game): String {
        val t = lastMap[g.pkg] ?: return "Jamais lancé"
        val m = (System.currentTimeMillis() - t) / 60000
        return when {
            m < 1 -> "Lancé à l'instant"
            m < 60 -> "Lancé il y a $m min"
            m < 1440 -> "Lancé il y a ${m / 60} h"
            else -> "Lancé il y a ${m / 1440} j"
        }
    }

    fun launch(g: Game) {
        val started = overlay && Settings.canDrawOverlays(ctx)
        if (started) runCatching { ctx.startForegroundService(Intent(ctx, StatsService::class.java)) }
        if (launchPkg(ctx, g.pkg)) {
            val t = System.currentTimeMillis()
            store.setLast(g.pkg, t); lastMap = lastMap + (g.pkg to t)
        } else {
            if (started) ctx.stopService(Intent(ctx, StatsService::class.java))
            Toast.makeText(ctx, "Impossible de lancer ${g.name}", Toast.LENGTH_LONG).show()
        }
    }
    fun launchIndex(i: Int) { visible.getOrNull(i)?.let { sel = i; launch(it) } }
    fun launchCur() = launchIndex(cur)
    fun optionsCur() { menuFor = visible.getOrNull(cur) }

    fun random() {
        val n = visible.size
        if (n > 1) { var r = Random.nextInt(n - 1); if (r >= cur) r++; sel = r }
    }

    fun back() {
        if (screen != "home") screen = "home" else if (tab != 0) applyTab(0)
    }

    fun goTo(g: Game) { tab = 0; sel = all.indexOf(g).coerceAtLeast(0); screen = "home" }

    fun togglePkg(pkg: String) { games = if (pkg in games) games - pkg else games + pkg; store.games = games }
    fun removeGame(g: Game) {
        games = games - g.pkg; store.games = games
        favs = favs - g.pkg; store.favs = favs
    }
    fun setCover(pkg: String, uri: String?) { store.setCover(pkg, uri); coverVer++ }

    fun applyLayout(v: String) { layout = v; store.layout = v }
    fun applyAdaptive(v: Boolean) { adaptive = v; store.adaptive = v }
    fun applyWiiDark(v: Boolean) { wiiDark = v; store.wiiDark = v }
    fun applyStrength(v: Float) { strength = v; store.strength = v }
    fun applyWheelCount(v: Int) { wheelCount = v; store.wheelCount = v }
    fun applyWall(v: String?) { wall = v; store.wall = v }
    fun applyOverlay(v: Boolean) {
        overlay = v; store.overlay = v
        if (v && !Settings.canDrawOverlays(ctx))
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun onKey(e: KeyEvent): Boolean {
        if (screen != "home" || menuFor != null || mainMenu || e.type != KeyEventType.KeyDown) return false
        val n = visible.size
        return when (e.key) {
            Key.DirectionRight, Key.DirectionDown -> { if (n > 0) sel = minOf(cur + 1, n - 1); true }
            Key.DirectionLeft, Key.DirectionUp -> { if (n > 0) sel = maxOf(cur - 1, 0); true }
            Key.ButtonA, Key.Enter, Key.DirectionCenter -> { launchCur(); true }
            Key.ButtonB -> { back(); true }
            Key.ButtonX -> { random(); true }
            Key.ButtonY -> { optionsCur(); true }
            Key.ButtonL1 -> { applyTab((tab + 2) % 3); true }
            Key.ButtonR1 -> { applyTab((tab + 1) % 3); true }
            Key.ButtonStart -> { mainMenu = true; true }
            else -> false
        }
    }
}
