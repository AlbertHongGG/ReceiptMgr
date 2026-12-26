package com.receiptmgr.app.data.storage.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 多載具帳號發票本地持久化資料庫引擎 (InvoiceDatabaseHelper, Schema v4)。
 *
 * 核心保證：
 * 1. 所有發票與期別同步中繼資料均以 account_id 作為一等公民欄位隔離。
 * 2. 啟用 SQLite 外鍵級聯 (ON DELETE CASCADE)，刪除帳號發票時自動清空關聯品項與匯出紀錄。
 * 3. 建立 (account_id, inv_period)、(account_id, inv_date) 與 (account_id, inv_period, has_detail) 高效複合 B-Tree 索引。
 * 4. 中獎號碼與抓取日誌維持全國共用單表。
 */
class InvoiceDatabaseHelper(context: Context) : SQLiteOpenHelper(
    context,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {

    companion object {
        const val DATABASE_NAME = "receipt_mgr_invoices.db"
        const val DATABASE_VERSION = 4

        // 資料表: invoices
        const val TABLE_INVOICES = "invoices"
        const val COL_INV_NUM = "inv_num"
        const val COL_ACCOUNT_ID = "account_id"
        const val COL_INV_PERIOD = "inv_period"
        const val COL_SELLER_NAME = "seller_name"
        const val COL_SELLER_BAN = "seller_ban"
        const val COL_SELLER_ADDRESS = "seller_address"
        const val COL_BUYER_BAN = "buyer_ban"
        const val COL_AMOUNT = "amount"
        const val COL_INV_DATE = "inv_date"
        const val COL_INVOICE_TIME = "invoice_time"
        const val COL_CARD_NO = "card_no"
        const val COL_HAS_DETAIL = "has_detail"
        const val COL_CREATED_AT = "created_at"
        const val COL_UPDATED_AT = "updated_at"

        // 資料表: invoice_items
        const val TABLE_INVOICE_ITEMS = "invoice_items"
        const val COL_ITEM_ID = "id"
        const val COL_ITEM_INV_NUM = "inv_num"
        const val COL_ITEM_ROW_NUM = "row_num"
        const val COL_ITEM_DESCRIPTION = "description"
        const val COL_ITEM_QUANTITY = "quantity"
        const val COL_ITEM_UNIT_PRICE = "unit_price"
        const val COL_ITEM_AMOUNT = "amount"

        // 資料表: period_sync_metadata
        const val TABLE_PERIOD_METADATA = "period_sync_metadata"
        const val COL_META_ACCOUNT_ID = "account_id"
        const val COL_META_PERIOD_CODE = "period_code"
        const val COL_META_LAST_SYNC_TIME = "last_sync_time"
        const val COL_META_TOTAL_INVOICES = "total_invoices"
        const val COL_META_TOTAL_AMOUNT = "total_amount"

        // 資料表: invoice_export_records
        const val TABLE_INVOICE_EXPORT_RECORDS = "invoice_export_records"
        const val COL_EXPORT_INV_NUM = "inv_num"
        const val COL_EXPORT_TARGET = "target"
        const val COL_EXPORT_EXPORTED_AT = "exported_at"

        // 資料表: winning_numbers (全國共用)
        const val TABLE_WINNING_NUMBERS = "winning_numbers"
        const val COL_WIN_PERIOD_CODE = "period_code"
        const val COL_WIN_START_TS = "start_ts"
        const val COL_WIN_END_TS = "end_ts"
        const val COL_WIN_SPECIAL_PRIZE = "special_prize"
        const val COL_WIN_GRAND_PRIZE = "grand_prize"
        const val COL_WIN_FIRST_PRIZES_JSON = "first_prizes_json"
        const val COL_WIN_RMTS_JSON = "rmts_json"
        const val COL_WIN_FETCHED_AT = "fetched_at"

        // 資料表: winning_number_fetch_logs (全國共用)
        const val TABLE_WINNING_NUMBER_FETCH_LOGS = "winning_number_fetch_logs"
        const val COL_FETCH_LOG_PERIOD_CODE = "period_code"
        const val COL_FETCH_LOG_LAST_ATTEMPT_AT = "last_attempt_at"
        const val COL_FETCH_LOG_STATUS = "last_status"
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_INVOICES (
                $COL_INV_NUM TEXT PRIMARY KEY,
                $COL_ACCOUNT_ID TEXT NOT NULL,
                $COL_INV_PERIOD TEXT NOT NULL,
                $COL_SELLER_NAME TEXT NOT NULL,
                $COL_SELLER_BAN TEXT NOT NULL,
                $COL_SELLER_ADDRESS TEXT NOT NULL DEFAULT '',
                $COL_BUYER_BAN TEXT NOT NULL DEFAULT '',
                $COL_AMOUNT INTEGER NOT NULL,
                $COL_INV_DATE TEXT NOT NULL,
                $COL_INVOICE_TIME TEXT NOT NULL DEFAULT '',
                $COL_CARD_NO TEXT NOT NULL,
                $COL_HAS_DETAIL INTEGER NOT NULL DEFAULT 0,
                $COL_CREATED_AT INTEGER NOT NULL,
                $COL_UPDATED_AT INTEGER NOT NULL
            );
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_invoices_account_period ON $TABLE_INVOICES($COL_ACCOUNT_ID, $COL_INV_PERIOD);")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_invoices_account_date ON $TABLE_INVOICES($COL_ACCOUNT_ID, $COL_INV_DATE);")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_invoices_account_detail ON $TABLE_INVOICES($COL_ACCOUNT_ID, $COL_INV_PERIOD, $COL_HAS_DETAIL);")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_INVOICE_ITEMS (
                $COL_ITEM_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_ITEM_INV_NUM TEXT NOT NULL,
                $COL_ITEM_ROW_NUM INTEGER NOT NULL,
                $COL_ITEM_DESCRIPTION TEXT NOT NULL,
                $COL_ITEM_QUANTITY TEXT NOT NULL,
                $COL_ITEM_UNIT_PRICE TEXT NOT NULL,
                $COL_ITEM_AMOUNT INTEGER NOT NULL,
                FOREIGN KEY($COL_ITEM_INV_NUM) REFERENCES $TABLE_INVOICES($COL_INV_NUM) ON DELETE CASCADE
            );
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_invoice_items_inv_num ON $TABLE_INVOICE_ITEMS($COL_ITEM_INV_NUM);")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PERIOD_METADATA (
                $COL_META_ACCOUNT_ID TEXT NOT NULL,
                $COL_META_PERIOD_CODE TEXT NOT NULL,
                $COL_META_LAST_SYNC_TIME INTEGER NOT NULL,
                $COL_META_TOTAL_INVOICES INTEGER NOT NULL,
                $COL_META_TOTAL_AMOUNT INTEGER NOT NULL,
                PRIMARY KEY($COL_META_ACCOUNT_ID, $COL_META_PERIOD_CODE)
            );
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_INVOICE_EXPORT_RECORDS (
                $COL_EXPORT_INV_NUM TEXT NOT NULL,
                $COL_EXPORT_TARGET TEXT NOT NULL,
                $COL_EXPORT_EXPORTED_AT INTEGER NOT NULL,
                PRIMARY KEY($COL_EXPORT_INV_NUM, $COL_EXPORT_TARGET),
                FOREIGN KEY($COL_EXPORT_INV_NUM) REFERENCES $TABLE_INVOICES($COL_INV_NUM) ON DELETE CASCADE
            );
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_export_records_target ON $TABLE_INVOICE_EXPORT_RECORDS($COL_EXPORT_TARGET);")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_WINNING_NUMBERS (
                $COL_WIN_PERIOD_CODE TEXT PRIMARY KEY,
                $COL_WIN_START_TS INTEGER NOT NULL,
                $COL_WIN_END_TS INTEGER NOT NULL,
                $COL_WIN_SPECIAL_PRIZE TEXT NOT NULL,
                $COL_WIN_GRAND_PRIZE TEXT NOT NULL,
                $COL_WIN_FIRST_PRIZES_JSON TEXT NOT NULL,
                $COL_WIN_RMTS_JSON TEXT NOT NULL,
                $COL_WIN_FETCHED_AT INTEGER NOT NULL
            );
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_WINNING_NUMBER_FETCH_LOGS (
                $COL_FETCH_LOG_PERIOD_CODE TEXT PRIMARY KEY,
                $COL_FETCH_LOG_LAST_ATTEMPT_AT INTEGER NOT NULL,
                $COL_FETCH_LOG_STATUS TEXT NOT NULL
            );
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 4) {
            db.execSQL("DROP TABLE IF EXISTS $TABLE_INVOICE_EXPORT_RECORDS;")
            db.execSQL("DROP TABLE IF EXISTS $TABLE_INVOICE_ITEMS;")
            db.execSQL("DROP TABLE IF EXISTS $TABLE_PERIOD_METADATA;")
            db.execSQL("DROP TABLE IF EXISTS $TABLE_INVOICES;")
            db.execSQL("DROP TABLE IF EXISTS $TABLE_WINNING_NUMBER_FETCH_LOGS;")
            db.execSQL("DROP TABLE IF EXISTS $TABLE_WINNING_NUMBERS;")
            onCreate(db)
        }
    }
}
