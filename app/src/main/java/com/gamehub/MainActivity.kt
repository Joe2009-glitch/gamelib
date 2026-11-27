@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.gamehub

import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.palette.graphics.Palette
import java.util.Calendar
import kotlin.math.*
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val PANEL = Color(0xFF14171F)
val WII_BLUE = Color(0xFF3B9AD9)
val WII_TEXT = Color(0xFF334155)

data class Game(val pkg: String, val name: String, val icon: Bitmap, val color: Color, val cover: Bitmap?)

class Act(
    val select: (Int) -> Unit, val launch: (Int) -> Unit, val menu: (Int) -> Unit,
    val add: () -> Unit, val settings: () -> Unit, val random: () -> Unit
)

class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("hub", 0)
    var games: List<String>
        get() = p.getString("games", "")!!.split(",").filter { it.isNotBlank() }
        set(v) { p.edit().putString("games", v.joinToString(",")).apply() }
    var layout: String
        get() { val v = p.getString("layout", "bigpicture")!!; return if (v in setOf("bigpicture", "wiicar", "wiigrid")) v else "bigpicture" }
        set(v) { p.edit().putString("layout", v).apply() }
    var overlay: Boolean get() = p.getBoolean("overlay", false); set(v) { p.edit().putBoolean("overlay", v).apply() }
    var adaptive: Boolean get() = p.getBoolean("adaptive", true); set(v) { p.edit().putBoolean("adaptive", v).apply() }
    var wiiDark: Boolean get() = p.getBoolean("wiidark", false); set(v) { p.edit().putBoolean("wiidark", v).apply() }
    var wall: String? get() = p.getString("wall", null); set(v) { p.edit().putString("wall", v).apply() }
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

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { App() } }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
    override fun onResume() { super.onResume(); stopService(Intent(this, StatsService::class.java)) }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var games by remember { mutableStateOf(store.games) }
    var layout by remember { mutableStateOf(store.layout) }
    var overlay by remember { mutableStateOf(store.overlay) }
    var adaptive by remember { mutableStateOf(store.adaptive) }
    var wiiDark by remember { mutableStateOf(store.wiiDark) }
    var wall by remember { mutableStateOf(store.wall) }
    var sel by remember { mutableIntStateOf(0) }
    var screen by remember { mutableStateOf("home") }
    var menuFor by remember { mutableStateOf<Game?>(null) }
    var coverFor by remember { mutableStateOf<String?>(null) }
    var coverVer by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(emptyList<Game>()) }
    val pm = ctx.packageManager

    LaunchedEffect(games, coverVer) {
        items = withContext(Dispatchers.Default) {
            games.mapNotNull { pkg ->
                runCatching {
                    val icon = pm.getApplicationIcon(pkg).toBitmap(192, 192)
                    val p = Palette.from(icon).generate()
                    val c = Color(p.getVibrantColor(p.getDominantColor(0xFF3A3F8F.toInt())))
                    Game(pkg, pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString(), icon, c,
                        store.cover(pkg)?.let { decodeUri(ctx, it, 720) })
                }.getOrNull()
            }.sortedBy { it.name.lowercase() }
        }
    }
    val n = items.size
    val cur = if (n == 0) 0 else sel.coerceIn(0, n - 1)
    val wallBmp = remember(wall) { wall?.let { decodeUri(ctx, it, 1600) } }
    val accentTarget = items.getOrNull(cur)?.color ?: Color(0xFF3A3F8F)
    val accent by animateColorAsState(accentTarget, label = "accent")

    fun doLaunch(g: Game) {
        val started = overlay && Settings.canDrawOverlays(ctx)
        if (started) runCatching { ctx.startForegroundService(Intent(ctx, StatsService::class.java)) }
        if (!launchPkg(ctx, g.pkg)) {
            if (started) ctx.stopService(Intent(ctx, StatsService::class.java))
            Toast.makeText(ctx, "Impossible de lancer ${g.name}", Toast.LENGTH_LONG).show()
        }
    }
    val act = Act(
        select = { sel = it }, launch = { sel = it; items.getOrNull(it)?.let(::doLaunch) },
        menu = { items.getOrNull(it)?.let { g -> menuFor = g } },
        add = { screen = "add" }, settings = { screen = "settings" },
        random = { if (n > 1) { var r = Random.nextInt(n - 1); if (r >= cur) r++; sel = r } })

    val wallPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            wall = uri.toString(); store.wall = wall
        }
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pkg = coverFor
        if (uri != null && pkg != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            store.setCover(pkg, uri.toString()); coverVer++
        }
    }
    BackHandler(screen != "home") { screen = "home" }
    val fr = remember { FocusRequester() }
    LaunchedEffect(screen) { if (screen == "home") runCatching { fr.requestFocus() } }

    val light = layout != "bigpicture" && !wiiDark
    Box(Modifier.fillMaxSize().background(if (light) Color(0xFFEFF3F6) else Color(0xFF101018))
        .focusRequester(fr).focusable()
        .onPreviewKeyEvent { e ->
            if (screen != "home" || n == 0 || e.type != KeyEventType.KeyDown) false
            else when (e.key) {
                Key.DirectionRight, Key.DirectionDown -> { sel = min(cur + 1, n - 1); true }
                Key.DirectionLeft, Key.DirectionUp -> { sel = max(cur - 1, 0); true }
                Key.ButtonA, Key.Enter, Key.DirectionCenter -> { act.launch(cur); true }
                Key.ButtonY -> { act.menu(cur); true }
                Key.ButtonX -> { act.random(); true }
                Key.ButtonStart -> { screen = "settings"; true }
                else -> false
            }
        }) {
        val a = if (wallBmp != null) .7f else 1f
        wallBmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        val topC = if (light) lerp(Color.White, accent, if (adaptive) .4f else 0f) else if (adaptive) accent else Color(0xFF1A2230)
        val botC = if (light) Color(0xFFF3F5F7) else Color.Black
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(topC.copy(alpha = a), botC.copy(alpha = a)))))

        when (screen) {
            "add" -> AddScreen(games, { p -> games = if (p in games) games - p else games + p; store.games = games }, { screen = "home" })
            "settings" -> SettingsScreen(layout, overlay, adaptive, wiiDark, wall != null,
                { layout = it; store.layout = it },
                { v -> overlay = v; store.overlay = v
                    if (v && !Settings.canDrawOverlays(ctx)) ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))) },
                { adaptive = it; store.adaptive = it },
                { wiiDark = it; store.wiiDark = it },
                { wallPicker.launch(arrayOf("image/*")) },
                { wall = null; store.wall = null },
                { screen = "home" })
            else -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                if (n == 0) EmptyHome(act, light)
                else when (layout) {
                    "wiicar" -> WiiCarousel(items, cur, act, wiiDark)
                    "wiigrid" -> WiiGrid(items, cur, act, wiiDark)
                    else -> SteamView(items, cur, act)
                }
            }
        }
    }

    menuFor?.let { g ->
        AlertDialog(onDismissRequest = { menuFor = null },
            title = { Text(g.name) },
            text = {
                Column {
                    MenuRow("▶  Lancer") { menuFor = null; doLaunch(g) }
                    MenuRow("🖼  Choisir une image de couverture") { menuFor = null; coverFor = g.pkg; coverPicker.launch(arrayOf("image/*")) }
                    if (g.cover != null) MenuRow("↺  Retirer la couverture") { store.setCover(g.pkg, null); coverVer++; menuFor = null }
                    MenuRow("🗑  Retirer de la bibliothèque") { games = games - g.pkg; store.games = games; menuFor = null }
                }
            },
            confirmButton = { TextButton({ menuFor = null }) { Text("Fermer") } })
    }
}

