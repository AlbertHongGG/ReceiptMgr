package com.receiptmgr.app.data.repository

import com.receiptmgr.app.data.network.UiaWinningNumberApiClient
import com.receiptmgr.app.data.storage.WinningNumberLocalDataSource
import com.receiptmgr.app.domain.model.auth.UiaProtocolException
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchLog
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchStatus
import com.receiptmgr.app.domain.policy.WinningNumberFetchPolicy
import com.receiptmgr.app.domain.repository.AuthRepository
import com.receiptmgr.app.domain.repository.WinningNumberRepository
import java.time.LocalDate

/**
 * 中獎號碼倉庫實作。
 * 串聯 WinningNumberFetchPolicy 決策、SQLite 本地快取、UIA Token 互斥輪換與 listwin 遠端查詢。
 */
class WinningNumberRepositoryImpl(
    private val apiClient: UiaWinningNumberApiClient,
    private val localDataSource: WinningNumberLocalDataSource,
    private val authRepository: AuthRepository,
    private val currentDateProvider: () -> LocalDate = { LocalDate.now(BillingPeriod.TAIPEI_ZONE) },
    private val nowMillisProvider: () -> Long = { System.currentTimeMillis() }
) : WinningNumberRepository {

    override suspend fun getWinningNumbers(
        period: BillingPeriod,
        forceRefresh: Boolean
    ): Result<WinningNumberFetchOutcome> {
        val periodCode = period.gregorianPeriodCode
        val cachedSheet = localDataSource.getWinningNumberSheet(periodCode)
        val fetchLog = localDataSource.getFetchLog(periodCode)

        val decision = WinningNumberFetchPolicy.decide(
            period = period,
            referenceDate = currentDateProvider(),
            nowMillis = nowMillisProvider(),
            cachedSheet = cachedSheet,
            fetchLog = fetchLog,
            forceRefresh = forceRefresh
        )

        return when (decision) {
            is WinningNumberFetchPolicy.Decision.NotDrawn -> {
                Result.success(WinningNumberFetchOutcome.NotDrawn(period))
            }

            is WinningNumberFetchPolicy.Decision.UseCache -> {
                Result.success(
                    WinningNumberFetchOutcome.Available(
                        sheet = decision.sheet,
                        fromCache = true
                    )
                )
            }

            is WinningNumberFetchPolicy.Decision.CoolingDown -> {
                Result.success(WinningNumberFetchOutcome.NoDataYet(period))
            }

            is WinningNumberFetchPolicy.Decision.FetchRemote -> {
                fetchRemoteAndPersist(period, periodCode)
            }
        }
    }

    private suspend fun fetchRemoteAndPersist(
        period: BillingPeriod,
        periodCode: String
    ): Result<WinningNumberFetchOutcome> {
        val apiResult = authRepository.withUiaTokenRotation { accessToken ->
            apiClient.fetchWinningNumbers(
                accessToken = accessToken,
                periods = listOf(periodCode)
            ).map { res ->
                res.sheets to res.rotatedToken
            }
        }

        val nowMillis = nowMillisProvider()
        return apiResult.fold(
            onSuccess = { sheets ->
                val matchedSheet = sheets.firstOrNull { it.periodCode == periodCode }
                if (matchedSheet != null) {
                    val sheetToSave = matchedSheet.copy(fetchedAtMillis = nowMillis)
                    localDataSource.saveWinningNumberSheet(sheetToSave)
                    localDataSource.saveFetchLog(
                        WinningNumberFetchLog(
                            periodCode = periodCode,
                            lastAttemptAtMillis = nowMillis,
                            status = WinningNumberFetchStatus.SUCCESS
                        )
                    )
                    Result.success(
                        WinningNumberFetchOutcome.Available(
                            sheet = sheetToSave,
                            fromCache = false
                        )
                    )
                } else {
                    localDataSource.saveFetchLog(
                        WinningNumberFetchLog(
                            periodCode = periodCode,
                            lastAttemptAtMillis = nowMillis,
                            status = WinningNumberFetchStatus.NO_DATA
                        )
                    )
                    Result.success(WinningNumberFetchOutcome.NoDataYet(period))
                }
            },
            onFailure = { error ->
                when (error) {
                    is UiaProtocolException.NoPeriodData -> {
                        localDataSource.saveFetchLog(
                            WinningNumberFetchLog(
                                periodCode = periodCode,
                                lastAttemptAtMillis = nowMillis,
                                status = WinningNumberFetchStatus.NO_DATA
                            )
                        )
                        Result.success(WinningNumberFetchOutcome.NoDataYet(period))
                    }

                    is UiaProtocolException.SessionInvalidated -> {
                        Result.success(
                            WinningNumberFetchOutcome.SessionExpired(
                                error.message ?: "登入會話已失效，請重新登入"
                            )
                        )
                    }

                    else -> {
                        localDataSource.saveFetchLog(
                            WinningNumberFetchLog(
                                periodCode = periodCode,
                                lastAttemptAtMillis = nowMillis,
                                status = WinningNumberFetchStatus.ERROR
                            )
                        )
                        Result.failure(error)
                    }
                }
            }
        )
    }
}
