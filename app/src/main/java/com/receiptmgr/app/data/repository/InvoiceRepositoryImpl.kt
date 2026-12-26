package com.receiptmgr.app.data.repository

import com.receiptmgr.app.data.network.UpiInvoiceApiClient
import com.receiptmgr.app.data.network.dto.UpiInvoiceHeaderReqDto
import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.data.sync.InvoiceDetailSyncEngine
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import com.receiptmgr.app.domain.model.invoice.UpiProtocolException
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.domain.repository.InvoiceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 多載具發票帳務倉儲實作 (InvoiceRepositoryImpl)。
 *
 * 核心保證：
 * 1. 快取以 (accountId, period) 與 (accountId, invNum, invDate) 嚴格隔離，切換帳號絕不串資料。
 * 2. 雲端抓取表頭成功後，依 accountId 寫入本地 SQLite 並啟動該帳號之背景明細自動同步。
 * 3. 離線無損回退：斷網或異常時僅回退該帳號之本地 SQLite 存檔。
 * 4. 收到 SessionUnavailable 時僅標記該帳號憑證失效，不影響其他帳號。
 */
class InvoiceRepositoryImpl(
    private val upiApiClient: UpiInvoiceApiClient,
    private val accountRepository: AccountRepository,
    private val localDataSource: InvoiceLocalDataSource,
    private val syncEngine: InvoiceDetailSyncEngine
) : InvoiceRepository {

    private data class HeaderCacheKey(
        val accountId: AccountId,
        val period: BillingPeriod
    )

    private data class DetailCacheKey(
        val accountId: AccountId,
        val invNum: String,
        val invDate: String
    )

    private val headerCache = ConcurrentHashMap<HeaderCacheKey, PeriodInvoiceSummary>()
    private val detailCache = ConcurrentHashMap<DetailCacheKey, InvoiceDetail>()

    override suspend fun getInvoiceHeaders(
        accountId: AccountId,
        period: BillingPeriod,
        forceRefresh: Boolean
    ): Result<PeriodInvoiceSummary> = withContext(Dispatchers.IO) {
        val cacheKey = HeaderCacheKey(accountId, period)
        if (!forceRefresh) {
            headerCache[cacheKey]?.let {
                return@withContext Result.success(it)
            }
        }

        if (!period.isWithinMofQueryWindow()) {
            val localInvoices = localDataSource.getInvoicesByPeriod(accountId, period)
            val summary = PeriodInvoiceSummary.fromInvoices(period, localInvoices)
            headerCache[cacheKey] = summary
            return@withContext Result.success(summary)
        }

        val account = accountRepository.getAccount(accountId)
        if (account == null || !account.isSessionValid) {
            val localInvoices = localDataSource.getInvoicesByPeriod(accountId, period)
            if (localInvoices.isNotEmpty()) {
                val summary = PeriodInvoiceSummary.fromInvoices(period, localInvoices)
                headerCache[cacheKey] = summary
                return@withContext Result.success(summary)
            }
            val label = account?.displayName ?: accountId.value
            return@withContext Result.failure(
                UpiProtocolException.SessionUnavailable("載具「$label」憑證已失效，請重新登入")
            )
        }

        val session = account.credentials
        val reqDto = UpiInvoiceHeaderReqDto(
            cardNo = session.barcode,
            startDate = period.apiStartDate,
            endDate = period.getApiEndDate(),
            onlyWinningInv = "A",
            page = 1
        )

        upiApiClient.queryHeaders(reqDto, session).fold(
            onSuccess = { rawInvoices ->
                val sortedInvoices = rawInvoices.sortedWith(
                    compareByDescending<InvoiceHeader> { it.invDate }
                        .thenByDescending { it.invoiceTime }
                        .thenByDescending { it.invNum }
                )

                localDataSource.upsertInvoices(accountId, period, sortedInvoices)
                syncEngine.scheduleBackgroundSync(accountId, period)

                val summary = PeriodInvoiceSummary.fromInvoices(period, sortedInvoices)
                headerCache[cacheKey] = summary
                Result.success(summary)
            },
            onFailure = { error ->
                if (error is UpiProtocolException.SessionUnavailable) {
                    accountRepository.markSessionInvalidated(accountId)
                }

                val localInvoices = localDataSource.getInvoicesByPeriod(accountId, period)
                if (localInvoices.isNotEmpty()) {
                    val summary = PeriodInvoiceSummary.fromInvoices(period, localInvoices)
                    headerCache[cacheKey] = summary
                    Result.success(summary)
                } else if (error is UpiProtocolException.BusinessRejected && error.code == "903") {
                    val emptySummary = PeriodInvoiceSummary(
                        period = period,
                        totalAmount = 0L,
                        invoiceCount = 0,
                        invoices = emptyList()
                    )
                    headerCache[cacheKey] = emptySummary
                    Result.success(emptySummary)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    override suspend fun getInvoiceDetail(
        accountId: AccountId,
        invNum: String,
        invDate: String,
        forceRefresh: Boolean
    ): Result<InvoiceDetail> = withContext(Dispatchers.IO) {
        val cleanInvNum = invNum.trim().uppercase()
        val queryInvDate = invDate.trim().replace("-", "/")
        val cacheKey = DetailCacheKey(accountId, cleanInvNum, queryInvDate)

        if (!forceRefresh) {
            detailCache[cacheKey]?.let {
                return@withContext Result.success(it)
            }
        }

        if (!forceRefresh) {
            val localDetail = localDataSource.getInvoiceDetail(cleanInvNum)
            if (localDetail != null) {
                detailCache[cacheKey] = localDetail
                return@withContext Result.success(localDetail)
            }
        }

        syncEngine.fetchDetailImmediately(accountId, cleanInvNum, invDate).fold(
            onSuccess = { detail ->
                detailCache[cacheKey] = detail
                Result.success(detail)
            },
            onFailure = { error ->
                val fallbackDetail = localDataSource.getInvoiceDetail(cleanInvNum)
                if (fallbackDetail != null) {
                    detailCache[cacheKey] = fallbackDetail
                    Result.success(fallbackDetail)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    override fun clearCacheForAccount(accountId: AccountId) {
        headerCache.keys.removeIf { it.accountId == accountId }
        detailCache.keys.removeIf { it.accountId == accountId }
        syncEngine.cancelForAccount(accountId)
    }

    override fun clearCache() {
        headerCache.clear()
        detailCache.clear()
        syncEngine.cancelAll()
    }
}