@Composable
fun MenuRow(text: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, fontSize = 16.sp)
    }
}

@Composable
fun BigBtn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, bg: Color = Color(0x33FFFFFF), fg: Color = Color.White) {
    Box(modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(bg).clickable(onClick = onClick).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center) { Text(text, color = fg, fontWeight = FontWeight.Medium) }
}

@Composable
fun RoundBtn(text: String, onClick: () -> Unit, size: Dp = 56.dp, bg: Color = Color(0x55000000), fg: Color = Color.White, border: Color = Color.Transparent) {
    Box(Modifier.size(size).clip(CircleShape).background(bg).border(3.dp, border, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) { Text(text, color = fg, fontSize = (size.value * 0.42f).sp) }
}

@Composable
fun EmptyHome(a: Act, light: Boolean) {
    val fg = if (light) WII_TEXT else Color.White
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Aucun jeu dans ta bibliothèque", color = fg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        BigBtn("＋  Ajouter des jeux", a.add, bg = WII_BLUE)
        Spacer(Modifier.height(10.dp))
        BigBtn("⚙  Réglages", a.settings, bg = Color(0x55000000))
    }
}

@Composable
fun Tile(g: Game, w: Dp, h: Dp, focused: Boolean, ring: Color, onClick: () -> Unit, onLong: () -> Unit,
         modifier: Modifier = Modifier, showName: Boolean = true) {
    val shape = RoundedCornerShape(10.dp)
    Box(modifier.size(w, h).clip(shape)
        .background(Brush.verticalGradient(listOf(g.color, lerp(g.color, Color.Black, .6f))))
        .then(if (focused) Modifier.border(3.dp, ring, shape) else Modifier)
        .combinedClickable(onClick = onClick, onLongClick = onLong)) {
        val cover = g.cover
        if (cover != null) {
            Image(cover.asImageBitmap(), g.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val s = minOf(w, h)
            Image(g.icon.asImageBitmap(), g.name, Modifier.align(Alignment.Center).size(s * 0.62f).clip(RoundedCornerShape(s * 0.14f)))
            if (showName) Text(g.name, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 4.dp, vertical = 5.dp))
        }
    }
}

