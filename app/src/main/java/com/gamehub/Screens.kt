package com.gamehub

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.graphics.drawable.toBitmap

@Composable
fun BackBtn(onBack: () -> Unit, label: String = "← Retour") {
    Tap(onBack, bg = Color(0x33FFFFFF)) { Text(label, color = Color.White, modifier = Modifier.padding(horizontal = 18.dp)) }
}

@Composable
fun AddScreen(hub: Hub) {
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
            BackBtn({ hub.screen = "home" }, "← Terminé")
            Text("  ${hub.games.size} jeu(x) dans la bibliothèque", color = Color.White, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Rechercher une application") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        LazyColumn {
            items(shown.size) { i ->
                val (pkg, name, icon) = shown[i]
                val bmp = remember(pkg) { icon.toBitmap(96, 96).asImageBitmap() }
                val on = pkg in hub.games
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { hub.togglePkg(pkg) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Image(bmp, null, Modifier.size(44.dp))
                    Text(name, color = Color.White, modifier = Modifier.padding(start = 12.dp).weight(1f))
                    Text(if (on) "✓" else "＋", color = if (on) GREEN else Color.Gray, fontSize = 24.sp)
                }
            }
        }
    }
}

@Composable
fun SearchScreen(hub: Hub) {
    var q by remember { mutableStateOf("") }
    val res = hub.all.filter { it.name.contains(q, ignoreCase = true) }
    Column(Modifier.fillMaxSize().background(PANEL).safeDrawingPadding().padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackBtn({ hub.screen = "home" })
            Spacer(Modifier.width(10.dp))
            OutlinedTextField(q, { q = it }, singleLine = true, label = { Text("Rechercher un jeu") }, modifier = Modifier.weight(1f))
        }
        LazyColumn {
            items(res.size) { i ->
                val g = res[i]
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { hub.goTo(g) }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Image(g.icon, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                    Text(g.name, color = Color.White, modifier = Modifier.padding(start = 12.dp).weight(1f))
                    if (hub.isFav(g.pkg)) Text("★", color = GOLD, fontSize = 20.sp)
                }
            }
        }
    }
}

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
fun SettingsScreen(hub: Hub, onPickWall: () -> Unit) {
    Column(Modifier.fillMaxSize().background(PANEL).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackBtn({ hub.screen = "home" })
        Text("Interface", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        OptionRow("Steam (Big Picture / Deck)", "Grande carte, onglets, barre de boutons", hub.layout == "bigpicture") { hub.applyLayout("bigpicture") }
        OptionRow("Roue (demi-cercle)", "Le jeu sélectionné est toujours en haut", hub.layout == "wheel") { hub.applyLayout("wheel") }
        OptionRow("Wii – carrousel", "Jaquettes inclinées, barre Wii", hub.layout == "wiicar") { hub.applyLayout("wiicar") }
        OptionRow("Wii – grille", "Pages de jaquettes, lancement en un toucher", hub.layout == "wiigrid") { hub.applyLayout("wiigrid") }

        Text("Apparence", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        SwitchRow("Mode sombre (styles Wii)", hub.wiiDark) { hub.applyWiiDark(it) }
        SwitchRow("Fond adaptatif aux couleurs de l'icône", hub.adaptive) { hub.applyAdaptive(it) }
        Text("Intensité de la couleur du fond : ${(hub.strength * 100).toInt()} %", color = Color.White)
        Slider(hub.strength, { hub.applyStrength(it) }, valueRange = 0f..0.8f)
        Text("Icônes visibles dans la roue", color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(5, 7, 9).forEach { c ->
                Tap({ hub.applyWheelCount(c) }, Modifier.width(72.dp), RoundedCornerShape(12.dp),
                    if (hub.wheelCount == c) WII_BLUE else Color(0x22FFFFFF)) {
                    Text("$c", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tap(onPickWall, bg = Color(0x22FFFFFF)) { Text("Choisir un fond d'écran", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp)) }
            if (hub.wall != null) Tap({ hub.applyWall(null) }, bg = Color(0x22FFFFFF)) { Text("Retirer le fond", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp)) }
        }

        Text("Pendant le jeu", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        SwitchRow("Stats en direct (RAM, température…)", hub.overlay) { hub.applyOverlay(it) }
        Text("Astuce : appui long sur un jeu pour ses options (favori, couverture…).", color = Color.White.copy(alpha = .6f), fontSize = 12.sp)
    }
}
