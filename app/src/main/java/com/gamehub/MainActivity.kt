package com.gamehub

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val hub = remember { Hub(ctx) }
    LaunchedEffect(hub.games, hub.coverVer) { hub.reload() }
    BackHandler(hub.screen != "home" || hub.tab != 0) { hub.back() }
    val fr = remember { FocusRequester() }
    LaunchedEffect(hub.screen) { if (hub.screen == "home") runCatching { fr.requestFocus() } }

    val wallPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            hub.applyWall(uri.toString())
        }
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pkg = hub.coverFor
        if (uri != null && pkg != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            hub.setCover(pkg, uri.toString())
        }
    }

    Box(Modifier.fillMaxSize().focusRequester(fr).focusable().onPreviewKeyEvent { hub.onKey(it) }) {
        Backdrop(hub)
        when (hub.screen) {
            "add" -> AddScreen(hub)
            "settings" -> SettingsScreen(hub) { wallPicker.launch(arrayOf("image/*")) }
            "search" -> SearchScreen(hub)
            else -> Home(hub)
        }
        hub.menuFor?.let { g -> GameMenu(hub, g) { pkg -> hub.coverFor = pkg; coverPicker.launch(arrayOf("image/*")) } }
        if (hub.mainMenu) MainMenu(hub)
    }
}

/** Fond isolé : l'animation de couleur ne recompose pas le reste de l'écran. */
@Composable
fun Backdrop(hub: Hub) {
    val ctx = LocalContext.current
    val target = hub.visible.getOrNull(hub.cur)?.color ?: Color(0xFF3A3F8F)
    val accent by animateColorAsState(target, tween(500), label = "accent")
    val wall by produceState<ImageBitmap?>(null, hub.wall) {
        value = withContext(Dispatchers.Default) { hub.wall?.let { decodeUri(ctx, it, 1600)?.asImageBitmap() } }
    }
    val light = hub.light
    val strength = hub.strength
    Box(Modifier.fillMaxSize().background(if (light) Color(0xFFE8ECF0) else Color(0xFF0B0E13))) {
        wall?.let { w ->
            Image(w, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(if (light) Color.White.copy(alpha = .5f) else Color.Black.copy(alpha = .6f)))
        }
        if (hub.adaptive) Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.verticalGradient(0f to accent.copy(alpha = strength * (if (light) .7f else 1f)), .8f to Color.Transparent))
        })
    }
}

@Composable
fun Home(hub: Hub) {
    val list = hub.visible
    val wii = hub.layout == "wiicar" || hub.layout == "wiigrid"
    Box(Modifier.fillMaxSize()) {
        if (hub.layout == "bigpicture" && hub.loaded) HeroArt(hub)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Box(Modifier.padding(horizontal = 16.dp)) { TopHud(hub, showStatus = !wii) }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
                if (hub.loaded) {
                    if (list.isEmpty()) EmptyMsg(hub)
                    else when (hub.layout) {
                        "wheel" -> WheelBody(hub, list)
                        "wiicar" -> WiiCarousel(hub, list)
                        "wiigrid" -> WiiGrid(hub, list)
                        else -> SteamBody(hub, list)
                    }
                }
            }
            if (wii) WiiBar(hub) else HintBar(hub)
        }
    }
}
