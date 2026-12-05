package com.receiptmgr.app.presentation.features.invoice.list

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.presentation.components.ImmersiveScaffold
import com.receiptmgr.app.presentation.components.NavigationBarsSafeSpacer
import com.receiptmgr.app.presentation.components.PremiumEmptyState
import com.receiptmgr.app.presentation.navigation.contract.LocalCupertinoNavigator
import com.receiptmgr.app.presentation.navigation.model.AppRoute
import com.receiptmgr.app.presentation.theme.AppColors

@Immutable
private data class InvoiceListTokens(
    val textPrimary: Color,
    val textSecondary: Color,
    val surfaceColor: Color,
    val borderColor: Color,
    val badgeBgColor: Color,
    val exportedTagBg: Color,
    val unexportedTagBg: Color,
    val skeletonPlaceholderColor: Color,
    val heroSpotShadow: Color,
    val heroAmbientShadow: Color,
    val heroShape: Shape,
    val cardShape: Shape,
    val countBadgeShape: Shape,
    val tagShape: Shape,
    val skeletonLineShape: Shape
)

@Composable
private fun rememberInvoiceListTokens(isDark: Boolean): InvoiceListTokens {
    return remember(isDark) {
        InvoiceListTokens(
            textPrimary = if (isDark) AppColors.textPrimaryDark else AppColors.textPrimaryLight,
            textSecondary = if (isDark) AppColors.textSecondaryDark else AppColors.textSecondaryLight,
            surfaceColor = if (isDark) AppColors.surfaceDark else Color.White,
            borderColor = if (isDark) AppColors.borderDark else AppColors.borderLight,
            badgeBgColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f),
            exportedTagBg = if (isDark) Color(0x2610B981) else Color(0x1A10B981),
            unexportedTagBg = if (isDark) Color(0x14FFFFFF) else Color(0x0A000000),
            skeletonPlaceholderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f),
            heroSpotShadow = if (isDark) Color.Black.copy(alpha = 0.40f) else Color.Black.copy(alpha = 0.08f),
            heroAmbientShadow = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.04f),
            heroShape = RoundedCornerShape(22.dp),
            cardShape = RoundedCornerShape(16.dp),
            countBadgeShape = RoundedCornerShape(8.dp),
            tagShape = RoundedCornerShape(6.dp),
            skeletonLineShape = RoundedCornerShape(4.dp)
        )
    }
}

