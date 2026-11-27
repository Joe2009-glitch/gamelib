package com.gamehub

import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusable
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import kotlin.math.*

data class Game(val pkg: String, val name: String, val icon: Bitmap)

class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("hub", 0)
    var games: List<String>
        get() = p.getString("games", "")!!.split(",").filter { it.isNotBlank() }
        set(v) { p.edit().putString("games", v.joinToString(",")).apply() }
    var layout: String get() = p.getString("layout", "bigpicture")!!; set(v) { p.edit().putString("layout", v).apply() }
    var overlay: Boolean get() = p.getBoolean("overlay", false); set(v) { p.edit().putBoolean("overlay", v).apply() }
    var adaptive: Boolean get() = p.getBoolean("adaptive", true); set(v) { p.edit().putBoolean("adaptive", v).apply() }
    var wall: String? get() = p.getString("wall", null); set(v) { p.edit().putString("wall", v).apply() }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { App() } }
    }
    override fun onResume() { super.onResume(); stopService(Intent(this, StatsService::class.java)) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun App() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var games by remember { mutableStateOf(store.games) }
    var layout by remember { mutableStateOf(store.layout) }
    var overlay by remember { mutableStateOf(store.overlay) }
    var adaptive by remember { mutableStateOf(store.adaptive) }
    var wall by remember { mutableStateOf(store.wall) }
    var sel by remember { mutableIntStateOf(0) }
    var screen by remember { mutableStateOf("home") }
    var toRemove by remember { mutableStateOf<Game?>(null) }
    val pm = ctx.packageManager

    val items = remember(games) {
        games.mapNotNull { pkg ->
            runCatching { Game(pkg, pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString(), pm.getApplicationIcon(pkg).toBitmap(256, 256)) }.getOrNull()
        }
    }
    val n = items.size
    val cur = if (n == 0) 0 else sel.coerceIn(0, n - 1)
    val wallBmp = remember(wall) {
        wall?.let { runCatching { ctx.contentResolver.openInputStream(Uri.parse(it))!!.use { s ->
            BitmapFactory.decodeStream(s, null, BitmapFactory.Options().apply { inSampleSize = 2 }) } }.getOrNull() }
    }
    val accentTarget = remember(cur, items) {
        items.getOrNull(cur)?.let { val p = Palette.from(it.icon).generate(); Color(p.getVibrantColor(p.getDominantColor(0xFF3A3F8F.toInt()))) } ?: Color(0xFF3A3F8F)
    }
    val accent by animateColorAsState(accentTarget, label = "accent")

    fun launch(g: Game) {
        if (overlay && Settings.canDrawOverlays(ctx)) ctx.startForegroundService(Intent(ctx, StatsService::class.java))
        pm.getLaunchIntentForPackage(g.pkg)?.let { ctx.startActivity(it) }
    }
    fun tap(i: Int) { if (i == cur) launch(items[i]) else sel = i }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            wall = uri.toString(); store.wall = wall
        }
    }
    BackHandler(screen != "home") { screen = "home" }
    val fr = remember { FocusRequester() }
    LaunchedEffect(screen) { if (screen == "home") runCatching { fr.requestFocus() } }

    Box(Modifier.fillMaxSize().background(Color(0xFF101018))
        .focusRequester(fr).focusable()
        .onPreviewKeyEvent { e ->
            if (screen != "home" || n == 0 || e.type != KeyEventType.KeyDown) false
            else when (e.key) {
                Key.DirectionRight, Key.DirectionDown -> { sel = (cur + 1) % n; true }
                Key.DirectionLeft, Key.DirectionUp -> { sel = (cur + n - 1) % n; true }
                Key.ButtonA, Key.Enter, Key.DirectionCenter -> { launch(items[cur]); true }
                Key.ButtonStart -> { screen = "settings"; true }
                else -> false
            }
        }) {
        wallBmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        val top = if (adaptive) accent.copy(alpha = if (wallBmp != null) .65f else .95f) else Color.Black.copy(alpha = .35f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, Color.Black.copy(alpha = .88f)))))

        when (screen) {
            "add" -> AddScreen(games, { p -> games = if (p in games) games - p else games + p; store.games = games }, { screen = "home" })
            "settings" -> SettingsScreen(layout, overlay, adaptive, wall != null,
                { layout = it; store.layout = it },
                { v -> overlay = v; store.overlay = v
                    if (v && !Settings.canDrawOverlays(ctx)) ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))) },
                { adaptive = it; store.adaptive = it },
                { picker.launch(arrayOf("image/*")) },
                { wall = null; store.wall = null },
                { screen = "home" })
            else -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ma bibliothèque", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
                    TextButton({ screen = "add" }) { Text("＋ Ajouter") }
                    TextButton({ screen = "settings" }) { Text("⚙ Réglages") }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (n == 0) Text("Aucun jeu.\nAppuie sur « Ajouter » pour importer tes applications.",
                        color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center))
                    else when (layout) {
                        "wheel" -> Wheel(items, cur, ::tap, { toRemove = items[it] }, { sel = it })
                        "grid" -> GridView(items, cur, ::tap) { toRemove = items[it] }
                        else -> BigPicture(items, cur, ::tap) { toRemove = items[it] }
                    }
                }
            }
        }
    }
    toRemove?.let { g ->
        AlertDialog(onDismissRequest = { toRemove = null },
            title = { Text("Retirer ${g.name} ?") },
            text = { Text("Le jeu reste installé, il disparaît juste de la bibliothèque.") },
            confirmButton = { TextButton({ games = games - g.pkg; store.games = games; toRemove = null }) { Text("Retirer") } },
            dismissButton = { TextButton({ toRemove = null }) { Text("Annuler") } })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GameIcon(g: Game, size: Dp, selected: Boolean, onTap: () -> Unit, onLong: () -> Unit, modifier: Modifier = Modifier) {
    Image(g.icon.asImageBitmap(), g.name,
        modifier.size(size).clip(RoundedCornerShape(size / 4))
            .border(if (selected) 3.dp else 0.dp, if (selected) Color.White else Color.Transparent, RoundedCornerShape(size / 4))
            .combinedClickable(onClick = onTap, onLongClick = onLong))
}

@Composable
fun BigPicture(items: List<Game>, cur: Int, onTap: (Int) -> Unit, onLong: (Int) -> Unit) {
    val st = rememberLazyListState()
    LaunchedEffect(cur) { st.animateScrollToItem(cur) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Text(items[cur].name, fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(start = 40.dp))
        Text("Touche une 2ᵉ fois / bouton A pour lancer • appui long : retirer", fontSize = 12.sp, color = Color.White.copy(alpha = .7f), modifier = Modifier.padding(start = 40.dp, bottom = 24.dp))
        LazyRow(state = st, contentPadding = PaddingValues(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(items) { i, g ->
                val sz by animateDpAsState(if (i == cur) 150.dp else 100.dp, label = "sz")
                GameIcon(g, sz, i == cur, { onTap(i) }, { onLong(i) })
            }
        }
    }
}

@Composable
fun GridView(items: List<Game>, cur: Int, onTap: (Int) -> Unit, onLong: (Int) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(92.dp), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(items) { i, g ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GameIcon(g, 80.dp, i == cur, { onTap(i) }, { onLong(i) })
                Text(g.name, color = Color.White, fontSize = 12.sp, maxLines = 1, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun Wheel(items: List<Game>, cur: Int, onTap: (Int) -> Unit, onLong: (Int) -> Unit, onSel: (Int) -> Unit) {
    val n = items.size
    val step = 360f / n
    var turn by remember { mutableFloatStateOf(cur.toFloat()) }
    var last by remember { mutableIntStateOf(cur) }
    LaunchedEffect(cur) {
        if (cur != last) { var d = cur - last; if (d > n / 2) d -= n; if (d < -n / 2) d += n; turn += d; last = cur }
    }
    val rot by animateFloatAsState(-turn * step, label = "rot")
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(n, cur) {
        var acc = 0f
        detectHorizontalDragGestures(onDragEnd = { acc = 0f }) { _, d ->
            acc += d
            if (abs(acc) > 70) { onSel((cur + (if (acc < 0) 1 else -1) + n) % n); acc = 0f }
        }
    }) {
        val r = minOf(maxWidth, maxHeight) * 0.36f
        items.forEachIndexed { i, g ->
            val a = Math.toRadians((i * step + rot - 90).toDouble())
            val s = i == cur
            val sz by animateDpAsState(if (s) 96.dp else 60.dp, label = "sz")
            GameIcon(g, sz, s, { onTap(i) }, { onLong(i) },
                Modifier.align(Alignment.Center).offset((cos(a) * r.value).dp, (sin(a) * r.value).dp).zIndex(if (s) 1f else 0f))
        }
        Text(items[cur].name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.align(Alignment.Center).width(110.dp))
    }
}

@Composable
fun AddScreen(already: List<String>, onToggle: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val apps = remember {
        val pm = ctx.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { Triple(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
            .filter { it.first != ctx.packageName }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            TextButton(onBack) { Text("← Retour") }
            Text("Ajouter / retirer des jeux", color = Color.White, fontWeight = FontWeight.Bold)
        }
        LazyColumn {
            items(apps.size) { i ->
                val (pkg, name, icon) = apps[i]
                val bmp = remember(pkg) { icon.toBitmap(96, 96).asImageBitmap() }
                Row(Modifier.fillMaxWidth().clickable { onToggle(pkg) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Image(bmp, null, Modifier.size(44.dp))
                    Text(name, color = Color.White, modifier = Modifier.padding(start = 12.dp).weight(1f))
                    if (pkg in already) Text("✓", color = Color(0xFF7CFC9A), fontSize = 20.sp)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(layout: String, overlay: Boolean, adaptive: Boolean, hasWall: Boolean,
                   onLayout: (String) -> Unit, onOverlay: (Boolean) -> Unit, onAdaptive: (Boolean) -> Unit,
                   onPickWall: () -> Unit, onClearWall: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(onBack) { Text("← Retour") }
        Text("Interface", color = Color.White, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("bigpicture" to "Big Picture", "wheel" to "Roue", "grid" to "Grille").forEach { (k, l) ->
                FilterChip(layout == k, { onLayout(k) }, { Text(l) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Stats en direct pendant le jeu (RAM, température…)", color = Color.White, modifier = Modifier.weight(1f))
            Switch(overlay, onOverlay)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Fond adaptatif aux couleurs de l'icône", color = Color.White, modifier = Modifier.weight(1f))
            Switch(adaptive, onAdaptive)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onPickWall) { Text("Choisir un fond d'écran") }
            if (hasWall) OutlinedButton(onClearWall) { Text("Retirer") }
        }
    }
}