/* ---------- Style Steam Big Picture / Steam Deck ---------- */
@Composable
fun SteamView(items: List<Game>, cur: Int, a: Act) {
    val g = items[cur]
    val st = rememberLazyListState()
    LaunchedEffect(cur) { st.animateScrollToItem(cur) }
    Box(Modifier.fillMaxSize()) {
        val cover = g.cover
        if (cover != null) Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = .6f)
        else Image(g.icon.asImageBitmap(), null, Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 64.dp).size(230.dp).clip(RoundedCornerShape(46.dp)), alpha = .85f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, .5f to Color.Transparent, 1f to Color.Black.copy(alpha = .92f))))

        Row(Modifier.align(Alignment.TopEnd).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundBtn("＋", a.add); RoundBtn("⚙", a.settings)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(bottom = 64.dp)) {
            Text("Tous les jeux · ${items.size}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, bottom = 8.dp))
            LazyRow(state = st, contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(items, key = { _, x -> x.pkg }) { i, x ->
                    val f = i == cur
                    Tile(x, if (f) 300.dp else 118.dp, 170.dp, f, Color.White,
                        { if (f) a.launch(i) else a.select(i) }, { a.menu(i) })
                }
            }
            Text(g.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, top = 10.dp))
            Text("▶ Touche la carte pour lancer", color = Color(0xFF7CFC9A), fontSize = 12.sp, modifier = Modifier.padding(start = 24.dp))
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .55f)).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BigBtn("☰  Réglages", a.settings, bg = Color.Transparent)
            Spacer(Modifier.weight(1f))
            BigBtn("🎲  Aléatoire", a.random, bg = Color.Transparent)
            BigBtn("⋯  Options", { a.menu(cur) }, bg = Color.Transparent)
            BigBtn("＋  Ajouter", a.add, bg = Color.Transparent)
            BigBtn("Ⓐ  Lancer", { a.launch(cur) }, bg = Color(0x5522C55E))
        }
    }
}