@Composable
fun InvoiceListScreen(
    viewModel: InvoiceListViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val navigator = LocalCupertinoNavigator.current
    val tokens = rememberInvoiceListTokens(isDark = isSystemInDarkTheme())

    val onNavigateToDetail = remember(navigator) {
        { invNum: String, invDate: String ->
            navigator.push(AppRoute.InvoiceDetail(invNum = invNum, invDate = invDate))
        }
    }
    val onExportInvoice = remember(viewModel) {
        { invNum: String ->
            viewModel.exportInvoice(invNum)
        }
    }
    val onPreviousPeriod = remember(viewModel) { { viewModel.selectPreviousPeriod() } }
    val onNextPeriod = remember(viewModel) { { viewModel.selectNextPeriod() } }

    ImmersiveScaffold {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // 區域 1: 輕量沉浸期別選取帶
            PeriodNavigationStrip(
                title = uiState.periodTitle,
                dateRange = uiState.periodDateRange,
                canGoNext = uiState.canGoNext,
                tokens = tokens,
                onPrevious = onPreviousPeriod,
                onNext = onNextPeriod,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            // 區域 2~4: 依互斥狀態分派，確保 Loading 動畫在載入完成後完全卸載
            when (val contentState = uiState.contentState) {
                is InvoiceListContentState.Loading -> {
                    InvoiceListLoadingBody(
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                is InvoiceListContentState.Outdated -> {
                    ExpenseHeroDashboard(
                        totalAmountText = "NT$ 0",
                        invoiceCountText = "共 0 筆發票",
                        tokens = tokens,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                    InvoiceListSectionHeader(
                        countText = null,
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)
                    )
                    PremiumEmptyState(
                        title = "超出查詢期限",
                        description = "官方僅提供近 6 個月發票",
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(bottom = 32.dp)
                    )
                }

                is InvoiceListContentState.Error -> {
                    ExpenseHeroDashboard(
                        totalAmountText = "NT$ 0",
                        invoiceCountText = "共 0 筆發票",
                        tokens = tokens,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                    InvoiceListSectionHeader(
                        countText = null,
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)
                    )
                    PremiumEmptyState(
                        title = "載入失敗",
                        description = contentState.message,
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(bottom = 32.dp)
                    )
                }

                is InvoiceListContentState.Empty -> {
                    ExpenseHeroDashboard(
                        totalAmountText = "NT$ 0",
                        invoiceCountText = "共 0 筆發票",
                        tokens = tokens,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                    InvoiceListSectionHeader(
                        countText = "共 0 筆",
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)
                    )
                    PremiumEmptyState(
                        title = "無發票紀錄",
                        description = "本期尚無消費發票",
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(bottom = 32.dp)
                    )
                }

                is InvoiceListContentState.Content -> {
                    val summary = contentState.summary
                    val listState = rememberSaveable(
                        summary.period.rocPeriodCode,
                        saver = LazyListState.Saver
                    ) {
                        LazyListState()
                    }

                    ExpenseHeroDashboard(
                        totalAmountText = summary.totalAmountText,
                        invoiceCountText = summary.invoiceCountText,
                        tokens = tokens,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )

                    InvoiceListSectionHeader(
                        countText = summary.sectionCountText,
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)
                    )

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(
                            items = summary.items,
                            key = { it.invNum },
                            contentType = { "invoice_card" }
                        ) { item ->
                            InvoiceListItemCard(
                                item = item,
                                tokens = tokens,
                                onClick = onNavigateToDetail,
                                onExport = onExportInvoice,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }

                        item(
                            key = "nav_safe_spacer",
                            contentType = "spacer"
                        ) {
                            NavigationBarsSafeSpacer()
                        }
                    }
                }
            }
        }
    }
}

/**
 * 參考 Yoyu SkeletonPulseClock 的同步呼吸 Loading 容器：
 * 僅在 Loading 狀態時掛載 single InfiniteTransition，確保全畫面骨架 100% 同步呼吸，
 * 載入完成後即徹底從 Composition 樹卸載，正常滑動時零動畫空轉。
 */
@Composable
private fun InvoiceListLoadingBody(
    tokens: InvoiceListTokens,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "invoiceListSkeletonPulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeletonAlpha"
    )
    val alphaProvider = remember { { pulseAlpha } }

    Column(modifier = modifier) {
        // Hero Dashboard 同步呼吸占位
        Box(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .fillMaxWidth()
                .shadow(
                    elevation = 8.dp,
                    shape = tokens.heroShape,
                    spotColor = tokens.heroSpotShadow,
                    ambientColor = tokens.heroAmbientShadow
                )
                .clip(tokens.heroShape)
                .background(tokens.surfaceColor)
                .border(width = 1.dp, color = tokens.borderColor, shape = tokens.heroShape)
                .padding(horizontal = 22.dp, vertical = 20.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "本期累積消費",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.textSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SkeletonPulseBlock(
                        width = 148.dp,
                        height = 32.dp,
                        shape = tokens.skeletonLineShape,
                        color = tokens.skeletonPlaceholderColor,
                        alphaProvider = alphaProvider
                    )
                    SkeletonPulseBlock(
                        width = 84.dp,
                        height = 24.dp,
                        shape = tokens.countBadgeShape,
                        color = tokens.skeletonPlaceholderColor,
                        alphaProvider = alphaProvider
                    )
                }
            }
        }

        // Section Header 同步呼吸占位
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "消費紀錄",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.textSecondary
            )
            SkeletonPulseBlock(
                width = 48.dp,
                height = 13.dp,
                shape = tokens.skeletonLineShape,
                color = tokens.skeletonPlaceholderColor,
                alphaProvider = alphaProvider
            )
        }

        // 卡片清單同步呼吸骨架
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            repeat(6) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .clip(tokens.cardShape)
                        .background(tokens.surfaceColor)
                        .border(width = 1.dp, color = tokens.borderColor, shape = tokens.cardShape)
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SkeletonPulseBlock(
                                width = 140.dp,
                                height = 12.dp,
                                shape = tokens.skeletonLineShape,
                                color = tokens.skeletonPlaceholderColor,
                                alphaProvider = alphaProvider
                            )
                            SkeletonPulseBlock(
                                width = 46.dp,
                                height = 16.dp,
                                shape = tokens.tagShape,
                                color = tokens.skeletonPlaceholderColor,
                                alphaProvider = alphaProvider
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SkeletonPulseBlock(
                                width = 180.dp,
                                height = 16.dp,
                                shape = tokens.skeletonLineShape,
                                color = tokens.skeletonPlaceholderColor,
                                alphaProvider = alphaProvider
                            )
                            SkeletonPulseBlock(
                                width = 52.dp,
                                height = 18.dp,
                                shape = tokens.skeletonLineShape,
                                color = tokens.skeletonPlaceholderColor,
                                alphaProvider = alphaProvider
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkeletonPulseBlock(
    width: androidx.compose.ui.unit.Dp,
    height: androidx.compose.ui.unit.Dp,
    shape: Shape,
    color: Color,
    alphaProvider: () -> Float
) {
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .graphicsLayer { alpha = alphaProvider() }
            .clip(shape)
            .background(color)
    )
}

@Composable
private fun PeriodNavigationStrip(
    title: String,
    dateRange: String,
    canGoNext: Boolean,
    tokens: InvoiceListTokens,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        IconButton(
            onClick = onPrevious,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "上一期別",
                modifier = Modifier.size(24.dp),
                tint = tokens.textSecondary
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = dateRange,
                fontSize = 12.sp,
                color = tokens.textSecondary
            )
        }

        IconButton(
            onClick = onNext,
            enabled = canGoNext,
            modifier = Modifier
                .size(44.dp)
                .alpha(if (canGoNext) 1f else 0.25f)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "下一期別",
                modifier = Modifier.size(24.dp),
                tint = tokens.textSecondary
            )
        }
    }
}

