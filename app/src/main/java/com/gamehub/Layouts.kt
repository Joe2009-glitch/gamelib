@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.gamehub

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import kotlin.math.*

@Composable
fun HeroArt(hub: Hub) {
    val g = hub.visible.getOrNull(hub.cur) ?: return
    val cover = g.cover
    Box(Modifier.fillMaxSize()) {
        if (cover != null) Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = .5f)
        else Image(g.icon, null, Modifier.align(Alignment.TopEnd).padding(top = 70.dp, end = 80.dp).size(190.dp)
            .clip(RoundedCornerShape(42.dp)), alpha = .75f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = .4f), .45f to Color.Transparent, 1f to Color.Black.copy(alpha = .92f))))
    }
}

/* ---------- Steam (Big Picture / Deck) ---------- */
@Composable
fun BoxScope.SteamBody(hub: Hub, list: List<Game>) {
    val cur = hub.cur
    val st = rememberLazyListState()
    LaunchedEffect(cur) { st.animateScrollToItem(cur) }
    val g = list[cur]
    Column(Modifier.align(Alignment.BottomStart)) {
        Text(hub.tabTitle(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        LazyRow(state = st, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(list, key = { _, x -> x.pkg }) { i, x ->
                val f = i == cur
                val w by animateDpAsState(if (f) 266.dp else 104.dp, label = "w")
                Tile(x, w, 150.dp, f, Color.White, hub.isFav(x.pkg),
                    { if (f) hub.launchIndex(i) else hub.select(i) }, { hub.menuFor = x })
            }
        }
        Row(Modifier.padding(start = 4.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(g.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("▶ ${hub.lastText(g)}", color = GREEN, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            Tap({ hub.toggleFav(g) }, shape = RoundedCornerShape(24.dp)) {
                Text(if (hub.isFav(g.pkg)) "★" else "☆", color = GOLD, fontSize = 26.sp)
            }
        }
    }
}

/* ---------- Roue en demi-cercle (tours complets, rotation animée) ---------- */
@Composable
fun WheelBody(hub: Hub, list: List<Game>) {
    val n = list.size
    val cur = hub.cur
    val curS = rememberUpdatedState(cur)
    val count = hub.wheelCount
    val half = (count - 1) / 2
    val fade = min(half, (n - 1) / 2)
    val span = 130f
    val step = span / (count - 1)
    val pos = remember { Animatable(cur.toFloat()) }
    var target by remember { mutableIntStateOf(cur) }
    var lastN by remember { mutableIntStateOf(n) }
    LaunchedEffect(cur, n) {
        if (lastN != n) {
            lastN = n; target = cur; pos.snapTo(cur.toFloat())
        } else {
            // chemin le plus court sur le cercle : la roue tourne vraiment jusqu'au jeu choisi
            val t = ((target % n) + n) % n
            var d = ((cur - t) % n + n) % n
            if (d > n / 2) d -= n
            target += d
            pos.animateTo(target.toFloat(), tween(min(900, 240 + 60 * abs(d)), easing = FastOutSlowInEasing))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(n) {
        var acc = 0f
        val th = 44.dp.toPx()
        detectHorizontalDragGestures(onDragEnd = { acc = 0f }, onDragCancel = { acc = 0f }) { _, dx ->
            acc += dx
            if (acc <= -th) { hub.select((curS.value + 1) % n); acc = 0f }
            else if (acc >= th) { hub.select((curS.value - 1 + n) % n); acc = 0f }
        }
    }) {
        val dn = LocalDensity.current.density
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val rW = (wPx / 2f - 52f * dn) / sin(Math.toRadians((span / 2f).toDouble())).toFloat()
        val r = min(rW, hPx)
        val chord = 2f * r * sin(Math.toRadians((step / 2f).toDouble())).toFloat()
        val itemPx = min(84f * dn, chord * 0.92f)
        val selPx = itemPx * 1.35f
        val cx = wPx / 2f
        val cy = 6f * dn + selPx / 2f + r
        val itemDp = (itemPx / dn).dp

        val center by remember { derivedStateOf { pos.value.roundToInt() } }
        val w = min(n, 2 * (half + 2) + 1)
        val start = center - w / 2
        for (k in start until start + w) {
            val i = ((k % n) + n) % n
            key(k) {
                WheelItem(list[i], k, k == center, pos, fade, step, r, cx, cy, itemPx, itemDp,
                    { if (i == hub.cur) hub.launchIndex(i) else hub.select(i) }, { hub.menuFor = list[i] })
            }
        }

        val shown = ((center % n) + n) % n
        val g = list[shown]
        val infoTop = ((6f * dn + selPx) / dn + 14f).dp
        Column(Modifier.align(Alignment.TopCenter).padding(top = infoTop).widthIn(max = 240.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(g.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
            Text(hub.lastText(g), color = GREEN, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Tap({ hub.launchIndex(shown) }, shape = RoundedCornerShape(26.dp), bg = Color(0x5522C55E)) {
                Text("▶  LANCER", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 28.dp))
            }
        }
    }
}

@Composable
fun WheelItem(g: Game, k: Int, isCenter: Boolean, pos: Animatable<Float, AnimationVector1D>, fade: Int, step: Float,
              r: Float, cx: Float, cy: Float, itemPx: Float, itemDp: Dp, onClick: () -> Unit, onLong: () -> Unit) {
    val shape = RoundedCornerShape(itemDp * 0.22f)
    Box(Modifier
        .offset {
            val th = Math.toRadians((-90f + (k - pos.value) * step).toDouble())
            IntOffset((cx + r * cos(th).toFloat() - itemPx / 2f).roundToInt(), (cy + r * sin(th).toFloat() - itemPx / 2f).roundToInt())
        }
        .graphicsLayer {
            val d = abs(k - pos.value)
            val s = 1f + 0.35f * (1f - min(d, 1f))
            scaleX = s; scaleY = s
            alpha = 1f - (d - fade).coerceIn(0f, 1f)
        }
        .size(itemDp).clip(shape).background(g.color)
        .combinedClickable(onClick = onClick, onLongClick = onLong)
        .then(if (isCenter) Modifier.border(3.dp, Color.White, shape) else Modifier)) {
        Image(g.cover ?: g.icon, g.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/* ---------- Wii : flèches ---------- */
@Composable
fun Arrow(glyph: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Tap(onClick, modifier.width(56.dp).fillMaxHeight(), RoundedCornerShape(12.dp)) {
        Text(glyph, color = WII_BLUE, fontSize = 36.sp)
    }
}

/* ---------- Wii : carrousel ---------- */
@Composable
fun WiiCarousel(hub: Hub, list: List<Game>) {
    val n = list.size
    val cur = hub.cur
    val curS = rememberUpdatedState(cur)
    val pos = remember { Animatable(cur.toFloat()) }
    LaunchedEffect(cur, n) {
        if (abs(pos.value - cur) > 5f) pos.snapTo(cur.toFloat())
        else pos.animateTo(cur.toFloat(), spring(dampingRatio = 0.8f, stiffness = 320f))
    }
    Box(Modifier.fillMaxSize().pointerInput(n) {
        var acc = 0f
        val th = 50.dp.toPx()
        detectHorizontalDragGestures(onDragEnd = { acc = 0f }, onDragCancel = { acc = 0f }) { _, dx ->
            acc += dx
            if (acc <= -th) { hub.select(min(curS.value + 1, n - 1)); acc = 0f }
            else if (acc >= th) { hub.select(max(curS.value - 1, 0)); acc = 0f }
        }
    }) {
        for (i in max(0, cur - 4)..min(n - 1, cur + 4)) key(list[i].pkg) { WiiCard(hub, list[i], i, pos, cur) }
        Arrow("◀", { hub.select(max(cur - 1, 0)) }, Modifier.align(Alignment.CenterStart))
        Arrow("▶", { hub.select(min(cur + 1, n - 1)) }, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
fun BoxScope.WiiCard(hub: Hub, g: Game, i: Int, pos: Animatable<Float, AnimationVector1D>, cur: Int) {
    val m = Modifier.align(Alignment.Center)
        .zIndex(10f - abs(i - cur))
        .offset {
            val d = i - pos.value
            val ad = abs(d)
            val dir = if (d < 0f) -1f else 1f
            IntOffset((dir * (min(ad, 1f) * 140f + max(ad - 1f, 0f) * 46f)).dp.roundToPx(), 0)
        }
        .graphicsLayer {
            val d = i - pos.value
            val ad = abs(d)
            rotationY = -d.coerceIn(-1f, 1f) * 55f
            val s = if (ad < 1f) 1.22f - .22f * ad else max(.55f, 1f - .1f * (ad - 1f))
            scaleX = s; scaleY = s
            cameraDistance = 14f * density
            alpha = (1f - max(ad - 3f, 0f)).coerceIn(0f, 1f)
        }
    Tile(g, 120.dp, 164.dp, i == cur, WII_BLUE, hub.isFav(g.pkg),
        { if (i == cur) hub.launchIndex(i) else hub.select(i) }, { hub.menuFor = g }, m)
}

/* ---------- Wii : grille paginée ---------- */
@Composable
fun WiiGrid(hub: Hub, list: List<Game>) {
    val n = list.size
    val cur = hub.cur
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tw = 84.dp
        val th = 104.dp
        val gap = 8.dp
        val cols = max(1, ((maxWidth - 128.dp) / (tw + gap)).toInt())
        val rows = max(1, min(4, (maxHeight / (th + gap)).toInt()))
        val per = cols * rows
        val pages = (n + per - 1) / per
        val page = cur / per
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Arrow("◀", { hub.select(max(page - 1, 0) * per) })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally) {
                for (r in 0 until rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (c in 0 until cols) {
                            val idx = page * per + r * cols + c
                            if (idx < n) Tile(list[idx], tw, th, idx == cur, WII_BLUE, hub.isFav(list[idx].pkg),
                                { hub.launchIndex(idx) }, { hub.menuFor = list[idx] })
                            else Spacer(Modifier.size(tw, th))
                        }
                    }
                }
            }
            Arrow("▶", { hub.select(min(page + 1, pages - 1) * per) })
        }
    }
}
