package com.receiptmgr.app.domain.lottery

import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.lottery.PrizeMatchResult
import com.receiptmgr.app.domain.model.lottery.PrizeType
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet

/**
 * 統一發票一般獎本地端對獎引擎。
 *
 * 嚴格對應財政部官方 PrizeCheckUseCaseKt.matchPrize 演算法：
 * 1. 擷取發票號碼數字部分末 8 碼 (inv8)。
 * 2. 優先比對特別獎 (ss, 8 碼全同) 與特獎 (s, 8 碼全同)。
 * 3. 若未中特別/特獎，遍歷頭獎號碼 (t, 3 組) 從末 8 碼遞減至末 3 碼取最大相符長度：
 *    8 -> 頭獎, 7 -> 二獎, 6 -> 三獎, 5 -> 四獎, 4 -> 五獎, 3 -> 六獎。
 * 4. 不包含雲端發票專屬獎 (由財政部 UPI 後端判定)。
 */
object InvoicePrizeMatcher {

    private val TAIL_LENGTH_TO_PRIZE: Map<Int, PrizeType> = mapOf(
        8 to PrizeType.FIRST,
        7 to PrizeType.SECOND,
        6 to PrizeType.THIRD,
        5 to PrizeType.FOURTH,
        4 to PrizeType.FIFTH,
        3 to PrizeType.SIXTH
    )

    fun match(
        invoiceNumber: String,
        sheet: WinningNumberSheet,
        sellerName: String = "",
        invDate: String = ""
    ): PrizeMatchResult {
        val digits = invoiceNumber.filter(Char::isDigit)
        if (digits.length < 8) {
            return PrizeMatchResult(
                invoiceNumber = invoiceNumber,
                sellerName = sellerName,
                invDate = invDate,
                periodCode = sheet.periodCode,
                prizeType = null
            )
        }
        val inv8 = digits.takeLast(8)

        val special = sheet.specialPrize.trim()
        if (special.length == 8 && inv8 == special) {
            return PrizeMatchResult(
                invoiceNumber = invoiceNumber,
                sellerName = sellerName,
                invDate = invDate,
                periodCode = sheet.periodCode,
                prizeType = PrizeType.SPECIAL_GRAND,
                matchedRule = "8 碼全中 ($special)"
            )
        }

        val grand = sheet.grandPrize.trim()
        if (grand.length == 8 && inv8 == grand) {
            return PrizeMatchResult(
                invoiceNumber = invoiceNumber,
                sellerName = sellerName,
                invDate = invDate,
                periodCode = sheet.periodCode,
                prizeType = PrizeType.GRAND,
                matchedRule = "8 碼全中 ($grand)"
            )
        }

        var bestLength = 0
        var bestTarget = ""
        for (rawTarget in sheet.firstPrizes) {
            val target = rawTarget.trim()
            if (target.length < 8) continue
            for (length in 8 downTo 3) {
                if (inv8.takeLast(length) == target.takeLast(length) && length > bestLength) {
                    bestLength = length
                    bestTarget = target
                    break
                }
            }
        }

        val matchedPrize = TAIL_LENGTH_TO_PRIZE[bestLength]
        return if (matchedPrize != null) {
            PrizeMatchResult(
                invoiceNumber = invoiceNumber,
                sellerName = sellerName,
                invDate = invDate,
                periodCode = sheet.periodCode,
                prizeType = matchedPrize,
                matchedRule = "末 $bestLength 碼相符 ($bestTarget)"
            )
        } else {
            PrizeMatchResult(
                invoiceNumber = invoiceNumber,
                sellerName = sellerName,
                invDate = invDate,
                periodCode = sheet.periodCode,
                prizeType = null
            )
        }
    }

    fun matchAll(
        invoices: List<InvoiceHeader>,
        sheet: WinningNumberSheet
    ): List<PrizeMatchResult> {
        return invoices
            .map { invoice ->
                match(
                    invoiceNumber = invoice.invNum,
                    sheet = sheet,
                    sellerName = invoice.sellerName,
                    invDate = invoice.invDate
                )
            }
            .sortedWith(
                compareByDescending<PrizeMatchResult> { it.isMatched }
                    .thenByDescending { it.bonus }
                    .thenByDescending { it.invDate }
            )
    }
}