@Composable
private fun ExpenseHeroDashboard(
    totalAmountText: String,
    invoiceCountText: String,
    tokens: InvoiceListTokens,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 8.dp,
                shape = tokens.heroShape,
                spotColor = tokens.heroSpotShadow,
                ambientColor = tokens.heroAmbientShadow
            )
            .clip(tokens.heroShape)
            .background(tokens.surfaceColor)
            .border(
                width = 1.dp,
                color = tokens.borderColor,
                shape = tokens.heroShape
            )
            .padding(horizontal = 22.dp, vertical = 20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "本期累積消費",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = tokens.textSecondary
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = totalAmountText,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = tokens.textPrimary
                )

                Box(
                    modifier = Modifier
                        .clip(tokens.countBadgeShape)
                        .background(tokens.badgeBgColor)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = invoiceCountText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun InvoiceListSectionHeader(
    countText: String?,
    tokens: InvoiceListTokens,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "消費紀錄",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = tokens.textSecondary
        )

        if (countText != null) {
            Text(
                text = countText,
                fontSize = 12.sp,
                color = tokens.textSecondary
            )
        }
    }
}

@Composable
private fun ExportStatusTag(
    isExported: Boolean,
    tokens: InvoiceListTokens,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isExported) tokens.exportedTagBg else tokens.unexportedTagBg
    val contentColor = if (isExported) AppColors.success else tokens.textSecondary

    Row(
        modifier = modifier
            .clip(tokens.tagShape)
            .background(bgColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(contentColor)
        )
        Text(
            text = if (isExported) "已傳送" else "未傳送",
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor
        )
    }
}

@Composable
private fun InvoiceListItemCard(
    item: InvoiceListItemUiModel,
    tokens: InvoiceListTokens,
    onClick: (invNum: String, invDate: String) -> Unit,
    onExport: (invNum: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cardClick = remember(item.invNum, item.invDate, onClick) {
        { onClick(item.invNum, item.invDate) }
    }
    val exportClick = remember(item.invNum, onExport) {
        { onExport(item.invNum) }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(tokens.cardShape)
            .background(tokens.surfaceColor)
            .border(
                width = 1.dp,
                color = tokens.borderColor,
                shape = tokens.cardShape
            )
            .clickable(onClick = cardClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = item.formattedInvNum,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = tokens.textSecondary
                    )

                    Text(
                        text = "·",
                        fontSize = 12.sp,
                        color = tokens.textSecondary
                    )

                    Text(
                        text = item.invDate,
                        fontSize = 12.sp,
                        color = tokens.textSecondary
                    )

                    Box(
                        modifier = Modifier
                            .requiredSize(24.dp)
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClick = exportClick
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = item.exportContentDescription,
                            modifier = Modifier.size(13.dp),
                            tint = if (item.isExported) AppColors.success else tokens.textSecondary
                        )
                    }
                }

                ExportStatusTag(
                    isExported = item.isExported,
                    tokens = tokens
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.sellerDisplayName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary,
                    lineHeight = 20.sp,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(14.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.formattedAmount,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )

                    Spacer(modifier = Modifier.width(4.dp))

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "查看明細",
                        modifier = Modifier.size(18.dp),
                        tint = tokens.textSecondary
                    )
                }
            }
        }
    }
}
