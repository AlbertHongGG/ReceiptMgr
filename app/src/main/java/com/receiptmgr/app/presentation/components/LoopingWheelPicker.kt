package com.receiptmgr.app.presentation.components

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.presentation.theme.AppColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlin.math.abs

/**
 * 仿 iOS / EquityTracker 風格之無限循環滾輪選擇器（Pure Compose）。
 *
 * 特性：
 * 1. 頭尾無縫循環：上下滑動皆可無限接續（例如 23 下滑接 00、00 上滑接 23）。
 * 2. 置中吸附與 3D 透視微縮：依項目與視窗中心之距離動態縮放與淡出。
 * 3. 觸覺回饋：每切換一格觸發輕微刻度震動。
 */
@Composable
fun LoopingWheelPicker(
    items: List<String>,
    initialIndex: Int,
    onSelectedIndexChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 50.dp,
    visibleCount: Int = 5,
    selectedTextColor: Color = AppColors.textPrimaryLight,
    unselectedTextColor: Color = AppColors.textSecondaryLight
) {
    if (items.isEmpty()) return

    val itemCount = items.size
    val virtualCount = remember(itemCount) { itemCount * 1000 }
    val safeInitial = initialIndex.coerceIn(0, itemCount - 1)
    val startVirtualIndex = remember(itemCount, safeInitial) {
        val midBlock = (virtualCount / 2) - ((virtualCount / 2) % itemCount)
        midBlock + safeInitial
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startVirtualIndex)
    val flingBehavior = rememberSnapFlingBehavior(
        lazyListState = listState,
        snapPosition = SnapPosition.Center
    )
    val view = LocalView.current

    val centeredVirtualIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                startVirtualIndex
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                visibleItems.minByOrNull { item ->
                    abs((item.offset + item.size / 2) - viewportCenter)
                }?.index ?: startVirtualIndex
            }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { centeredVirtualIndex % itemCount }
            .distinctUntilChanged()
            .drop(1)
            .collect { realIndex ->
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onSelectedIndexChanged(realIndex)
            }
    }

    val totalHeight = itemHeight * visibleCount
    val halfPadding = itemHeight * ((visibleCount - 1) / 2)

    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        contentPadding = PaddingValues(vertical = halfPadding),
        modifier = modifier.height(totalHeight)
    ) {
        items(count = virtualCount, key = { it }) { virtualIndex ->
            val realIndex = virtualIndex % itemCount
            val isSelected = virtualIndex == centeredVirtualIndex
            val distanceFromCenter = abs(virtualIndex - centeredVirtualIndex).coerceAtMost(3)
            val scale = when (distanceFromCenter) {
                0 -> 1f
                1 -> 0.86f
                else -> 0.74f
            }
            val alpha = when (distanceFromCenter) {
                0 -> 1f
                1 -> 0.45f
                else -> 0.22f
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = items[realIndex],
                    fontSize = if (isSelected) 24.sp else 20.sp,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                    color = if (isSelected) selectedTextColor else unselectedTextColor,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}
