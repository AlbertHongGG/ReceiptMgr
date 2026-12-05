package com.receiptmgr.app.presentation.features.lottery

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.presentation.components.ImmersiveScaffold
import com.receiptmgr.app.presentation.components.NavigationBarsSafeSpacer
import com.receiptmgr.app.presentation.components.PeriodNavigationStrip
import com.receiptmgr.app.presentation.notification.NotificationController
import com.receiptmgr.app.presentation.theme.AppColors

@Immutable
private data class WinningNumbersTokens(
    val textPrimary: Color,
    val textSecondary: Color,
    val surfaceColor: Color,
    val borderColor: Color,
    val dividerColor: Color,
    val badgeBgColor: Color,
    val tailHighlightBg: Color,
    val tailHighlightText: Color,
    val successBg: Color,
    val warningBg: Color,
    val skeletonPlaceholderColor: Color,
    val cardSpotShadow: Color,
    val cardAmbientShadow: Color,
    val cardShape: Shape,
    val pillShape: Shape,
    val numberRowShape: Shape,
    val skeletonShape: Shape
)

@Composable
private fun rememberWinningNumbersTokens(isDark: Boolean): WinningNumbersTokens {
    return remember(isDark) {
        WinningNumbersTokens(
            textPrimary = if (isDark) AppColors.textPrimaryDark else AppColors.textPrimaryLight,
            textSecondary = if (isDark) AppColors.textSecondaryDark else AppColors.textSecondaryLight,
            surfaceColor = if (isDark) AppColors.surfaceDark else Color.White,
            borderColor = if (isDark) AppColors.borderDark else AppColors.borderLight,
            dividerColor = if (isDark) AppColors.dividerDark else AppColors.divider,
            badgeBgColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f),
            tailHighlightBg = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFF334155).copy(alpha = 0.10f),
            tailHighlightText = if (isDark) Color.White else AppColors.textPrimaryLight,
            successBg = if (isDark) Color(0x2610B981) else Color(0x1A10B981),
            warningBg = if (isDark) Color(0x26F59E0B) else Color(0x1AF59E0B),
            skeletonPlaceholderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f),
            cardSpotShadow = if (isDark) Color.Black.copy(alpha = 0.40f) else Color.Black.copy(alpha = 0.08f),
            cardAmbientShadow = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.04f),
            cardShape = RoundedCornerShape(18.dp),
            pillShape = RoundedCornerShape(8.dp),
            numberRowShape = RoundedCornerShape(10.dp),
            skeletonShape = RoundedCornerShape(4.dp)
        )
    }
}

