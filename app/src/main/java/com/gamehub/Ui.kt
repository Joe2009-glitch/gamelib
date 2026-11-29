@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.gamehub

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

val PANEL = Color(0xFF14171F)
var WII_BLUE: Color by mutableStateOf(Color(0xFF3B9AD9))
val ACCENTS = listOf(Color(0xFF3B9AD9), Color(0xFF22C55E), Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFFA855F7), Color(0xFFEC4899))
val LocalShowNames = compositionLocalOf { true }
val LocalRound = compositionLocalOf { true }
val WII_TEXT = Color(0xFF334155)
val GREEN = Color(0xFF7CFC9A)
val GOLD = Color(0xFFFFD166)

/** Zone tactile légère : minimum 48 dp, clip + clic directs (pas de recomposition inutile). */
@Composable
fun Tap(onClick: () -> Unit, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(14.dp),
        bg: Color = Color.Transparent, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.defaultMinSize(48.dp, 48.dp).clip(shape).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center, content = content)
}

@Composable
fun RoundBtn(glyph: String, onClick: () -> Unit, size: Dp, bg: Color, fg: Color, border: Color = Color.Transparent) {
    Tap(onClick, Modifier.size(size).border(3.dp, border, CircleShape), CircleShape, bg) {
        Text(glyph, color = fg, fontSize = (size.value * 0.4f).sp)
    }
}

@Composable
fun IconBtn(glyph: String, hub: Hub, onClick: () -> Unit) {
    Tap(onClick, Modifier.size(52.dp), CircleShape) { Text(glyph, color = hub.fg, fontSize = 22.sp) }
}

@Composable
fun Tabs(hub: Hub) {
    val names = listOf("Tous", "Récents", "★ Favoris")
    Row(Modifier.clip(RoundedCornerShape(26.dp))
        .background(if (hub.light) Color(0x14000000) else Color(0x33FFFFFF)).padding(4.dp)) {
        names.forEachIndexed { i, n ->
            val on = hub.tab == i
            Tap({ hub.applyTab(i) }, Modifier.height(44.dp), RoundedCornerShape(22.dp),
                if (on) (if (hub.light) Color.White else Color(0xFFE6EDF5)) else Color.Transparent) {
                Text(n, color = if (on) Color(0xFF111827) else hub.fg, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
fun StatusText(hub: Hub) {
    val ctx = LocalContext.current
    val h12 = hub.flag("clock12")
    var t by remember { mutableStateOf(clock(h12)) }
    var b by remember { mutableIntStateOf(battery(ctx)) }
    LaunchedEffect(h12) { while (true) { t = clock(h12); b = battery(ctx); delay(20000) } }
    Text((if (b >= 0) "$b%   " else "") + t, color = hub.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 8.dp))
}

@Composable
fun HudIcons(hub: Hub, showStatus: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (showStatus) StatusText(hub)
        IconBtn("🔍", hub) { hub.screen = "search" }
        IconBtn("＋", hub) { hub.screen = "add" }
        IconBtn("⚙", hub) { hub.screen = "settings" }
    }
}

@Composable
fun TopHud(hub: Hub, showStatus: Boolean) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        if (maxWidth < 560.dp) {
            Column {
                Tabs(hub)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { HudIcons(hub, showStatus) }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Tabs(hub)
                Spacer(Modifier.weight(1f))
                HudIcons(hub, showStatus)
            }
        }
    }
}

@Composable
fun Hint(glyph: String, label: String, onClick: () -> Unit) {
    Tap(onClick, Modifier.height(46.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 10.dp)) {
            Text(glyph, color = Color.White, fontSize = 18.sp)
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun HintBar(hub: Hub) {
    Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .5f)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Tap({ hub.mainMenu = true }, Modifier.height(44.dp), RoundedCornerShape(24.dp), Color(0x26FFFFFF)) {
            Text("☰  MENU", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
        }
        Spacer(Modifier.weight(1f))
        Hint("🎲", "ALÉATOIRE") { hub.random() }
        Hint("≡", "OPTIONS") { hub.optionsCur() }
        Hint("Ⓐ", "LANCER") { hub.launchCur() }
        Hint("Ⓑ", "RETOUR") { hub.back() }
    }
}

@Composable
fun WiiBar(hub: Hub) {
    val dark = !hub.light
    val txt = if (dark) Color.White else WII_TEXT
    val btn = if (dark) Color(0xFF1E2630) else Color.White
    val g = hub.visible.getOrNull(hub.cur)
    val h12 = hub.flag("clock12")
    var time by remember { mutableStateOf(clock(h12)) }
    LaunchedEffect(h12) { while (true) { time = clock(h12); delay(15000) } }
    Box(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
        .background(Brush.verticalGradient(if (dark) listOf(Color(0xFF2B3542), Color(0xFF151B23)) else listOf(Color.White, Color(0xFFD3DBE3))))) {
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundBtn("⚙", { hub.screen = "settings" }, 60.dp, btn, txt, WII_BLUE)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(time, color = txt, fontSize = 26.sp, fontWeight = FontWeight.Light)
                Text(g?.name ?: "", color = txt, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Jeux : ${hub.visible.size}  •  ${if (hub.visible.isEmpty()) 0 else hub.cur + 1}/${hub.visible.size}",
                    color = txt.copy(alpha = .7f), fontSize = 10.sp)
            }
            RoundBtn("🎲", { hub.random() }, 52.dp, btn, txt, WII_BLUE)
            Spacer(Modifier.width(10.dp))
            RoundBtn("☰", { hub.mainMenu = true }, 60.dp, btn, txt, WII_BLUE)
        }
    }
}

