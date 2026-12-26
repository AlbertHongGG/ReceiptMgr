package com.receiptmgr.app.data.sync

import com.receiptmgr.app.data.network.UpiInvoiceApiClient
import com.receiptmgr.app.data.network.dto.UpiInvoiceDetailReqDto
import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.UpiProtocolException
import com.receiptmgr.app.domain.repository.AccountRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 多載具帳號發票品項背景同步引擎實作。
 *
 * 核心保證：
 * 1. 所有同步任務均顯式綁定 (accountId, period) 並使用該帳號專屬憑證。
 * 2. 支援單一帳號精準取消 (cancelForAccount)，移除帳號時絕不中斷其他帳號背景同步。
 * 3. 400ms 節流與連續 3 筆錯誤熔斷，保護裝置電力與避免財政部 429 限流。
 */
class InvoiceDetailSyncEngineImpl(
    private val upiApiClient: UpiInvoiceApiClient,
    private val accountRepository: AccountRepository,
    private val localDataSource: InvoiceLocalDataSource,
    private val externalScope: CoroutineScope? = null,
    private val initialDelayMs: Long = DEFAULT_INITIAL_SYNC_DELAY_MS
) : InvoiceDetailSyncEngine {

    private data class AccountPeriodKey(
        val accountId: AccountId,
        val period: BillingPeriod
    )

    private var masterJob = SupervisorJob()
    private var engineScope = externalScope ?: CoroutineScope(masterJob + Dispatchers.IO)

    private val activeJobs = ConcurrentHashMap<AccountPeriodKey, Job>()
    private val _syncStatus = MutableStateFlow<SyncEngineStatus>(SyncEngineStatus.Idle)
    override val syncStatus: StateFlow<SyncEngineStatus> = _syncStatus.asStateFlow()

    companion object {
        private const val DEFAULT_INITIAL_SYNC_DELAY_MS = 1500L
        private const val THROTTLE_DELAY_MS = 400L
        private const val MAX_CONSECUTIVE_FAILURES = 3
    }

    override fun scheduleBackgroundSync(accountId: AccountId, period: BillingPeriod) {
        if (!period.isWithinMofQueryWindow()) {
            return
        }

        val key = AccountPeriodKey(accountId, period)
        if (activeJobs.containsKey(key)) {
            return
        }

        val job = engineScope.launch {
            try {
                if (initialDelayMs > 0L) {
                    delay(initialDelayMs)
                }

                val pendingList = localDataSource.getPendingDetailInvoices(accountId, period)
                if (pendingList.isEmpty()) {
                    return@launch
                }

                val account = accountRepository.getAccount(accountId)
                if (account == null || !account.isSessionValid) {
                    return@launch
                }
                val session = account.credentials

                val total = pendingList.size
                var processed = 0
                var consecutiveFailures = 0

                _syncStatus.value = SyncEngineStatus.Syncing(
                    accountId = accountId,
                    period = period,
                    totalPending = total,
                    processedCount = processed
                )

                for ((invNum, invDate) in pendingList) {
                    if (!isActive) break

                    if (localDataSource.hasInvoiceDetail(invNum)) {
                        processed++
                        _syncStatus.value = SyncEngineStatus.Syncing(accountId, period, total, processed)
                        continue
                    }

                    val queryInvDate = invDate.trim().replace("-", "/")
                    val reqDto = UpiInvoiceDetailReqDto(
                        cardNo = session.barcode,
                        invNum = invNum.trim().uppercase(),
                        invDate = queryInvDate
                    )

                    val result = upiApiClient.queryDetails(reqDto, session)
                    var sessionInvalid = false
                    result.fold(
                        onSuccess = { detail ->
                            consecutiveFailures = 0
                            localDataSource.saveInvoiceDetail(accountId, detail)
                        },
                        onFailure = { error ->
                            if (error is UpiProtocolException.SessionUnavailable) {
                                sessionInvalid = true
                                accountRepository.markSessionInvalidated(accountId)
                            } else {
                                consecutiveFailures++
                            }
                        }
                    )

                    processed++
                    _syncStatus.value = SyncEngineStatus.Syncing(accountId, period, total, processed)

                    if (sessionInvalid || consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                        break
                    }

                    delay(THROTTLE_DELAY_MS)
                }
            } finally {
                activeJobs.remove(key)
                if (activeJobs.isEmpty()) {
                    _syncStatus.value = SyncEngineStatus.Idle
                }
            }
        }

        val existing = activeJobs.putIfAbsent(key, job)
        if (existing != null) {
            job.cancel()
        }
    }

    override suspend fun fetchDetailImmediately(
        accountId: AccountId,
        invNum: String,
        invDate: String
    ): Result<InvoiceDetail> = withContext(Dispatchers.IO) {
        val cleanInvNum = invNum.trim().uppercase()

        val cached = localDataSource.getInvoiceDetail(cleanInvNum)
        if (cached != null) {
            return@withContext Result.success(cached)
        }

        val account = accountRepository.getAccount(accountId)
            ?: return@withContext Result.failure(UpiProtocolException.SessionUnavailable("找不到指定的載具帳號"))

        if (!account.isSessionValid) {
            return@withContext Result.failure(
                UpiProtocolException.SessionUnavailable("載具「${account.displayName}」憑證已失效，請重新登入")
            )
        }

        val session = account.credentials
        val queryInvDate = invDate.trim().replace("-", "/")
        val reqDto = UpiInvoiceDetailReqDto(
            cardNo = session.barcode,
            invNum = cleanInvNum,
            invDate = queryInvDate
        )

        upiApiClient.queryDetails(reqDto, session).fold(
            onSuccess = { detail ->
                localDataSource.saveInvoiceDetail(accountId, detail)
                Result.success(detail)
            },
            onFailure = { error ->
                if (error is UpiProtocolException.SessionUnavailable) {
                    accountRepository.markSessionInvalidated(accountId)
                }
                Result.failure(error)
            }
        )
    }

    override suspend fun syncDetailsFor(
        accountId: AccountId,
        invoices: List<InvoiceHeader>
    ): DetailSyncBatchReport = withContext(Dispatchers.IO) {
        if (invoices.isEmpty()) {
            return@withContext DetailSyncBatchReport(
                syncedDetails = emptyList(),
                failedInvNums = emptyList()
            )
        }

        val syncedDetails = ArrayList<InvoiceDetail>(invoices.size)
        val failedInvNums = mutableListOf<String>()
        var consecutiveFailures = 0

        for (header in invoices) {
            val cleanInvNum = header.invNum.trim().uppercase()

            val cached = localDataSource.getInvoiceDetail(cleanInvNum)
            if (cached != null) {
                syncedDetails.add(cached)
                continue
            }

            val account = accountRepository.getAccount(accountId)
            if (account == null || !account.isSessionValid) {
                return@withContext DetailSyncBatchReport(
                    syncedDetails = syncedDetails,
                    failedInvNums = failedInvNums,
                    sessionExpired = true
                )
            }
            val session = account.credentials

            if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                failedInvNums.add(cleanInvNum)
                continue
            }

            val queryInvDate = header.invDate.trim().replace("-", "/")
            val reqDto = UpiInvoiceDetailReqDto(
                cardNo = session.barcode,
                invNum = cleanInvNum,
                invDate = queryInvDate
            )

            val result = upiApiClient.queryDetails(reqDto, session)
            result.fold(
                onSuccess = { detail ->
                    consecutiveFailures = 0
                    localDataSource.saveInvoiceDetail(accountId, detail)
                    syncedDetails.add(detail)
                },
                onFailure = { error ->
                    if (error is UpiProtocolException.SessionUnavailable) {
                        accountRepository.markSessionInvalidated(accountId)
                        return@withContext DetailSyncBatchReport(
                            syncedDetails = syncedDetails,
                            failedInvNums = failedInvNums,
                            sessionExpired = true
                        )
                    }
                    consecutiveFailures++
                    failedInvNums.add(cleanInvNum)
                }
            )

            delay(THROTTLE_DELAY_MS)
        }

        DetailSyncBatchReport(
            syncedDetails = syncedDetails,
            failedInvNums = failedInvNums
        )
    }

    override fun cancelForAccount(accountId: AccountId) {
        val iterator = activeJobs.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key.accountId == accountId) {
                entry.value.cancel()
                iterator.remove()
            }
        }
        if (activeJobs.isEmpty()) {
            _syncStatus.value = SyncEngineStatus.Idle
        }
    }

    override fun cancelAll() {
        if (externalScope == null) {
            masterJob.cancel()
            masterJob = SupervisorJob()
            engineScope = CoroutineScope(masterJob + Dispatchers.IO)
        } else {
            activeJobs.values.forEach { it.cancel() }
        }
        activeJobs.clear()
        _syncStatus.value = SyncEngineStatus.Idle
    }
}
