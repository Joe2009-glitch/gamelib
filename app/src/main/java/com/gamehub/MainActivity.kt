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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val hub by lazy { Hub(this) }
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        requestedOrientation = orientationConst(hub.orient)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { App(hub) } }
        hub.applyWindow()
    }
    override fun onResume() { super.onResume(); hub.onReturn() }
}

@Composable
fun App(hub: Hub) {
    val ctx = LocalContext.current
    LaunchedEffect(hub.games, hub.coverVer) { hub.reload() }
    LaunchedEffect(Unit) { hub.autoAddNow() }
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
    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) hub.createShortcut(uri.toString())
    }

    val d = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(d.density * hub.uiScale, d.fontScale),
        LocalShowNames provides hub.flag("names"),
        LocalRound provides hub.flag("round")
    ) {
        Box(Modifier.fillMaxSize().focusRequester(fr).focusable().onPreviewKeyEvent { hub.onKey(it) }) {
            Backdrop(hub)
            when (hub.screen) {
                "add" -> AddScreen(hub)
                "settings" -> SettingsScreen(hub, { wallPicker.launch(arrayOf("image/*")) }, { iconPicker.launch(arrayOf("image/*")) })
                "search" -> SearchScreen(hub)
                else -> Home(hub)
            }
            hub.menuFor?.let { g -> GameMenu(hub, g) { pkg -> hub.coverFor = pkg; coverPicker.launch(arrayOf("image/*")) } }
            if (hub.mainMenu) MainMenu(hub)
            hub.confirmFor?.let { g ->
                AlertDialog(onDismissRequest = { hub.confirmFor = null },
                    title = { Text("Lancer ${g.name} ?") },
                    confirmButton = { TextButton({ hub.confirmFor = null; hub.doLaunch(g) }) { Text("Lancer") } },
                    dismissButton = { TextButton({ hub.confirmFor = null }) { Text("Annuler") } })
            }
        }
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
            Box(Modifier.padding(horizontal = 16.dp)) { TopHud(hub, showStatus = !wii && hub.flag("hud_status")) }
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
            if (wii) WiiBar(hub) else if (hub.flag("hintbar")) HintBar(hub)
        }
    }
}