@Composable
fun Tile(g: Game, w: Dp, h: Dp, focused: Boolean, ring: Color, fav: Boolean, onClick: () -> Unit, onLong: () -> Unit,
         modifier: Modifier = Modifier, showName: Boolean = true) {
    val shape = RoundedCornerShape(if (LocalRound.current) 10.dp else 0.dp)
    val names = showName && LocalShowNames.current
    Box(modifier.size(w, h).clip(shape)
        .background(Brush.verticalGradient(listOf(g.color, lerp(g.color, Color.Black, .65f))))
        .combinedClickable(onClick = onClick, onLongClick = onLong)
        .then(if (focused) Modifier.border(3.dp, ring, shape) else Modifier)) {
        val cover = g.cover
        if (cover != null) {
            Image(cover, g.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val s = minOf(w, h)
            Image(g.icon, g.name, Modifier.align(Alignment.Center).size(s * 0.62f).clip(RoundedCornerShape(s * 0.14f)))
            if (names) Text(g.name, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 4.dp, vertical = 5.dp))
        }
        if (fav) Text("★", color = GOLD, fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp))
    }
}

@Composable
fun EmptyMsg(hub: Hub) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(when {
            hub.games.isEmpty() -> "Ta bibliothèque est vide"
            hub.tab == 1 -> "Aucun jeu lancé pour l'instant"
            else -> "Aucun favori : appui long sur un jeu puis « Favoris »"
        }, color = hub.fg, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (hub.games.isEmpty()) {
            Spacer(Modifier.height(16.dp))
            Tap({ hub.screen = "add" }, bg = WII_BLUE) {
                Text("＋  Ajouter des jeux", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 22.dp))
            }
        }
    }
}

@Composable
fun MenuRow(text: String, onClick: () -> Unit) {
    Tap(onClick, Modifier.fillMaxWidth(), RoundedCornerShape(10.dp)) {
        Text(text, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))
    }
}

@Composable
fun GameMenu(hub: Hub, g: Game, onCover: (String) -> Unit) {
    AlertDialog(onDismissRequest = { hub.menuFor = null },
        title = { Text(g.name) },
        text = {
            Column {
                MenuRow("▶  Lancer") { hub.menuFor = null; hub.launch(g) }
                MenuRow(if (hub.isFav(g.pkg)) "☆  Retirer des favoris" else "★  Ajouter aux favoris") { hub.toggleFav(g); hub.menuFor = null }
                MenuRow("🖼  Choisir une image de couverture") { hub.menuFor = null; onCover(g.pkg) }
                if (g.cover != null) MenuRow("↺  Retirer la couverture") { hub.setCover(g.pkg, null); hub.menuFor = null }
                MenuRow("🗑  Retirer de la bibliothèque") { hub.removeGame(g); hub.menuFor = null }
            }
        },
        confirmButton = { TextButton({ hub.menuFor = null }) { Text("Fermer") } })
}

@Composable
fun MainMenu(hub: Hub) {
    AlertDialog(onDismissRequest = { hub.mainMenu = false },
        title = { Text("Menu") },
        text = {
            Column {
                MenuRow("⚙  Réglages") { hub.mainMenu = false; hub.screen = "settings" }
                MenuRow("＋  Ajouter des jeux") { hub.mainMenu = false; hub.screen = "add" }
                MenuRow("🔍  Rechercher") { hub.mainMenu = false; hub.screen = "search" }
                MenuRow("🎲  Jeu aléatoire") { hub.mainMenu = false; hub.random() }
                Spacer(Modifier.height(6.dp))
                Text("Style", fontSize = 12.sp)
                listOf("bigpicture" to "Steam", "wheel" to "Roue", "wiicar" to "Wii carrousel", "wiigrid" to "Wii grille").forEach { (k, l) ->
                    MenuRow((if (hub.layout == k) "✓  " else "○  ") + l) { hub.applyLayout(k); hub.mainMenu = false }
                }
            }
        },
        confirmButton = { TextButton({ hub.mainMenu = false }) { Text("Fermer") } })
}
