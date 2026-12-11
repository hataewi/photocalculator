package com.hataewi.photocalculator.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import kotlin.math.abs

/**
 * Vertical wheel picker: the centred item is the active value, neighbours fade out.
 * Scrolling snaps to whole items, and external value changes scroll the wheel
 * unless the user is dragging it at that moment.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WheelPicker(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 38.dp,
    visibleItems: Int = 5,
    selectedColor: Color = Color.White,
    idleColor: Color = Color(0xFF8A8A8E),
) {
    if (labels.isEmpty()) return
    val index = selectedIndex.coerceIn(0, labels.lastIndex)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = index)
    val snapBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val itemHeightPx = with(LocalDensity.current) { itemHeight.toPx() }

    val centredIndex by remember {
        derivedStateOf {
            val offset = listState.firstVisibleItemScrollOffset
            (listState.firstVisibleItemIndex + if (offset > itemHeightPx / 2f) 1 else 0)
                .coerceIn(0, labels.lastIndex)
        }
    }

    // Wheel -> state. The first emission is skipped: a restored scroll position
    // (configuration change) must not pin a parameter before the wheel has been
    // aligned with the current exposure state. Programmatic scrolls are skipped
    // too, otherwise every meter update would look like a user selection.
    var settled by remember { mutableStateOf(false) }
    var lastProgrammaticScroll by remember { mutableStateOf(0L) }
    LaunchedEffect(centredIndex) {
        if (!settled) {
            settled = true
            return@LaunchedEffect
        }
        if (System.currentTimeMillis() - lastProgrammaticScroll < PROGRAMMATIC_WINDOW_MS) {
            return@LaunchedEffect
        }
        if (centredIndex != index) onSelected(centredIndex)
    }

    // State -> wheel, but never while the user is scrolling.
    LaunchedEffect(index) {
        if (!listState.isScrollInProgress && centredIndex != index) {
            lastProgrammaticScroll = System.currentTimeMillis()
            listState.scrollToItem(index)
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = snapBehavior,
        modifier = modifier.height(itemHeight * visibleItems),
        contentPadding = PaddingValues(vertical = itemHeight * (visibleItems / 2)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(labels) { itemIndex, label ->
            val distance = abs(itemIndex - centredIndex)
            val selected = distance == 0
            Box(
                modifier = Modifier.height(itemHeight),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) selectedColor else idleColor.copy(
                        alpha = (1f - distance * 0.22f).coerceIn(0.12f, 0.8f),
                    ),
                    fontSize = if (selected) 23.sp else 16.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

/** How long after a programmatic scroll a wheel ignores its own position changes. */
private const val PROGRAMMATIC_WINDOW_MS = 350L