/* ---------- Style Wii : barre du bas ---------- */
@Composable
fun WiiBar(title: String, subtitle: String, a: Act, dark: Boolean, modifier: Modifier = Modifier) {
    val txt = if (dark) Color.White else WII_TEXT
    val btn = if (dark) Color(0xFF1E2630) else Color.White
    var time by remember { mutableStateOf(clock()) }
    LaunchedEffect(Unit) { while (true) { time = clock(); delay(15000) } }
    Box(modifier.fillMaxWidth().height(104.dp)
        .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
        .background(Brush.verticalGradient(if (dark) listOf(Color(0xFF2B3542), Color(0xFF151B23)) else listOf(Color.White, Color(0xFFD3DBE3))))) {
        Row(Modifier.fillMaxSize().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            RoundBtn("⚙", a.settings, 72.dp, btn, txt, WII_BLUE)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(time, color = txt, fontSize = 30.sp, fontWeight = FontWeight.Light)
                Text(title, color = txt, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = txt.copy(alpha = .7f), fontSize = 11.sp)
            }
            RoundBtn("🎲", a.random, 56.dp, btn, txt, WII_BLUE)
            Spacer(Modifier.width(12.dp))
            RoundBtn("＋", a.add, 72.dp, btn, txt, WII_BLUE)
        }
    }
}

@Composable
fun Arrow(glyph: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.width(64.dp).fillMaxHeight().clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(glyph, color = WII_BLUE, fontSize = 40.sp)
    }
}

/* ---------- Style Wii : carrousel de jaquettes ---------- */
@Composable
fun WiiCarousel(items: List<Game>, cur: Int, a: Act, dark: Boolean) {
    val n = items.size
    val curS = rememberUpdatedState(cur)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().pointerInput(n) {
            var acc = 0f
            detectHorizontalDragGestures(onDragEnd = { acc = 0f }) { _, d ->
                acc += d
                if (acc < -60f) { a.select(min(curS.value + 1, n - 1)); acc = 0f }
                else if (acc > 60f) { a.select(max(curS.value - 1, 0)); acc = 0f }
            }
        }) {
            items.forEachIndexed { i, g ->
                if (abs(i - cur) <= 4) key(g.pkg) { WiiCard(g, i, i - cur, a) }
            }
            Arrow("◀", { a.select(max(cur - 1, 0)) }, Modifier.align(Alignment.CenterStart))
            Arrow("▶", { a.select(min(cur + 1, n - 1)) }, Modifier.align(Alignment.CenterEnd))
        }
        WiiBar(items[cur].name, "Jeux : $n  •  ${cur + 1}/$n", a, dark)
    }
}

@Composable
fun BoxScope.WiiCard(g: Game, i: Int, d: Int, a: Act) {
    val df by animateFloatAsState(d.toFloat(), label = "d")
    val ad = abs(df)
    val dir = if (df < 0f) -1f else 1f
    val x = dir * (min(ad, 1f) * 150f + max(ad - 1f, 0f) * 52f)
    val rot = -df.coerceIn(-1f, 1f) * 55f
    val sc = if (ad < 1f) 1.25f - .25f * ad else max(.55f, 1f - .1f * (ad - 1f))
    val m = Modifier.align(Alignment.Center).offset(x.dp, (-6).dp).zIndex(10f - ad)
        .graphicsLayer {
            rotationY = rot; scaleX = sc; scaleY = sc; cameraDistance = 14f * density
            alpha = (1f - max(ad - 3f, 0f)).coerceIn(0f, 1f)
        }
    Tile(g, 130.dp, 176.dp, d == 0, WII_BLUE, { if (d == 0) a.launch(i) else a.select(i) }, { a.menu(i) }, m)
}

