package dev.queuepilot.bench.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.queuepilot.bench.shared.Catalog
import dev.queuepilot.bench.shared.Look
import dev.queuepilot.bench.shared.Probe

/** The focused card always rests [place] dp from the start of its list. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun rememberPinned(place: Int): BringIntoViewSpec {
    val pixels = with(LocalDensity.current) { place.dp.toPx() }
    return remember(pixels) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                offset - pixels
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(catalog: Catalog, probe: Probe) {
    val context = LocalContext.current
    val type = remember { Type(context) }
    var shown by remember { mutableIntStateOf(Look.title(0, 0)) }
    val first = remember { FocusRequester() }
    val horizontal = rememberPinned(Look.ROW_START)
    val vertical = rememberPinned(Look.ROW_LABEL + Look.ROW_TOP)
    // A row that is prepared ahead also prepares the cards that it will show. A LazyLayoutCacheWindow
    // of three rows was tried instead: held Down then moved focus back and forth between rows.
    val rows = rememberLazyListState(
        prefetchStrategy = remember { LazyListPrefetchStrategy(nestedPrefetchItemCount = 6) }
    )
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        Hero(catalog, type) { shown }
        CompositionLocalProvider(LocalBringIntoViewSpec provides vertical) {
            LazyColumn(
                modifier = Modifier
                    .padding(start = Look.RAIL_WIDTH.dp, top = Look.HERO_HEIGHT.dp)
                    .fillMaxSize(),
                state = rows,
                contentPadding = PaddingValues(bottom = Look.ROWS_END.dp)
            ) {
                items(count = Look.ROWS, key = { it }, contentType = { 0 }) { row ->
                    CompositionLocalProvider(LocalBringIntoViewSpec provides horizontal) {
                        PosterRow(
                            row = row,
                            catalog = catalog,
                            type = type,
                            probe = probe,
                            first = if (row == 0) first else null,
                            onFocus = { shown = it }
                        )
                    }
                }
            }
        }
        Rail(catalog, type, probe)
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

@Composable
private fun PosterRow(
    row: Int,
    catalog: Catalog,
    type: Type,
    probe: Probe,
    first: FocusRequester?,
    onFocus: (Int) -> Unit
) {
    Column(Modifier.fillMaxWidth().height(Look.ROW_HEIGHT.dp)) {
        Line(
            catalog.rows[row],
            type.row,
            Modifier.height(Look.ROW_LABEL.dp).padding(start = Look.ROW_START.dp)
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = Look.ROW_START.dp,
                top = Look.ROW_TOP.dp,
                end = Look.ROW_END.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(Look.CARD_GAP.dp)
        ) {
            items(count = Look.COLUMNS, key = { it }, contentType = { 0 }) { column ->
                Card(
                    row = row,
                    column = column,
                    catalog = catalog,
                    type = type,
                    probe = probe,
                    requester = if (column == 0) first else null,
                    onFocus = onFocus
                )
            }
        }
    }
}
