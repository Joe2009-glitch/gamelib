package com.gamehub

import android.app.Activity
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.*
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.palette.graphics.Palette
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Stable
class Hub(val ctx: Context) {
    val store = Store(ctx)
    init {
        WII_BLUE = ACCENTS.getOrElse(store.accent) { ACCENTS[0] }
        // Ancienne méthode (estimation) abandonnée : on repart de zéro avec les stats d'utilisation Android.
        if (store.str("ptver", "") != "2") {
            store.games.forEach { store.putPlayed(it, 0L) }
            store.syncTs = 0L
            store.putStr("ptver", "2")
        }
    }
    var games by mutableStateOf(store.games)
    var layout by mutableStateOf(store.layout)
    var overlay by mutableStateOf(store.overlay)
    var adaptive by mutableStateOf(store.adaptive)
    var wiiDark by mutableStateOf(store.wiiDark)
    var strength by mutableFloatStateOf(store.strength)
    var wheelCount by mutableIntStateOf(store.wheelCount)
    var wall by mutableStateOf(store.wall)
    var orient by mutableStateOf(store.orient)
    var sort by mutableStateOf(store.sort)
    var shortcutLabel by mutableStateOf(store.shortcutLabel)
    var uiScale by mutableFloatStateOf(store.uiScale)
    var bright by mutableFloatStateOf(store.bright)
    var accentIdx by mutableIntStateOf(store.accent)
    var ovPos by mutableStateOf(store.str("ovpos", "tl"))
    var ovSize by mutableIntStateOf(store.str("ovsize", "12").toIntOrNull() ?: 12)
    var confirmFor by mutableStateOf<Game?>(null)
    var usageOk by mutableStateOf(false)
    var favs by mutableStateOf(store.favs)
    var lastMap by mutableStateOf(store.games.associateWith { store.last(it) }.filterValues { it > 0L })
    var playMap by mutableStateOf(store.games.associateWith { store.played(it) }.filterValues { it > 0L })
    val flags = mutableStateMapOf<String, Boolean>().apply { FLAG_DEFAULTS.forEach { (k, d) -> put(k, store.flag(k, d)) } }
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
            else -> if (sort == "played") all.sortedByDescending { playMap[it.pkg] ?: 0L } else all
        }
    }
    val cur: Int get() = visible.size.let { if (it == 0) 0 else sel.coerceIn(0, it - 1) }
    val light: Boolean get() = (layout == "wiicar" || layout == "wiigrid") && !wiiDark
    val fg: Color get() = if (light) WII_TEXT else Color.White

    fun flag(k: String): Boolean = flags[k] ?: false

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

    private fun feedback() {
        if (flag("haptic")) runCatching { (ctx as? Activity)?.window?.decorView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        if (flag("sounds")) runCatching { (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).playSoundEffect(AudioManager.FX_KEY_CLICK) }
    }

    fun select(i: Int) { if (sel != i) { feedback(); sel = i } }
    fun applyTab(t: Int) { tab = t; sel = 0 }
    fun isFav(pkg: String) = pkg in favs
    fun toggleFav(g: Game) { favs = if (g.pkg in favs) favs - g.pkg else favs + g.pkg; store.favs = favs }

    fun tabTitle(): String = when (tab) {
        1 -> "Jeux récents"
        2 -> "Favoris · ${visible.size}"
        else -> "Tous les jeux · ${visible.size}"
    }

    private fun fmtDuration(ms: Long): String {
        val m = ms / 60000
        return if (m < 60) "$m min" else "${m / 60} h ${"%02d".format(m % 60)}"
    }

    fun lastText(g: Game): String {
        val t = lastMap[g.pkg]
        val base = if (t == null) "Jamais lancé" else {
            val m = (System.currentTimeMillis() - t) / 60000
            when {
                m < 1 -> "Lancé à l'instant"
                m < 60 -> "Lancé il y a $m min"
                m < 1440 -> "Lancé il y a ${m / 60} h"
                else -> "Lancé il y a ${m / 1440} j"
            }
        }
        val pt = playMap[g.pkg] ?: 0L
        return if (flag("playtime") && pt >= 60000L) "$base  •  Temps de jeu : ${fmtDuration(pt)}" else base
    }

    private fun dndOn(): Boolean = runCatching {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) return@runCatching false
        if (store.dndPrev() <= 0) store.putDndPrev(nm.currentInterruptionFilter)
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        true
    }.getOrDefault(false)

    private fun dndOff() {
        runCatching {
            val prev = store.dndPrev()
            if (prev > 0) {
                ctx.getSystemService(NotificationManager::class.java).setInterruptionFilter(prev)
                store.putDndPrev(-1)
            }
        }
    }

    fun launch(g: Game) { if (flag("confirm")) confirmFor = g else doLaunch(g) }

    fun doLaunch(g: Game) {
        val started = overlay && Settings.canDrawOverlays(ctx)
        if (started) runCatching { ctx.startForegroundService(Intent(ctx, StatsService::class.java)) }
        val dnd = flag("dnd") && dndOn()
        if (launchPkg(ctx, g.pkg)) {
            val t = System.currentTimeMillis()
            store.setLast(g.pkg, t); lastMap = lastMap + (g.pkg to t)
        } else {
            if (started) ctx.stopService(Intent(ctx, StatsService::class.java))
            if (dnd) dndOff()
            Toast.makeText(ctx, "Impossible de lancer ${g.name}", Toast.LENGTH_LONG).show()
        }
    }
    fun launchIndex(i: Int) { visible.getOrNull(i)?.let { sel = i; launch(it) } }
    fun launchCur() = launchIndex(cur)
    fun optionsCur() { menuFor = visible.getOrNull(cur) }

    /** Appelé quand on revient dans la bibliothèque (onResume). */
    fun onReturn() {
        ctx.stopService(Intent(ctx, StatsService::class.java))
        dndOff()
        usageOk = hasUsageAccess()
        if (flag("playtime") && usageOk) syncPlaytime()
        applyWindow()
    }

    /* ---------- Temps de jeu précis (statistiques d'utilisation d'Android) ---------- */
    fun hasUsageAccess(): Boolean = runCatching {
        val ao = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        ao.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun openUsageSettings() {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun syncPlaytime() {
        runCatching {
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val set = games.toSet()
            val from = store.syncTs
            val updated = playMap.toMutableMap()
            if (from == 0L) {
                // Premier calcul : on reprend ce que le système a gardé (quelques mois).
                val st = usm.queryAndAggregateUsageStats(now - 180L * 86400000L, now)
                for (pkg in set) {
                    val t = st[pkg]?.totalTimeInForeground ?: 0L
                    if (t > 0L) { store.putPlayed(pkg, t); updated[pkg] = t }
                }
            } else {
                // Ensuite : durée réelle au premier plan, jeu par jeu, depuis la dernière synchro.
                val ev = usm.queryEvents(from, now)
                val e = UsageEvents.Event()
                val start = HashMap<String, Long>()
                val add = HashMap<String, Long>()
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    val pkg = e.packageName
                    if (pkg !in set) continue
                    when (e.eventType) {
                        1 -> if (start[pkg] == null) start[pkg] = e.timeStamp
                        2 -> {
                            val s = start.remove(pkg)
                            if (s != null) add[pkg] = (add[pkg] ?: 0L) + (e.timeStamp - s)
                        }
                    }
                }
                for ((pkg, d) in add) {
                    if (d > 0L) { val total = store.played(pkg) + d; store.putPlayed(pkg, total); updated[pkg] = total }
                }
            }
            store.syncTs = now
            playMap = updated.filterValues { it > 0L }
        }
    }

    fun applyWindow() {
        val a = ctx as? Activity ?: return
        val c = WindowInsetsControllerCompat(a.window, a.window.decorView)
        if (flag("immersive")) {
            c.hide(WindowInsetsCompat.Type.systemBars())
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else c.show(WindowInsetsCompat.Type.systemBars())
        if (flag("keepon")) a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val lp = a.window.attributes
        lp.screenBrightness = if (flag("custombright")) bright.coerceIn(0.05f, 1f) else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        a.window.attributes = lp
    }

    fun applyOrient(v: String) {
        orient = v; store.orient = v
        (ctx as? Activity)?.requestedOrientation = orientationConst(v)
    }

    fun applyFlag(k: String, v: Boolean) {
        flags[k] = v; store.putFlag(k, v)
        when (k) {
            "immersive", "keepon", "custombright" -> applyWindow()
            "dnd" -> if (v && !ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted)
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "autoadd" -> if (v) autoAddNow()
            "playtime" -> if (v) { usageOk = hasUsageAccess(); if (usageOk) syncPlaytime() else openUsageSettings() }
        }
    }

    /* ---------- Détection des jeux ---------- */
    fun detectedGames(): List<String> = runCatching {
        ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .mapNotNull { ri ->
                val ai = ri.activityInfo.applicationInfo
                @Suppress("DEPRECATION")
                val isGame = ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                if (isGame && ai.packageName != ctx.packageName) ai.packageName else null
            }.distinct()
    }.getOrDefault(emptyList())

    fun addDetected(): Int {
        val det = detectedGames()
        val new = det.filter { it !in games }
        if (new.isNotEmpty()) { games = games + new; store.games = games }
        store.seen = store.seen + det
        return new.size
    }

    fun autoAddNow() {
        if (!flag("autoadd")) return
        val seen = store.seen
        val det = detectedGames()
        val new = det.filter { it !in seen && it !in games }
        if (new.isNotEmpty()) { games = games + new; store.games = games }
        store.seen = seen + det
    }

    /* ---------- Icône personnalisée (raccourci épinglé) ---------- */
    fun createShortcut(uri: String) {
        val bmp = decodeUri(ctx, uri, 512)
        if (bmp == null) { Toast.makeText(ctx, "Image illisible", Toast.LENGTH_LONG).show(); return }
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)) {
            Toast.makeText(ctx, "Ton lanceur ne permet pas d'épingler un raccourci", Toast.LENGTH_LONG).show(); return
        }
        val s = minOf(bmp.width, bmp.height)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - s) / 2, (bmp.height - s) / 2, s, s)
        val icon = Bitmap.createScaledBitmap(sq, 256, 256, true)
        val info = ShortcutInfoCompat.Builder(ctx, "gamehub_custom")
            .setShortLabel(shortcutLabel.ifBlank { "GameHub" })
            .setIcon(IconCompat.createWithBitmap(icon))
            .setIntent(Intent(Intent.ACTION_MAIN).setClass(ctx, MainActivity::class.java))
            .build()
        ShortcutManagerCompat.requestPinShortcut(ctx, info, null)
    }

    fun random() {
        val n = visible.size
        if (n > 1) { var r = Random.nextInt(n - 1); if (r >= cur) r++; select(r) }
    }

    fun back() {
        if (screen != "home") screen = "home" else if (tab != 0) applyTab(0)
    }

    fun goTo(g: Game) { tab = 0; sel = visible.indexOf(g).coerceAtLeast(0); screen = "home" }

    fun togglePkg(pkg: String) { games = if (pkg in games) games - pkg else games + pkg; store.games = games }
    fun removeGame(g: Game) {
        games = games - g.pkg; store.games = games
        favs = favs - g.pkg; store.favs = favs
    }
    fun setCover(pkg: String, uri: String?) { store.setCover(pkg, uri); coverVer++ }

    fun applyUiScale(v: Float) { uiScale = v; store.uiScale = v }
    fun applyBright(v: Float) { bright = v; store.bright = v; if (flag("custombright")) applyWindow() }
    fun applyAccent(i: Int) { accentIdx = i; store.accent = i; WII_BLUE = ACCENTS[i] }
    fun applyOvPos(v: String) { ovPos = v; store.putStr("ovpos", v) }
    fun applyOvSize(v: Int) { ovSize = v; store.putStr("ovsize", v.toString()) }

    fun resetStats() {
        games.forEach { store.putPlayed(it, 0L); store.setLast(it, 0L) }
        store.syncTs = System.currentTimeMillis()
        playMap = emptyMap(); lastMap = emptyMap()
        Toast.makeText(ctx, "Temps de jeu et historique effacés", Toast.LENGTH_SHORT).show()
    }

    fun exportConfig() {
        val t = "GAMEHUB1\ngames=${games.joinToString(",")}\nfavs=${favs.joinToString(",")}\nlayout=$layout\nsort=$sort\n"
        runCatching { ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("gamehub", t)) }
        Toast.makeText(ctx, "Configuration copiée dans le presse-papiers", Toast.LENGTH_LONG).show()
    }

    fun importConfig() {
        val t = runCatching {
            val cm = ctx.getSystemService(ClipboardManager::class.java)
            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
        }.getOrNull()
        if (t == null || !t.startsWith("GAMEHUB1")) {
            Toast.makeText(ctx, "Aucune configuration valide dans le presse-papiers", Toast.LENGTH_LONG).show(); return
        }
        val m = t.lines().drop(1).mapNotNull { l -> val i = l.indexOf('='); if (i > 0) l.substring(0, i) to l.substring(i + 1) else null }.toMap()
        m["games"]?.let { g -> games = g.split(",").filter { it.isNotBlank() }; store.games = games }
        m["favs"]?.let { f -> favs = f.split(",").filter { it.isNotBlank() }.toSet(); store.favs = favs }
        m["layout"]?.let { if (it in setOf("bigpicture", "wheel", "wiicar", "wiigrid")) applyLayout(it) }
        m["sort"]?.let { if (it == "az" || it == "played") applySort(it) }
        Toast.makeText(ctx, "Configuration importée", Toast.LENGTH_SHORT).show()
    }

    fun applyLayout(v: String) { layout = v; store.layout = v }
    fun applyAdaptive(v: Boolean) { adaptive = v; store.adaptive = v }
    fun applyWiiDark(v: Boolean) { wiiDark = v; store.wiiDark = v }
    fun applyStrength(v: Float) { strength = v; store.strength = v }
    fun applyWheelCount(v: Int) { wheelCount = v; store.wheelCount = v }
    fun applyWall(v: String?) { wall = v; store.wall = v }
    fun applySort(v: String) { sort = v; store.sort = v }
    fun applyLabel(v: String) { shortcutLabel = v; store.shortcutLabel = v }
    fun applyOverlay(v: Boolean) {
        overlay = v; store.overlay = v
        if (v && !Settings.canDrawOverlays(ctx))
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun onKey(e: KeyEvent): Boolean {
        if (screen != "home" || menuFor != null || mainMenu || e.type != KeyEventType.KeyDown) return false
        val n = visible.size
        return when (e.key) {
            Key.DirectionRight, Key.DirectionDown -> { if (n > 0) select(if (layout == "wheel") (cur + 1) % n else minOf(cur + 1, n - 1)); true }
            Key.DirectionLeft, Key.DirectionUp -> { if (n > 0) select(if (layout == "wheel") (cur - 1 + n) % n else maxOf(cur - 1, 0)); true }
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