@Composable
fun WinningNumbersScreen(
    viewModel: WinningNumbersViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val clipboardManager = LocalClipboardManager.current
    val tokens = rememberWinningNumbersTokens(isDark = isSystemInDarkTheme())

    val onCopyNumber = remember(clipboardManager) {
        { label: String, number: String ->
            clipboardManager.setText(AnnotatedString(number))
            NotificationController.showSuccess("已複製$label：$number")
        }
    }

    ImmersiveScaffold {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(modifier = Modifier.height(12.dp))

            PeriodNavigationStrip(
                title = uiState.periodTitle,
                subtitle = uiState.periodSubtitle,
                canGoNext = uiState.canGoNext,
                onPrevious = { viewModel.selectPreviousPeriod() },
                onNext = { viewModel.selectNextPeriod() },
                textPrimary = tokens.textPrimary,
                textSecondary = tokens.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            when (val contentState = uiState.contentState) {
                is WinningNumbersContentState.Loading -> {
                    WinningNumbersLoadingBody(
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                is WinningNumbersContentState.NotDrawn -> {
                    WinningNumbersStatePlaceholder(
                        icon = Icons.Outlined.Schedule,
                        title = "本期尚未開獎",
                        subtitle = contentState.expectedDrawDateText,
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                is WinningNumbersContentState.NoDataYet -> {
                    WinningNumbersStatePlaceholder(
                        icon = Icons.Outlined.ConfirmationNumber,
                        title = "尚無開獎資料",
                        subtitle = "財政部尚未公告本期號碼或已超過查詢年限",
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                is WinningNumbersContentState.SessionExpired -> {
                    WinningNumbersStatePlaceholder(
                        icon = Icons.Outlined.Key,
                        title = "授權憑證已失效",
                        subtitle = contentState.message,
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                is WinningNumbersContentState.Error -> {
                    WinningNumbersStatePlaceholder(
                        icon = Icons.Outlined.ConfirmationNumber,
                        title = "無法取得開獎資料",
                        subtitle = contentState.message,
                        tokens = tokens,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                is WinningNumbersContentState.Content -> {
                    val detail = contentState.detail
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 16.dp)
                    ) {
                        // 1. 精簡單行領獎資訊條（不佔獨立大卡、不換行）
                        ClaimPeriodInlineStrip(
                            detail = detail,
                            tokens = tokens,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )

                        // 2. 開獎號碼主卡片（頁面核心視覺焦點）
                        SectionTitleRow(
                            title = "開獎號碼",
                            tokens = tokens
                        )
                        WinningNumbersMainCard(
                            detail = detail,
                            tokens = tokens,
                            onCopyNumber = onCopyNumber,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        // 3. 自動匯款排程
                        if (detail.remitSchedules.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            SectionTitleRow(
                                title = "自動匯款排程",
                                tokens = tokens
                            )
                            RemitScheduleCard(
                                schedules = detail.remitSchedules,
                                tokens = tokens,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }

                        NavigationBarsSafeSpacer()
                    }
                }
            }
        }
    }
}

@Composable
private fun WinningNumbersStatePlaceholder(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tokens: WinningNumbersTokens,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .padding(horizontal = 32.dp)
            .padding(bottom = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(tokens.badgeBgColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(30.dp),
                    tint = tokens.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary,
                textAlign = TextAlign.Center
            )

            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = tokens.textSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun ClaimPeriodInlineStrip(
    detail: WinningNumbersDetailUiModel,
    tokens: WinningNumbersTokens,
    modifier: Modifier = Modifier
) {
    val (badgeBg, badgeTextColor) = when (detail.claimStatusType) {
        ClaimStatusBadgeType.CLAIMING -> tokens.successBg to AppColors.success
        ClaimStatusBadgeType.UPCOMING -> tokens.warningBg to AppColors.warning
        ClaimStatusBadgeType.EXPIRED -> tokens.badgeBgColor to tokens.textSecondary
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surfaceColor)
            .border(width = 1.dp, color = tokens.borderColor, shape = RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .clip(tokens.pillShape)
                .background(badgeBg)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = detail.claimStatusText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = badgeTextColor,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.width(5.dp))

        Text(
            text = "${detail.claimDateRangeText}",
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = tokens.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SectionTitleRow(
    title: String,
    tokens: WinningNumbersTokens
) {
    Text(
        text = title,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = tokens.textSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)
    )
}

@Composable
private fun WinningNumbersMainCard(
    detail: WinningNumbersDetailUiModel,
    tokens: WinningNumbersTokens,
    onCopyNumber: (label: String, number: String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 6.dp,
                shape = tokens.cardShape,
                spotColor = tokens.cardSpotShadow,
                ambientColor = tokens.cardAmbientShadow
            )
            .clip(tokens.cardShape)
            .background(tokens.surfaceColor)
            .border(width = 1.dp, color = tokens.borderColor, shape = tokens.cardShape)
    ) {
        MajorPrizeRow(
            title = "特別獎",
            bonusText = "NT$ 10,000,000",
            ruleHint = "8 碼全同",
            number = detail.specialPrize,
            tokens = tokens,
            onCopy = { onCopyNumber("特別獎", detail.specialPrize) }
        )

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 18.dp),
            thickness = 1.dp,
            color = tokens.dividerColor
        )

        MajorPrizeRow(
            title = "特獎",
            bonusText = "NT$ 2,000,000",
            ruleHint = "8 碼全同",
            number = detail.grandPrize,
            tokens = tokens,
            onCopy = { onCopyNumber("特獎", detail.grandPrize) }
        )

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 18.dp),
            thickness = 1.dp,
            color = tokens.dividerColor
        )

        // 頭獎 3 組（前 5 碼 + 末 3 碼高亮）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "頭獎",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(tokens.pillShape)
                        .background(tokens.badgeBgColor)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "NT$ 200,000",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            detail.firstPrizes.forEachIndexed { index, item ->
                if (index > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                }
                FirstPrizeNumberRow(
                    item = item,
                    tokens = tokens,
                    onCopy = { onCopyNumber("頭獎", item.fullNumber) }
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 18.dp),
            thickness = 1.dp,
            color = tokens.dividerColor
        )

        // 二獎至六獎對獎規則表
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            detail.secondaryPrizeRules.forEach { rule ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = rule.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary,
                        modifier = Modifier.width(44.dp)
                    )
                    Text(
                        text = rule.ruleText,
                        fontSize = 12.sp,
                        color = tokens.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = rule.bonusText,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun MajorPrizeRow(
    title: String,
    bonusText: String,
    ruleHint: String,
    number: String,
    tokens: WinningNumbersTokens,
    onCopy: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = ruleHint,
                    fontSize = 11.sp,
                    color = tokens.textSecondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(tokens.pillShape)
                    .background(tokens.badgeBgColor)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = bonusText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 僅對數字列啟用點擊複製回饋，與頭獎數字列互動範圍一致
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(tokens.numberRowShape)
                .clickable(enabled = number.isNotBlank(), onClick = onCopy)
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = number.ifBlank { "--------" },
                fontSize = 26.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = tokens.textPrimary
            )
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = "複製$title",
                modifier = Modifier.size(16.dp),
                tint = tokens.textSecondary
            )
        }
    }
}

@Composable
private fun FirstPrizeNumberRow(
    item: FirstPrizeNumberUiModel,
    tokens: WinningNumbersTokens,
    onCopy: () -> Unit
) {
    val annotated = remember(item, tokens) {
        buildAnnotatedString {
            withStyle(
                SpanStyle(
                    color = tokens.textSecondary,
                    fontWeight = FontWeight.SemiBold
                )
            ) {
                append(item.prefixFive)
            }
            withStyle(
                SpanStyle(
                    color = tokens.tailHighlightText,
                    background = tokens.tailHighlightBg,
                    fontWeight = FontWeight.ExtraBold
                )
            ) {
                append(item.tailThree)
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(tokens.numberRowShape)
            .clickable(enabled = item.fullNumber.isNotBlank(), onClick = onCopy)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = annotated,
            fontSize = 22.sp,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 2.sp
        )
        Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = "複製頭獎號碼",
            modifier = Modifier.size(15.dp),
            tint = tokens.textSecondary
        )
    }
}

@Composable
private fun RemitScheduleCard(
    schedules: List<RemitScheduleUiModel>,
    tokens: WinningNumbersTokens,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 4.dp,
                shape = tokens.cardShape,
                spotColor = tokens.cardSpotShadow,
                ambientColor = tokens.cardAmbientShadow
            )
            .clip(tokens.cardShape)
            .background(tokens.surfaceColor)
            .border(width = 1.dp, color = tokens.borderColor, shape = tokens.cardShape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        schedules.forEachIndexed { index, schedule ->
            if (index > 0) {
                HorizontalDivider(thickness = 1.dp, color = tokens.dividerColor)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(tokens.badgeBgColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.EventAvailable,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = tokens.textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = schedule.batchTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "異動截止 ${schedule.modifyDeadlineText} • 預定入帳 ${schedule.transferDateText}",
                        fontSize = 12.sp,
                        color = tokens.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun WinningNumbersLoadingBody(
    tokens: WinningNumbersTokens,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "winningNumbersSkeletonPulse")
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

    Column(modifier = modifier.padding(horizontal = 16.dp)) {
        // 單行領獎資訊條占位
        Box(
            modifier = Modifier
                .padding(vertical = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(tokens.surfaceColor)
                .border(width = 1.dp, color = tokens.borderColor, shape = RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBlock(68.dp, 18.dp, tokens.pillShape, tokens.skeletonPlaceholderColor, alphaProvider)
                SkeletonBlock(160.dp, 14.dp, tokens.skeletonShape, tokens.skeletonPlaceholderColor, alphaProvider)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 號碼主卡片占位
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(tokens.cardShape)
                .background(tokens.surfaceColor)
                .border(width = 1.dp, color = tokens.borderColor, shape = tokens.cardShape)
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                repeat(3) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonBlock(
                            84.dp,
                            14.dp,
                            tokens.skeletonShape,
                            tokens.skeletonPlaceholderColor,
                            alphaProvider
                        )
                        SkeletonBlock(
                            180.dp,
                            28.dp,
                            tokens.skeletonShape,
                            tokens.skeletonPlaceholderColor,
                            alphaProvider
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SkeletonBlock(
    width: Dp,
    height: Dp,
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
