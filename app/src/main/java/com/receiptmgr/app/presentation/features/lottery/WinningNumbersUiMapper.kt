package com.receiptmgr.app.presentation.features.lottery

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 中獎號碼畫面 UI 模型映射器。
 * 於背景執行緒完成所有 UTC+8 時間戳轉換與末三碼拆字。
 */
object WinningNumbersUiMapper {

    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.US)

    private val SECONDARY_PRIZE_RULES = listOf(
        SecondaryPrizeRuleUiModel("二獎", "末 7 碼與頭獎相同", "NT$ 40,000"),
        SecondaryPrizeRuleUiModel("三獎", "末 6 碼與頭獎相同", "NT$ 10,000"),
        SecondaryPrizeRuleUiModel("四獎", "末 5 碼與頭獎相同", "NT$ 4,000"),
        SecondaryPrizeRuleUiModel("五獎", "末 4 碼與頭獎相同", "NT$ 1,000"),
        SecondaryPrizeRuleUiModel("六獎", "末 3 碼與頭獎相同", "NT$ 200")
    ).toImmutableList()

    fun map(
        sheet: WinningNumberSheet,
        nowSeconds: Long = System.currentTimeMillis() / 1000L
    ): WinningNumbersDetailUiModel {
        val claimStatusType = when {
            sheet.startTimestampSeconds > 0L && nowSeconds < sheet.startTimestampSeconds -> ClaimStatusBadgeType.UPCOMING
            sheet.endTimestampSeconds > 0L && nowSeconds > sheet.endTimestampSeconds -> ClaimStatusBadgeType.EXPIRED
            else -> ClaimStatusBadgeType.CLAIMING
        }
        val claimStatusText = when (claimStatusType) {
            ClaimStatusBadgeType.UPCOMING -> "尚未開放"
            ClaimStatusBadgeType.CLAIMING -> "期間內"
            ClaimStatusBadgeType.EXPIRED -> "已過期"
        }

        val claimDateRangeText = if (sheet.startTimestampSeconds > 0L && sheet.endTimestampSeconds > 0L) {
            "${formatTaipeiDate(sheet.startTimestampSeconds)} ~ ${formatTaipeiDate(sheet.endTimestampSeconds)}"
        } else {
            "依財政部公告"
        }

        val firstPrizesUi = sheet.firstPrizes.map { raw ->
            val clean = raw.trim()
            if (clean.length >= 8) {
                FirstPrizeNumberUiModel(
                    fullNumber = clean,
                    prefixFive = clean.dropLast(3),
                    tailThree = clean.takeLast(3)
                )
            } else {
                FirstPrizeNumberUiModel(
                    fullNumber = clean,
                    prefixFive = clean,
                    tailThree = ""
                )
            }
        }.toImmutableList()

        val remitsUi = sheet.remitSchedules
            .sortedBy { it.type }
            .map { rmt ->
                RemitScheduleUiModel(
                    batchTitle = rmt.batchTitle,
                    modifyDeadlineText = formatTaipeiDate(rmt.modifyAtSeconds),
                    transferDateText = formatTaipeiDate(rmt.transferAtSeconds)
                )
            }
            .toImmutableList()

        return WinningNumbersDetailUiModel(
            period = sheet.period,
            claimDateRangeText = claimDateRangeText,
            claimStatusText = claimStatusText,
            claimStatusType = claimStatusType,
            specialPrize = sheet.specialPrize,
            grandPrize = sheet.grandPrize,
            firstPrizes = firstPrizesUi,
            secondaryPrizeRules = SECONDARY_PRIZE_RULES,
            remitSchedules = remitsUi
        )
    }

    fun formatExpectedDrawDate(period: BillingPeriod): String {
        return "預計於 ${period.drawDateLocalDate.format(DATE_FORMATTER)} 開獎"
    }

    private fun formatTaipeiDate(epochSeconds: Long): String {
        if (epochSeconds <= 0L) return "--"
        return Instant.ofEpochSecond(epochSeconds)
            .atZone(BillingPeriod.TAIPEI_ZONE)
            .toLocalDate()
            .format(DATE_FORMATTER)
    }
}
