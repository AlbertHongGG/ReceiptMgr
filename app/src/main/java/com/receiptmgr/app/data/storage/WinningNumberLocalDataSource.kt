package com.receiptmgr.app.data.storage

import android.content.ContentValues
import com.receiptmgr.app.data.storage.db.InvoiceDatabaseHelper
import com.receiptmgr.app.domain.model.lottery.RemitSchedule
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchLog
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchStatus
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 統一發票中獎號碼與查詢冷卻紀錄本地持久化契約。
 */
interface WinningNumberLocalDataSource {
    suspend fun getWinningNumberSheet(periodCode: String): WinningNumberSheet?
    suspend fun saveWinningNumberSheet(sheet: WinningNumberSheet)
    suspend fun getFetchLog(periodCode: String): WinningNumberFetchLog?
    suspend fun saveFetchLog(log: WinningNumberFetchLog)
    suspend fun clearAll()
}

class WinningNumberLocalDataSourceImpl(
    private val dbHelper: InvoiceDatabaseHelper,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) : WinningNumberLocalDataSource {

    override suspend fun getWinningNumberSheet(periodCode: String): WinningNumberSheet? =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            db.query(
                InvoiceDatabaseHelper.TABLE_WINNING_NUMBERS,
                null,
                "${InvoiceDatabaseHelper.COL_WIN_PERIOD_CODE} = ?",
                arrayOf(periodCode),
                null,
                null,
                null
            ).use { cursor ->
                if (!cursor.moveToFirst()) return@withContext null
                val firstPrizesJson = cursor.getString(
                    cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_WIN_FIRST_PRIZES_JSON)
                )
                val rmtsJson = cursor.getString(
                    cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_WIN_RMTS_JSON)
                )
                val firstPrizes = runCatching {
                    json.decodeFromString<List<String>>(firstPrizesJson)
                }.getOrDefault(emptyList())
                val remits = runCatching {
                    json.decodeFromString<List<RemitSchedule>>(rmtsJson)
                }.getOrDefault(emptyList())

                WinningNumberSheet(
                    periodCode = cursor.getString(
                        cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_WIN_PERIOD_CODE)
                    ),
                    startTimestampSeconds = cursor.getLong(
                        cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_WIN_START_TS)
                    ),
                    endTimestampSeconds = cursor.getLong(
                        cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_WIN_END_TS)
                    ),
                    specialPrize = cursor.getString(
                        cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_WIN_SPECIAL_PRIZE)
                    ),
                    grandPrize = cursor.getString(
                        cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_WIN_GRAND_PRIZE)
                    ),
                    firstPrizes = firstPrizes,
                    remitSchedules = remits,
                    fetchedAtMillis = cursor.getLong(
                        cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_WIN_FETCHED_AT)
                    )
                )
            }
        }

    override suspend fun saveWinningNumberSheet(sheet: WinningNumberSheet) =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                val values = ContentValues().apply {
                    put(InvoiceDatabaseHelper.COL_WIN_PERIOD_CODE, sheet.periodCode)
                    put(InvoiceDatabaseHelper.COL_WIN_START_TS, sheet.startTimestampSeconds)
                    put(InvoiceDatabaseHelper.COL_WIN_END_TS, sheet.endTimestampSeconds)
                    put(InvoiceDatabaseHelper.COL_WIN_SPECIAL_PRIZE, sheet.specialPrize)
                    put(InvoiceDatabaseHelper.COL_WIN_GRAND_PRIZE, sheet.grandPrize)
                    put(
                        InvoiceDatabaseHelper.COL_WIN_FIRST_PRIZES_JSON,
                        json.encodeToString(sheet.firstPrizes)
                    )
                    put(
                        InvoiceDatabaseHelper.COL_WIN_RMTS_JSON,
                        json.encodeToString(sheet.remitSchedules)
                    )
                    put(InvoiceDatabaseHelper.COL_WIN_FETCHED_AT, sheet.fetchedAtMillis)
                }
                db.insertWithOnConflict(
                    InvoiceDatabaseHelper.TABLE_WINNING_NUMBERS,
                    null,
                    values,
                    android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    override suspend fun getFetchLog(periodCode: String): WinningNumberFetchLog? =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            db.query(
                InvoiceDatabaseHelper.TABLE_WINNING_NUMBER_FETCH_LOGS,
                null,
                "${InvoiceDatabaseHelper.COL_FETCH_LOG_PERIOD_CODE} = ?",
                arrayOf(periodCode),
                null,
                null,
                null
            ).use { cursor ->
                if (!cursor.moveToFirst()) return@withContext null
                WinningNumberFetchLog(
                    periodCode = cursor.getString(
                        cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_FETCH_LOG_PERIOD_CODE)
                    ),
                    lastAttemptAtMillis = cursor.getLong(
                        cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_FETCH_LOG_LAST_ATTEMPT_AT)
                    ),
                    status = WinningNumberFetchStatus.fromStorageValue(
                        cursor.getString(
                            cursor.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_FETCH_LOG_STATUS)
                        )
                    )
                )
            }
        }

    override suspend fun saveFetchLog(log: WinningNumberFetchLog) =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put(InvoiceDatabaseHelper.COL_FETCH_LOG_PERIOD_CODE, log.periodCode)
                put(InvoiceDatabaseHelper.COL_FETCH_LOG_LAST_ATTEMPT_AT, log.lastAttemptAtMillis)
                put(InvoiceDatabaseHelper.COL_FETCH_LOG_STATUS, log.status.name)
            }
            db.insertWithOnConflict(
                InvoiceDatabaseHelper.TABLE_WINNING_NUMBER_FETCH_LOGS,
                null,
                values,
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
            )
            Unit
        }

    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete(InvoiceDatabaseHelper.TABLE_WINNING_NUMBERS, null, null)
            db.delete(InvoiceDatabaseHelper.TABLE_WINNING_NUMBER_FETCH_LOGS, null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
