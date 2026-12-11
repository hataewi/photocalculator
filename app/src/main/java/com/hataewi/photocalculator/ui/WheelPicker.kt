package com.hataewi.photocalculator.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * Vertical wheel picker: the centred item is the active value, neighbours fade out.
 *
 * The drum only reports a selection when the *user* has dragged it and the fling
 * has settled. Programmatic scrolling - the computed drum spinning to a new value -
 * never looks like a selection, which keeps the locked/free state stable when the
 * exposure jumps around.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WheelPicker(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    animate: Boolean = false,
    onTouch: (() -> Unit)? = null,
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

    fun centreIndex(): Int {
        val offset = listState.firstVisibleItemScrollOffset
        return (listState.firstVisibleItemIndex + if (offset > itemHeightPx / 2f) 1 else 0)
            .coerceIn(0, labels.lastIndex)
    }

    val centred by remember { derivedStateOf { centreIndex() } }
    var dragging by remember { mutableStateOf(false) }
    var dragEnded by remember { mutableStateOf(0) }
    val latestIndex by rememberUpdatedState(index)

    // State -> wheel. Waits for any user gesture and fling to finish first.
    LaunchedEffect(index, animate) {
        if (centred == index) return@LaunchedEffect
        snapshotFlow { dragging || listState.isScrollInProgress }.first { !it }
        if (dragging || centred == index) return@LaunchedEffect
        if (animate) listState.animateScrollToItem(index) else listState.scrollToItem(index)
    }

    // A finished drag is the only source of user selections: wait for the snap
    // animation to settle, then report the item that ended up in the centre.
    LaunchedEffect(dragEnded) {
        if (dragEnded == 0) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }.first { !it }
        val target = centreIndex()
        if (target != latestIndex) onSelected(target)
    }

    Box(
        modifier = modifier
            .height(itemHeight * visibleItems)
            .pointerInput(labels.size) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    // A single touch is enough to fix a computed drum and free the
                    // least recently turned one; the drag then adjusts the value.
                    onTouch?.invoke()
                    dragging = true
                    var moved = false
                    var pressed = true
                    while (pressed) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.positionChange().y != 0f }) moved = true
                        pressed = event.changes.any { it.pressed }
                    }
                    dragging = false
                    if (moved) dragEnded++
                }
            },
    ) {
        LazyColumn(
            state = listState,
            flingBehavior = snapBehavior,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            contentPadding = PaddingValues(vertical = itemHeight * (visibleItems / 2)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            itemsIndexed(labels) { itemIndex, label ->
                val distance = abs(itemIndex - centred)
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
}