/* ---------- Style Wii : grille de jaquettes avec pages ---------- */
@Composable
fun WiiGrid(items: List<Game>, cur: Int, a: Act, dark: Boolean) {
    val n = items.size
    Column(Modifier.fillMaxSize()) {
        var pageInfo by remember { mutableStateOf("") }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp)) {
            val tw = 92.dp; val th = 124.dp; val gap = 10.dp
            val cols = max(1, ((maxWidth - 128.dp) / (tw + gap)).toInt())
            val rows = max(1, min(4, (maxHeight / (th + gap)).toInt()))
            val per = cols * rows
            val pages = (n + per - 1) / per
            val page = cur / per
            pageInfo = "Jeux : $n  •  Page ${page + 1}/$pages"
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Arrow("◀", { a.select(max(page - 1, 0) * per) })
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    for (r in 0 until rows) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (c in 0 until cols) {
                                val idx = page * per + r * cols + c
                                if (idx < n) Tile(items[idx], tw, th, idx == cur, WII_BLUE, { a.launch(idx) }, { a.menu(idx) })
                                else Spacer(Modifier.size(tw, th))
                            }
                        }
                    }
                }
                Arrow("▶", { a.select(min(page + 1, pages - 1) * per) })
            }
        }
        WiiBar(items[cur].name, pageInfo, a, dark)
    }
}

/* ---------- Ajout de jeux ---------- */
@Composable
fun AddScreen(already: List<String>, onToggle: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val apps = remember {
        val pm = ctx.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { Triple(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
            .filter { it.first != ctx.packageName }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }
    val shown = apps.filter { it.second.contains(query, ignoreCase = true) }
    Column(Modifier.fillMaxSize().background(PANEL).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
            BigBtn("← Terminé", onBack)
            Text("  ${already.size} jeu(x) dans la bibliothèque", color = Color.White, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Rechercher une application") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        LazyColumn {
            items(shown.size) { i ->
                val (pkg, name, icon) = shown[i]
                val bmp = remember(pkg) { icon.toBitmap(96, 96).asImageBitmap() }
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { onToggle(pkg) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Image(bmp, null, Modifier.size(44.dp))
                    Text(name, color = Color.White, modifier = Modifier.padding(start = 12.dp).weight(1f))
                    Text(if (pkg in already) "✓" else "＋", color = if (pkg in already) Color(0xFF7CFC9A) else Color.Gray, fontSize = 24.sp)
                }
            }
        }
    }
}

/* ---------- Réglages ---------- */
@Composable
fun OptionRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
        .border(2.dp, if (selected) WII_BLUE else Color(0x33FFFFFF), RoundedCornerShape(14.dp))
        .clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color.White.copy(alpha = .65f), fontSize = 12.sp)
        }
        if (selected) Text("✓", color = WII_BLUE, fontSize = 22.sp)
    }
}

@Composable
fun SwitchRow(text: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!value) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Color.White, modifier = Modifier.weight(1f))
        Switch(value, onChange)
    }
}

@Composable
fun SettingsScreen(layout: String, overlay: Boolean, adaptive: Boolean, wiiDark: Boolean, hasWall: Boolean,
                   onLayout: (String) -> Unit, onOverlay: (Boolean) -> Unit, onAdaptive: (Boolean) -> Unit, onWiiDark: (Boolean) -> Unit,
                   onPickWall: () -> Unit, onClearWall: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(PANEL).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BigBtn("← Retour", onBack, Modifier.align(Alignment.Start))
        Text("Interface", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        OptionRow("Steam Big Picture", "Grande carte, fond sombre, barre de boutons", layout == "bigpicture") { onLayout("bigpicture") }
        OptionRow("Wii – carrousel", "Jaquettes inclinées, fond clair, barre Wii", layout == "wiicar") { onLayout("wiicar") }
        OptionRow("Wii – grille", "Pages de jaquettes, lancement en un toucher", layout == "wiigrid") { onLayout("wiigrid") }
        Text("Options", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        SwitchRow("Stats en direct pendant le jeu (RAM, température…)", overlay, onOverlay)
        SwitchRow("Fond adaptatif aux couleurs de l'icône", adaptive, onAdaptive)
        SwitchRow("Mode sombre (styles Wii)", wiiDark, onWiiDark)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigBtn("Choisir un fond d'écran", onPickWall)
            if (hasWall) BigBtn("Retirer le fond", onClearWall)
        }
        Text("Astuce : appui long sur un jeu pour lui mettre une image de couverture.", color = Color.White.copy(alpha = .6f), fontSize = 12.sp)
    }
}
