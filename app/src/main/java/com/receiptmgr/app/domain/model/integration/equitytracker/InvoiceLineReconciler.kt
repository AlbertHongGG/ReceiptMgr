package com.receiptmgr.app.domain.model.integration.equitytracker

import com.receiptmgr.app.domain.model.invoice.InvoiceLineItem
import java.util.Locale

/**
 * 台灣電子發票明細兩階段沖銷與折讓分攤引擎 (Pure Domain Service)。
 *
 * 1. Stage 1（同名優先沖銷）：處理 POS 作廢／全額折抵（如 `+98` 與 `-98` 同品項互抵移除）與同名部分折抵。
 * 2. Stage 2（通用折讓最大餘數法）：將剩餘全單折價券／環保杯等負數折讓按正數品項金額比例扣減，
 *    保留原本 0 元贈品，並保證輸出品項金額皆 >= 0。
 */
object InvoiceLineReconciler {

    fun reconcile(
        items: List<InvoiceLineItem>,
        fallbackTitle: String,
        invoiceTotalAmount: Int
    ): List<EquityTrackerReceiptItemDto> {
        if (items.isEmpty()) {
            return listOf(
                EquityTrackerReceiptItemDto(
                    name = fallbackTitle,
                    amount = invoiceTotalAmount.coerceAtLeast(0).toString(),
                    quantity = 1
                )
            )
        }

        val working = items.map { item ->
            WorkingLine(
                name = item.description.trim().ifBlank { "一般品項" },
                quantity = EquityTrackerPayloadMapper.parseQuantity(item.quantity),
                amount = item.amount,
                originallyZero = item.amount == 0
            )
        }.toMutableList()

        val negatives = working.filter { it.amount < 0 }.toMutableList()
        val positivesAndZeros = working.filter { it.amount >= 0 }.toMutableList()

        // Stage 1: 同品名優先沖銷
        val leftoverNegatives = mutableListOf<WorkingLine>()
        for (neg in negatives) {
            var remainingAbs = -neg.amount
            val negKey = neg.normalizedName

            // 1a. 優先尋找金額與品名完全相符者（同數量更佳）雙邊抵銷移除
            val exactIndex = positivesAndZeros.indexOfFirst { pos ->
                pos.amount == remainingAbs && pos.normalizedName == negKey && pos.quantity == neg.quantity
            }.takeIf { it >= 0 } ?: positivesAndZeros.indexOfFirst { pos ->
                pos.amount == remainingAbs && pos.normalizedName == negKey
            }

            if (exactIndex >= 0) {
                positivesAndZeros.removeAt(exactIndex)
                continue
            }

            // 1b. 部分或跨列同名扣減
            val iterator = positivesAndZeros.listIterator()
            while (iterator.hasNext() && remainingAbs > 0) {
                val pos = iterator.next()
                if (pos.amount > 0 && pos.normalizedName == negKey) {
                    if (pos.amount <= remainingAbs) {
                        remainingAbs -= pos.amount
                        iterator.remove()
                    } else {
                        pos.amount -= remainingAbs
                        remainingAbs = 0
                    }
                }
            }

            if (remainingAbs > 0) {
                leftoverNegatives.add(neg.copy(amount = -remainingAbs))
            }
        }

        // Stage 2: 通用折讓最大餘數法分攤至其餘正數品項
        val totalDiscount = leftoverNegatives.sumOf { -it.amount }
        if (totalDiscount > 0) {
            val positiveIndices = positivesAndZeros.indices.filter { positivesAndZeros[it].amount > 0 }
            val positiveSum = positiveIndices.sumOf { positivesAndZeros[it].amount.toLong() }

            if (positiveSum <= totalDiscount) {
                for (idx in positiveIndices) {
                    positivesAndZeros[idx].amount = 0
                }
            } else {
                val shares = allocateDiscountLargestRemainder(
                    positiveAmounts = positiveIndices.map { positivesAndZeros[it].amount },
                    totalDiscount = totalDiscount
                )
                positiveIndices.forEachIndexed { orderIdx, listIdx ->
                    positivesAndZeros[listIdx].amount -= shares[orderIdx]
                }
            }
        }

        if (positivesAndZeros.isEmpty()) {
            return listOf(
                EquityTrackerReceiptItemDto(
                    name = fallbackTitle,
                    amount = invoiceTotalAmount.coerceAtLeast(0).toString(),
                    quantity = 1
                )
            )
        }

        return positivesAndZeros.map { line ->
            EquityTrackerReceiptItemDto(
                name = line.name,
                amount = line.amount.coerceAtLeast(0).toString(),
                quantity = line.quantity
            )
        }
    }

    private fun allocateDiscountLargestRemainder(
        positiveAmounts: List<Int>,
        totalDiscount: Int
    ): IntArray {
        val sum = positiveAmounts.sumOf { it.toLong() }
        val baseShares = IntArray(positiveAmounts.size)
        val remainders = ArrayList<Pair<Int, Long>>(positiveAmounts.size)

        var distributed = 0
        for (i in positiveAmounts.indices) {
            val numerator = positiveAmounts[i].toLong() * totalDiscount.toLong()
            val floorVal = (numerator / sum).toInt()
            val rem = numerator % sum
            baseShares[i] = floorVal
            distributed += floorVal
            remainders.add(i to rem)
        }

        val left = totalDiscount - distributed
        if (left > 0) {
            remainders.sortWith(compareByDescending<Pair<Int, Long>> { it.second }.thenBy { it.first })
            for (k in 0 until left) {
                val targetIdx = remainders[k % remainders.size].first
                baseShares[targetIdx] += 1
            }
        }
        return baseShares
    }

    private data class WorkingLine(
        val name: String,
        val quantity: Int,
        var amount: Int,
        val originallyZero: Boolean
    ) {
        val normalizedName: String
            get() = name.trim().lowercase(Locale.US)
    }
}
