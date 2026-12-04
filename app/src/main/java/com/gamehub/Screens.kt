package com.gamehub

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
        Tap({ val n = hub.addDetected(); Toast.makeText(ctx, "$n jeu(x) détecté(s) et ajouté(s)", Toast.LENGTH_SHORT).show() },
            Modifier.padding(horizontal = 12.dp, vertical = 4.dp), bg = Color(0x22FFFFFF)) {
            Text("🎮  Ajouter tous les jeux détectés", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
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
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Tap(onClick, Modifier.defaultMinSize(72.dp), RoundedCornerShape(12.dp), if (selected) WII_BLUE else Color(0x22FFFFFF)) {
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp))
    }
}

@Composable
fun Swatch(c: Color, selected: Boolean, onClick: () -> Unit) {
    Tap(onClick, Modifier.size(48.dp).border(if (selected) 3.dp else 0.dp, Color.White, CircleShape), CircleShape, c) {}
}

@Composable
fun Section(t: String) {
    Text(t, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
}

@Composable
fun FlagRow(hub: Hub, key: String, text: String) {
    SwitchRow(text, hub.flag(key)) { hub.applyFlag(key, it) }
}

@Composable
fun SettingsScreen(hub: Hub, onPickWall: () -> Unit, onPickIcon: () -> Unit) {
    Column(Modifier.fillMaxSize().background(PANEL).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BackBtn({ hub.screen = "home" })

        Section("Interface")
        OptionRow("Steam (Big Picture / Deck)", "Grande carte, onglets, barre de boutons", hub.layout == "bigpicture") { hub.applyLayout("bigpicture") }
        OptionRow("Roue (demi-cercle)", "Le jeu sélectionné est toujours en haut", hub.layout == "wheel") { hub.applyLayout("wheel") }
        OptionRow("Wii – carrousel", "Jaquettes inclinées, barre Wii", hub.layout == "wiicar") { hub.applyLayout("wiicar") }
        OptionRow("Wii – grille", "Pages de jaquettes, lancement en un toucher", hub.layout == "wiigrid") { hub.applyLayout("wiigrid") }

        Section("Apparence")
        SwitchRow("Mode sombre (styles Wii)", hub.wiiDark) { hub.applyWiiDark(it) }
        SwitchRow("Fond adaptatif aux couleurs de l'icône", hub.adaptive) { hub.applyAdaptive(it) }
        Text("Intensité de la couleur du fond : ${(hub.strength * 100).toInt()} %", color = Color.White)
        Slider(hub.strength, { hub.applyStrength(it) }, valueRange = 0f..0.8f)
        var tmpScale by remember { mutableFloatStateOf(hub.uiScale) }
        Text("Taille de l'interface : ${(tmpScale * 100).toInt()} %", color = Color.White)
        Slider(tmpScale, { tmpScale = it }, valueRange = 0.8f..1.3f, onValueChangeFinished = { hub.applyUiScale(tmpScale) })
        Text("Couleur d'accentuation", color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ACCENTS.forEachIndexed { i, c -> Swatch(c, hub.accentIdx == i) { hub.applyAccent(i) } }
        }
        FlagRow(hub, "names", "Afficher les noms sur les tuiles")
        FlagRow(hub, "round", "Coins arrondis")
        Text("Icônes visibles dans la roue", color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(5, 7, 9).forEach { c -> Chip("$c", hub.wheelCount == c) { hub.applyWheelCount(c) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tap(onPickWall, bg = Color(0x22FFFFFF)) { Text("Choisir un fond d'écran", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp)) }
            if (hub.wall != null) Tap({ hub.applyWall(null) }, bg = Color(0x22FFFFFF)) { Text("Retirer le fond", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp)) }
        }

        Section("Affichage")
        Text("Orientation de l'écran", color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("Paysage", hub.orient == "landscape") { hub.applyOrient("landscape") }
            Chip("Portrait", hub.orient == "portrait") { hub.applyOrient("portrait") }
            Chip("Auto", hub.orient == "auto") { hub.applyOrient("auto") }
        }
        FlagRow(hub, "immersive", "Plein écran (masquer les barres Android)")
        FlagRow(hub, "keepon", "Garder l'écran allumé dans la bibliothèque")
        FlagRow(hub, "clock12", "Horloge en 12 h (AM/PM)")
        FlagRow(hub, "hud_status", "Afficher l'heure et la batterie en haut")
        FlagRow(hub, "hintbar", "Barre de boutons en bas (styles Steam et Roue)")
        FlagRow(hub, "custombright", "Luminosité personnalisée dans la bibliothèque")
        if (hub.flag("custombright")) Slider(hub.bright, { hub.applyBright(it) }, valueRange = 0.05f..1f)

        Section("Bibliothèque")
        Text("Tri de l'onglet « Tous »", color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("A → Z", hub.sort == "az") { hub.applySort("az") }
            Chip("Plus joués", hub.sort == "played") { hub.applySort("played") }
        }
        FlagRow(hub, "autoadd", "Ajouter automatiquement les nouveaux jeux détectés")
        FlagRow(hub, "playtime", "Temps de jeu précis (statistiques d'utilisation d'Android)")
        if (hub.flag("playtime") && !hub.usageOk) {
            Text("Accès requis : active « GameHub » dans la liste, puis reviens ici.", color = Color.White.copy(alpha = .65f), fontSize = 12.sp)
            Tap({ hub.openUsageSettings() }, bg = WII_BLUE) { Text("Autoriser l'accès à l'utilisation", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp)) }
        }

        Section("Retour sensoriel")
        FlagRow(hub, "haptic", "Vibration légère à la navigation")
        FlagRow(hub, "sounds", "Sons de navigation (si les sons tactiles du système sont actifs)")

        Section("Pendant le jeu")
        SwitchRow("Stats en direct (overlay)", hub.overlay) { hub.applyOverlay(it) }
        FlagRow(hub, "ov_hz", "   • Fréquence de l'écran (Hz)")
        FlagRow(hub, "ov_ram", "   • RAM")
        FlagRow(hub, "ov_temp", "   • Température")
        FlagRow(hub, "ov_bat", "   • Batterie")
        FlagRow(hub, "dnd", "Ne pas déranger pendant le jeu")
        FlagRow(hub, "confirm", "Demander confirmation avant de lancer un jeu")
        FlagRow(hub, "ov_compact", "Overlay compact (une seule ligne)")
        Text("Position de l'overlay", color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("↖", hub.ovPos == "tl") { hub.applyOvPos("tl") }
            Chip("↗", hub.ovPos == "tr") { hub.applyOvPos("tr") }
            Chip("↙", hub.ovPos == "bl") { hub.applyOvPos("bl") }
            Chip("↘", hub.ovPos == "br") { hub.applyOvPos("br") }
        }
        Text("Taille du texte de l'overlay", color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("Petit", hub.ovSize == 10) { hub.applyOvSize(10) }
            Chip("Moyen", hub.ovSize == 12) { hub.applyOvSize(12) }
            Chip("Grand", hub.ovSize == 15) { hub.applyOvSize(15) }
        }

        Section("Données")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tap({ hub.exportConfig() }, bg = Color(0x22FFFFFF)) { Text("Exporter la config", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp)) }
            Tap({ hub.importConfig() }, bg = Color(0x22FFFFFF)) { Text("Importer depuis le presse-papiers", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp)) }
        }
        Tap({ hub.resetStats() }, bg = Color(0x22FFFFFF)) { Text("Effacer temps de jeu et historique", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp)) }

        Section("Icône de l'application")
        Text("Android ne permet pas à une appli de changer sa propre icône : ceci crée un raccourci avec ton image sur l'écran d'accueil.",
            color = Color.White.copy(alpha = .65f), fontSize = 12.sp)
        OutlinedTextField(hub.shortcutLabel, { hub.applyLabel(it) }, singleLine = true, label = { Text("Nom du raccourci") }, modifier = Modifier.fillMaxWidth())
        Tap(onPickIcon, bg = WII_BLUE) { Text("Choisir une image et créer le raccourci", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp)) }
        Spacer(Modifier.height(24.dp))
    }
}
