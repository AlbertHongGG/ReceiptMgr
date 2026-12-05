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
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.presentation.components.ImmersiveScaffold
import com.receiptmgr.app.presentation.components.NavigationBarsSafeSpacer
import com.receiptmgr.app.presentation.components.PeriodNavigationStrip
import com.receiptmgr.app.presentation.components.PremiumEmptyState
import com.receiptmgr.app.presentation.navigation.contract.LocalCupertinoNavigator
import com.receiptmgr.app.presentation.navigation.model.AppRoute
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
    val heroSpotShadow: Color,
    val heroAmbientShadow: Color,
    val heroShape: Shape,
    val cardShape: Shape,
    val pillShape: Shape,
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
            heroSpotShadow = if (isDark) Color.Black.copy(alpha = 0.40f) else Color.Black.copy(alpha = 0.08f),
            heroAmbientShadow = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.04f),
            heroShape = RoundedCornerShape(22.dp),
            cardShape = RoundedCornerShape(16.dp),
            pillShape = RoundedCornerShape(8.dp),
            skeletonShape = RoundedCornerShape(4.dp)
        )
    }
}

@Composable
fun WinningNumbersScreen(
    viewModel: WinningNumbersViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val navigator = LocalCupertinoNavigator.current
    val clipboardManager = LocalClipboardManager.current
    val isDark = isSystemInDarkTheme()
    val tokens = rememberWinningNumbersTokens(isDark = isDark)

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
                    PremiumEmptyState(
                        title = "本期尚未開獎",
                        description = contentState.expectedDrawDateText,
                        icon = Icons.Outlined.Schedule,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(bottom = 32.dp)
                    )
                }

                is WinningNumbersContentState.NoDataYet -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        PremiumEmptyState(
                            title = "尚無開獎資料",
                            description = "財政部尚未公告本期號碼或超過查詢年限",
                            icon = Icons.Outlined.ConfirmationNumber
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        ActionPillButton(
                            text = "重新查詢",
                            isDark = isDark,
                            onClick = { viewModel.refreshCurrentPeriod() }
                        )
                    }
                }

                is WinningNumbersContentState.SessionExpired -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        PremiumEmptyState(
                            title = "授權憑證已失效",
                            description = contentState.message,
                            icon = Icons.Outlined.Key
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        ActionPillButton(
                            text = "重新登入",
                            isDark = isDark,
                            onClick = { navigator.push(AppRoute.Login) }
                        )
                    }
                }

                is WinningNumbersContentState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        PremiumEmptyState(
                            title = "載入失敗",
                            description = contentState.message,
                            icon = Icons.Outlined.ConfirmationNumber
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        ActionPillButton(
                            text = "重試",
                            isDark = isDark,
                            onClick = { viewModel.refreshCurrentPeriod() }
                        )
                    }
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
                        // 1. 領獎期間與狀態 Hero 卡
                        ClaimStatusHeroCard(
                            detail = detail,
                            isRefreshing = uiState.isRefreshing,
                            tokens = tokens,
                            onRefresh = { viewModel.refreshCurrentPeriod() },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )

                        // 2. 開獎號碼主卡片
                        SectionTitleRow(
                            title = "開獎號碼",
                            trailing = "點擊號碼可複製",
                            tokens = tokens
                        )
                        WinningNumbersMainCard(
                            detail = detail,
                            tokens = tokens,
                            onCopyNumber = onCopyNumber,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // 3. 本期載具發票本地對獎摘要卡
                        SectionTitleRow(
                            title = "本期本地發票對獎",
                            trailing = "僅比對一般獎",
                            tokens = tokens
                        )
                        LocalPrizeCheckCard(
                            state = detail.localPrizeCheck,
                            tokens = tokens,
                            onOpenInvoice = { invNum, invDate ->
                                navigator.push(AppRoute.InvoiceDetail(invNum = invNum, invDate = invDate))
                            },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        // 4. 自動匯款排程
                        if (detail.remitSchedules.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            SectionTitleRow(
                                title = "自動匯款排程",
                                trailing = null,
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
private fun SectionTitleRow(
    title: String,
    trailing: String?,
    tokens: WinningNumbersTokens
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = tokens.textSecondary
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                fontSize = 12.sp,
                color = tokens.textSecondary
            )
        }
    }
}

@Composable
private fun ClaimStatusHeroCard(
    detail: WinningNumbersDetailUiModel,
    isRefreshing: Boolean,
    tokens: WinningNumbersTokens,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (badgeBg, badgeTextColor) = when (detail.claimStatusType) {
        ClaimStatusBadgeType.CLAIMING -> tokens.successBg to AppColors.success
        ClaimStatusBadgeType.UPCOMING -> tokens.warningBg to AppColors.warning
        ClaimStatusBadgeType.EXPIRED -> tokens.badgeBgColor to tokens.textSecondary
    }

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
            .border(width = 1.dp, color = tokens.borderColor, shape = tokens.heroShape)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "領獎期間",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = tokens.textSecondary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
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
                            color = badgeTextColor
                        )
                    }
                }

                IconButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    modifier = Modifier.size(32.dp)
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = tokens.textSecondary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "重新整理",
                            modifier = Modifier.size(18.dp),
                            tint = tokens.textSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = detail.claimDateRangeText,
                fontSize = 20.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = detail.sourceHintText,
                fontSize = 11.sp,
                color = tokens.textSecondary
            )
        }
    }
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
                spotColor = tokens.heroSpotShadow,
                ambientColor = tokens.heroAmbientShadow
            )
            .clip(tokens.cardShape)
            .background(tokens.surfaceColor)
            .border(width = 1.dp, color = tokens.borderColor, shape = tokens.cardShape)
    ) {
        // 特別獎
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

        // 特獎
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
                    Spacer(modifier = Modifier.height(6.dp))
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
            .clickable(enabled = number.isNotBlank(), onClick = onCopy)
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

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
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
            .clip(RoundedCornerShape(10.dp))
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
private fun LocalPrizeCheckCard(
    state: LocalPrizeCheckUiState,
    tokens: WinningNumbersTokens,
    onOpenInvoice: (invNum: String, invDate: String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 4.dp,
                shape = tokens.cardShape,
                spotColor = tokens.heroSpotShadow,
                ambientColor = tokens.heroAmbientShadow
            )
            .clip(tokens.cardShape)
            .background(tokens.surfaceColor)
            .border(width = 1.dp, color = tokens.borderColor, shape = tokens.cardShape)
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        when (state) {
            is LocalPrizeCheckUiState.NoLocalInvoices -> {
                Text(
                    text = "本地尚無本期發票紀錄",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "可先至「月分發票明細」同步本期發票後自動進行本地對獎",
                    fontSize = 12.sp,
                    color = tokens.textSecondary
                )
            }

            is LocalPrizeCheckUiState.NoneMatched -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(tokens.badgeBgColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Verified,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = tokens.textSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "已比對 ${state.checkedCount} 張本地發票",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = "本期一般獎尚未中獎",
                            fontSize = 12.sp,
                            color = tokens.textSecondary
                        )
                    }
                }
            }

            is LocalPrizeCheckUiState.Matched -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(tokens.successBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Verified,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = AppColors.success
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "恭喜中獎 ${state.matchedCount} 張",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = AppColors.success
                            )
                            Text(
                                text = "已比對 ${state.checkedCount} 張本地發票",
                                fontSize = 11.sp,
                                color = tokens.textSecondary
                            )
                        }
                    }

                    Text(
                        text = state.totalBonusText,
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.success
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(thickness = 1.dp, color = tokens.dividerColor)

                state.items.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = 1.dp, color = tokens.dividerColor)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenInvoice(item.invNum, item.invDate) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${item.formattedInvNum} • ${item.prizeName}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = "${item.sellerName} (${item.matchedRule})",
                                fontSize = 12.sp,
                                color = tokens.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = item.bonusText,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = AppColors.success
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = tokens.textSecondary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "* 雲端發票專屬獎（500 / 800 / 2,000 / 100 萬元）由財政部後端判定，本區僅比對一般獎號碼。",
            fontSize = 11.sp,
            color = tokens.textSecondary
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
                spotColor = tokens.heroSpotShadow,
                ambientColor = tokens.heroAmbientShadow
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
private fun ActionPillButton(
    text: String,
    isDark: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isDark) Color.White else AppColors.textPrimaryLight)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = if (isDark) Color.Black else Color.White
        )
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
        // Hero 占位
        Box(
            modifier = Modifier
                .padding(vertical = 10.dp)
                .fillMaxWidth()
                .clip(tokens.heroShape)
                .background(tokens.surfaceColor)
                .border(width = 1.dp, color = tokens.borderColor, shape = tokens.heroShape)
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Column {
                SkeletonBlock(72.dp, 14.dp, tokens.skeletonShape, tokens.skeletonPlaceholderColor, alphaProvider)
                Spacer(modifier = Modifier.height(10.dp))
                SkeletonBlock(196.dp, 24.dp, tokens.skeletonShape, tokens.skeletonPlaceholderColor, alphaProvider)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 號碼主卡片占位
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(tokens.cardShape)
                .background(tokens.surfaceColor)
                .border(width = 1.dp, color = tokens.borderColor, shape = tokens.cardShape)
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                repeat(4) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonBlock(84.dp, 14.dp, tokens.skeletonShape, tokens.skeletonPlaceholderColor, alphaProvider)
                        SkeletonBlock(180.dp, 28.dp, tokens.skeletonShape, tokens.skeletonPlaceholderColor, alphaProvider)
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
