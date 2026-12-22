package dev.queuepilot.bench.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.queuepilot.bench.shared.Catalog
import dev.queuepilot.bench.shared.Look
import dev.queuepilot.bench.shared.Probe

/** The focused title's name, facts, and backdrop. The old backdrop stays until the new one is ready. */
@Composable
fun Hero(catalog: Catalog, type: Type, shown: () -> Int) {
    val title = shown()
    Box(Modifier.fillMaxSize()) {
        Backdrop(Look.backdrop(title))
        Column(Modifier.padding(start = (Look.RAIL_WIDTH + Look.ROW_START).dp).width(560.dp)) {
            Line(catalog.titles[title], type.hero, Modifier.padding(top = 64.dp).height(44.dp))
            Line(catalog.metas[title], type.meta, Modifier.padding(top = 8.dp).height(22.dp))
        }
    }
}

@Composable
private fun BoxScope.Backdrop(path: String) {
    val picture = rememberPicture(path, Look.BACKDROP_WIDTH, Look.BACKDROP_HEIGHT, isKept = true)
    val across = remember { Brush.horizontalGradient(listOf(Palette.background, Palette.clear)) }
    val up = remember { Brush.verticalGradient(listOf(Palette.clear, Palette.background)) }
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .size(Look.BACKDROP_WIDTH.dp, Look.BACKDROP_HEIGHT.dp)
            .drawWithContent {
                drawContent()
                drawRect(across)
                drawRect(up)
            }
    ) {
        picture?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}

@Composable
fun Rail(catalog: Catalog, type: Type, probe: Probe) {
    Column(Modifier.width(Look.RAIL_WIDTH.dp).padding(start = 8.dp, top = 100.dp, end = 8.dp)) {
        catalog.rail.forEachIndexed { index, name -> RailItem("rail-$index", name, type, probe) }
    }
}

@Composable
private fun RailItem(id: String, name: String, type: Type, probe: Probe) {
    var isFocused by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(
        if (isFocused) Look.FOCUS_SCALE else 1f,
        tween(Look.FOCUS_MS),
        label = "scale"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(Look.RAIL_ITEM.dp)
            .onFocusChanged {
                if (it.isFocused && !isFocused) probe.focused(id)
                isFocused = it.isFocused
            }
            .clickable(interactionSource = null, indication = null) {}
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .drawWithContent {
                drawContent()
                if (isFocused) drawRing(id, probe)
            },
        contentAlignment = Alignment.Center
    ) {
        Line(name, type.rail)
    }
}
