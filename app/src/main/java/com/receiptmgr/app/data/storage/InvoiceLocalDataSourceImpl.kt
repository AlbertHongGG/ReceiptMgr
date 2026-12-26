package com.receiptmgr.app.data.storage

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.receiptmgr.app.data.storage.db.InvoiceDatabaseHelper
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.backup.BackupExportRecord
import com.receiptmgr.app.domain.model.backup.BackupImportSummary
import com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry
import com.receiptmgr.app.domain.model.backup.LocalBackupStats
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.InvoiceLineItem
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 多載具發票本地持久化資料源實作 (InvoiceLocalDataSourceImpl)。
 */
class InvoiceLocalDataSourceImpl(
    private val dbHelper: InvoiceDatabaseHelper
) : InvoiceLocalDataSource {

    override suspend fun getInvoicesByPeriod(
        accountId: AccountId,
        period: BillingPeriod
    ): List<InvoiceHeader> = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val cursor = db.query(
            InvoiceDatabaseHelper.TABLE_INVOICES,
            arrayOf(
                InvoiceDatabaseHelper.COL_INV_NUM,
                InvoiceDatabaseHelper.COL_INV_PERIOD,
                InvoiceDatabaseHelper.COL_SELLER_NAME,
                InvoiceDatabaseHelper.COL_SELLER_BAN,
                InvoiceDatabaseHelper.COL_SELLER_ADDRESS,
                InvoiceDatabaseHelper.COL_AMOUNT,
                InvoiceDatabaseHelper.COL_INV_DATE,
                InvoiceDatabaseHelper.COL_INVOICE_TIME,
                InvoiceDatabaseHelper.COL_CARD_NO
            ),
            "${InvoiceDatabaseHelper.COL_ACCOUNT_ID} = ? AND ${InvoiceDatabaseHelper.COL_INV_PERIOD} = ?",
            arrayOf(accountId.value, period.rocPeriodCode),
            null,
            null,
            "${InvoiceDatabaseHelper.COL_INV_DATE} DESC, ${InvoiceDatabaseHelper.COL_INVOICE_TIME} DESC, ${InvoiceDatabaseHelper.COL_INV_NUM} DESC"
        )

        val list = mutableListOf<InvoiceHeader>()
        cursor.use { c ->
            val idxInvNum = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_NUM)
            val idxInvPeriod = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_PERIOD)
            val idxSellerName = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_SELLER_NAME)
            val idxSellerBan = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_SELLER_BAN)
            val idxSellerAddress = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_SELLER_ADDRESS)
            val idxAmount = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_AMOUNT)
            val idxInvDate = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_DATE)
            val idxInvoiceTime = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INVOICE_TIME)
            val idxCardNo = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_CARD_NO)

            while (c.moveToNext()) {
                list.add(
                    InvoiceHeader(
                        invNum = c.getString(idxInvNum),
                        invPeriod = c.getString(idxInvPeriod),
                        sellerName = c.getString(idxSellerName),
                        sellerBan = c.getString(idxSellerBan),
                        sellerAddress = c.getString(idxSellerAddress),
                        amount = c.getInt(idxAmount),
                        invDate = c.getString(idxInvDate),
                        invoiceTime = c.getString(idxInvoiceTime),
                        cardNo = c.getString(idxCardNo)
                    )
                )
            }
        }
        list
    }

    override suspend fun upsertInvoices(
        accountId: AccountId,
        period: BillingPeriod,
        invoices: List<InvoiceHeader>
    ): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        val periodCode = period.rocPeriodCode

        db.beginTransaction()
        try {
            for (inv in invoices) {
                val effectivePeriod = if (inv.invPeriod.isNotBlank()) inv.invPeriod else periodCode
                val cv = ContentValues().apply {
                    put(InvoiceDatabaseHelper.COL_ACCOUNT_ID, accountId.value)
                    put(InvoiceDatabaseHelper.COL_INV_PERIOD, effectivePeriod)
                    put(InvoiceDatabaseHelper.COL_SELLER_NAME, inv.sellerName)
                    put(InvoiceDatabaseHelper.COL_SELLER_BAN, inv.sellerBan)
                    if (inv.sellerAddress.isNotBlank()) {
                        put(InvoiceDatabaseHelper.COL_SELLER_ADDRESS, inv.sellerAddress)
                    }
                    put(InvoiceDatabaseHelper.COL_AMOUNT, inv.amount)
                    put(InvoiceDatabaseHelper.COL_INV_DATE, inv.invDate)
                    put(InvoiceDatabaseHelper.COL_INVOICE_TIME, inv.invoiceTime)
                    put(InvoiceDatabaseHelper.COL_CARD_NO, inv.cardNo)
                    put(InvoiceDatabaseHelper.COL_UPDATED_AT, now)
                }

                val updatedRows = db.update(
                    InvoiceDatabaseHelper.TABLE_INVOICES,
                    cv,
                    "${InvoiceDatabaseHelper.COL_INV_NUM} = ?",
                    arrayOf(inv.invNum)
                )

                if (updatedRows == 0) {
                    cv.put(InvoiceDatabaseHelper.COL_INV_NUM, inv.invNum)
                    cv.put(InvoiceDatabaseHelper.COL_HAS_DETAIL, 0)
                    cv.put(InvoiceDatabaseHelper.COL_CREATED_AT, now)
                    db.insert(InvoiceDatabaseHelper.TABLE_INVOICES, null, cv)
                }
            }

            val metaCv = ContentValues().apply {
                put(InvoiceDatabaseHelper.COL_META_ACCOUNT_ID, accountId.value)
                put(InvoiceDatabaseHelper.COL_META_PERIOD_CODE, periodCode)
                put(InvoiceDatabaseHelper.COL_META_LAST_SYNC_TIME, now)
                put(InvoiceDatabaseHelper.COL_META_TOTAL_INVOICES, invoices.size)
                put(InvoiceDatabaseHelper.COL_META_TOTAL_AMOUNT, invoices.fold(0L) { acc, item -> acc + item.amount })
            }
            val metaUpdated = db.update(
                InvoiceDatabaseHelper.TABLE_PERIOD_METADATA,
                metaCv,
                "${InvoiceDatabaseHelper.COL_META_ACCOUNT_ID} = ? AND ${InvoiceDatabaseHelper.COL_META_PERIOD_CODE} = ?",
                arrayOf(accountId.value, periodCode)
            )
            if (metaUpdated == 0) {
                db.insert(InvoiceDatabaseHelper.TABLE_PERIOD_METADATA, null, metaCv)
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun getPendingDetailInvoices(
        accountId: AccountId,
        period: BillingPeriod
    ): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val cursor = db.query(
            InvoiceDatabaseHelper.TABLE_INVOICES,
            arrayOf(
                InvoiceDatabaseHelper.COL_INV_NUM,
                InvoiceDatabaseHelper.COL_INV_DATE
            ),
            "${InvoiceDatabaseHelper.COL_ACCOUNT_ID} = ? AND ${InvoiceDatabaseHelper.COL_INV_PERIOD} = ? AND ${InvoiceDatabaseHelper.COL_HAS_DETAIL} = 0",
            arrayOf(accountId.value, period.rocPeriodCode),
            null,
            null,
            "${InvoiceDatabaseHelper.COL_INV_DATE} DESC, ${InvoiceDatabaseHelper.COL_INVOICE_TIME} DESC, ${InvoiceDatabaseHelper.COL_INV_NUM} DESC"
        )

        val list = mutableListOf<Pair<String, String>>()
        cursor.use { c ->
            val idxInvNum = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_NUM)
            val idxInvDate = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_DATE)
            while (c.moveToNext()) {
                list.add(Pair(c.getString(idxInvNum), c.getString(idxInvDate)))
            }
        }
        list
    }

    override suspend fun hasInvoiceDetail(invNum: String): Boolean =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val cursor = db.query(
                InvoiceDatabaseHelper.TABLE_INVOICES,
                arrayOf(InvoiceDatabaseHelper.COL_INV_NUM),
                "${InvoiceDatabaseHelper.COL_INV_NUM} = ? AND ${InvoiceDatabaseHelper.COL_HAS_DETAIL} = 1",
                arrayOf(invNum),
                null,
                null,
                null,
                "1"
            )
            cursor.use { it.moveToFirst() }
        }

    override suspend fun getInvoiceDetail(invNum: String): InvoiceDetail? =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase

            val headerCursor = db.query(
                InvoiceDatabaseHelper.TABLE_INVOICES,
                null,
                "${InvoiceDatabaseHelper.COL_INV_NUM} = ? AND ${InvoiceDatabaseHelper.COL_HAS_DETAIL} = 1",
                arrayOf(invNum),
                null,
                null,
                null
            )

            var detailBase: InvoiceDetail? = null
            headerCursor.use { c ->
                if (c.moveToFirst()) {
                    detailBase = InvoiceDetail(
                        invNum = c.getString(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_NUM)),
                        invPeriod = c.getString(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_PERIOD)),
                        sellerName = c.getString(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_SELLER_NAME)),
                        sellerBan = c.getString(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_SELLER_BAN)),
                        sellerAddress = c.getString(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_SELLER_ADDRESS)),
                        buyerBan = c.getString(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_BUYER_BAN)),
                        amount = c.getInt(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_AMOUNT)),
                        invDate = c.getString(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_DATE)),
                        invoiceTime = c.getString(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INVOICE_TIME)),
                        cardNo = c.getString(c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_CARD_NO)),
                        items = emptyList()
                    )
                }
            }

            if (detailBase == null) return@withContext null

            val itemsCursor = db.query(
                InvoiceDatabaseHelper.TABLE_INVOICE_ITEMS,
                null,
                "${InvoiceDatabaseHelper.COL_ITEM_INV_NUM} = ?",
                arrayOf(invNum),
                null,
                null,
                "${InvoiceDatabaseHelper.COL_ITEM_ROW_NUM} ASC"
            )

            val items = mutableListOf<InvoiceLineItem>()
            itemsCursor.use { c ->
                val idxRow = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_ROW_NUM)
                val idxDesc = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_DESCRIPTION)
                val idxQty = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_QUANTITY)
                val idxPrice = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_UNIT_PRICE)
                val idxAmt = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_AMOUNT)

                while (c.moveToNext()) {
                    items.add(
                        InvoiceLineItem(
                            rowNum = c.getInt(idxRow),
                            description = c.getString(idxDesc),
                            quantity = c.getString(idxQty),
                            unitPrice = c.getString(idxPrice),
                            amount = c.getInt(idxAmt)
                        )
                    )
                }
            }

            detailBase!!.copy(items = items)
        }

    override suspend fun saveInvoiceDetail(
        accountId: AccountId,
        detail: InvoiceDetail
    ): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()

        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put(InvoiceDatabaseHelper.COL_ACCOUNT_ID, accountId.value)
                put(InvoiceDatabaseHelper.COL_INV_PERIOD, detail.invPeriod)
                put(InvoiceDatabaseHelper.COL_SELLER_NAME, detail.sellerName)
                put(InvoiceDatabaseHelper.COL_SELLER_BAN, detail.sellerBan)
                put(InvoiceDatabaseHelper.COL_SELLER_ADDRESS, detail.sellerAddress)
                put(InvoiceDatabaseHelper.COL_BUYER_BAN, detail.buyerBan)
                put(InvoiceDatabaseHelper.COL_AMOUNT, detail.amount)
                put(InvoiceDatabaseHelper.COL_INV_DATE, detail.invDate)
                put(InvoiceDatabaseHelper.COL_INVOICE_TIME, detail.invoiceTime)
                put(InvoiceDatabaseHelper.COL_CARD_NO, detail.cardNo)
                put(InvoiceDatabaseHelper.COL_HAS_DETAIL, 1)
                put(InvoiceDatabaseHelper.COL_UPDATED_AT, now)
            }

            val updatedRows = db.update(
                InvoiceDatabaseHelper.TABLE_INVOICES,
                cv,
                "${InvoiceDatabaseHelper.COL_INV_NUM} = ?",
                arrayOf(detail.invNum)
            )

            if (updatedRows == 0) {
                cv.put(InvoiceDatabaseHelper.COL_INV_NUM, detail.invNum)
                cv.put(InvoiceDatabaseHelper.COL_CREATED_AT, now)
                db.insert(InvoiceDatabaseHelper.TABLE_INVOICES, null, cv)
            }

            db.delete(
                InvoiceDatabaseHelper.TABLE_INVOICE_ITEMS,
                "${InvoiceDatabaseHelper.COL_ITEM_INV_NUM} = ?",
                arrayOf(detail.invNum)
            )

            insertLineItems(db, detail.invNum, detail.items)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun getPeriodSummary(
        accountId: AccountId,
        period: BillingPeriod
    ): PeriodInvoiceSummary? = withContext(Dispatchers.IO) {
        val invoices = getInvoicesByPeriod(accountId, period)
        if (invoices.isEmpty()) null else PeriodInvoiceSummary.fromInvoices(period, invoices)
    }

    override suspend fun hasLocalArchive(
        accountId: AccountId,
        period: BillingPeriod
    ): Boolean = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val cursor = db.rawQuery(
            "SELECT 1 FROM ${InvoiceDatabaseHelper.TABLE_INVOICES} WHERE ${InvoiceDatabaseHelper.COL_ACCOUNT_ID} = ? AND ${InvoiceDatabaseHelper.COL_INV_PERIOD} = ? LIMIT 1",
            arrayOf(accountId.value, period.rocPeriodCode)
        )
        cursor.use { it.moveToFirst() }
    }

    override suspend fun deleteInvoicesByAccount(accountId: AccountId): Unit =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                // 外鍵級聯自動清除該帳號發票所屬之 invoice_items 與 invoice_export_records
                db.delete(
                    InvoiceDatabaseHelper.TABLE_INVOICES,
                    "${InvoiceDatabaseHelper.COL_ACCOUNT_ID} = ?",
                    arrayOf(accountId.value)
                )
                db.delete(
                    InvoiceDatabaseHelper.TABLE_PERIOD_METADATA,
                    "${InvoiceDatabaseHelper.COL_META_ACCOUNT_ID} = ?",
                    arrayOf(accountId.value)
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    override suspend fun getAllInvoicesForBackup(): List<BackupInvoiceEntry> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase

            val itemsByInvNum = HashMap<String, MutableList<InvoiceLineItem>>()
            db.query(
                InvoiceDatabaseHelper.TABLE_INVOICE_ITEMS,
                null,
                null,
                null,
                null,
                null,
                "${InvoiceDatabaseHelper.COL_ITEM_INV_NUM} ASC, ${InvoiceDatabaseHelper.COL_ITEM_ROW_NUM} ASC"
            ).use { c ->
                val idxInv = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_INV_NUM)
                val idxRow = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_ROW_NUM)
                val idxDesc = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_DESCRIPTION)
                val idxQty = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_QUANTITY)
                val idxPrice = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_UNIT_PRICE)
                val idxAmt = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ITEM_AMOUNT)
                while (c.moveToNext()) {
                    val invNum = c.getString(idxInv)
                    itemsByInvNum.getOrPut(invNum) { mutableListOf() }.add(
                        InvoiceLineItem(
                            rowNum = c.getInt(idxRow),
                            description = c.getString(idxDesc),
                            quantity = c.getString(idxQty),
                            unitPrice = c.getString(idxPrice),
                            amount = c.getInt(idxAmt)
                        )
                    )
                }
            }

            val exportsByInvNum = HashMap<String, MutableList<BackupExportRecord>>()
            db.query(
                InvoiceDatabaseHelper.TABLE_INVOICE_EXPORT_RECORDS,
                null,
                null,
                null,
                null,
                null,
                null
            ).use { c ->
                val idxInv = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_EXPORT_INV_NUM)
                val idxTarget = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_EXPORT_TARGET)
                val idxAt = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_EXPORT_EXPORTED_AT)
                while (c.moveToNext()) {
                    val invNum = c.getString(idxInv)
                    exportsByInvNum.getOrPut(invNum) { mutableListOf() }.add(
                        BackupExportRecord(
                            target = c.getString(idxTarget),
                            exportedAtEpochMillis = c.getLong(idxAt)
                        )
                    )
                }
            }

            val entries = mutableListOf<BackupInvoiceEntry>()
            db.query(
                InvoiceDatabaseHelper.TABLE_INVOICES,
                null,
                null,
                null,
                null,
                null,
                "${InvoiceDatabaseHelper.COL_INV_DATE} DESC, ${InvoiceDatabaseHelper.COL_INVOICE_TIME} DESC, ${InvoiceDatabaseHelper.COL_INV_NUM} DESC"
            ).use { c ->
                val idxInvNum = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_NUM)
                val idxAccountId = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_ACCOUNT_ID)
                val idxPeriod = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_PERIOD)
                val idxSellerName = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_SELLER_NAME)
                val idxSellerBan = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_SELLER_BAN)
                val idxSellerAddr = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_SELLER_ADDRESS)
                val idxBuyerBan = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_BUYER_BAN)
                val idxAmount = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_AMOUNT)
                val idxDate = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INV_DATE)
                val idxTime = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_INVOICE_TIME)
                val idxCardNo = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_CARD_NO)
                val idxHasDetail = c.getColumnIndexOrThrow(InvoiceDatabaseHelper.COL_HAS_DETAIL)

                while (c.moveToNext()) {
                    val invNum = c.getString(idxInvNum)
                    val items = itemsByInvNum[invNum] ?: emptyList()
                    entries.add(
                        BackupInvoiceEntry(
                            accountId = c.getString(idxAccountId),
                            invNum = invNum,
                            invPeriod = c.getString(idxPeriod),
                            sellerName = c.getString(idxSellerName),
                            sellerBan = c.getString(idxSellerBan),
                            sellerAddress = c.getString(idxSellerAddr),
                            buyerBan = c.getString(idxBuyerBan),
                            amount = c.getInt(idxAmount),
                            invDate = c.getString(idxDate),
                            invoiceTime = c.getString(idxTime),
                            cardNo = c.getString(idxCardNo),
                            hasDetail = c.getInt(idxHasDetail) == 1 || items.isNotEmpty(),
                            items = items,
                            exportRecords = exportsByInvNum[invNum] ?: emptyList()
                        )
                    )
                }
            }
            entries
        }

    override suspend fun importBackupEntries(entries: List<BackupInvoiceEntry>): BackupImportSummary =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            val now = System.currentTimeMillis()

            var newlyAdded = 0
            var detailsUpgraded = 0
            var skippedExisting = 0
            var exportRecordsRestored = 0

            db.beginTransaction()
            try {
                for (entry in entries) {
                    val cleanInvNum = entry.invNum.trim().uppercase()
                    val cleanAccountId = entry.accountId.trim().uppercase()
                    val existingHasDetail: Int? = db.rawQuery(
                        "SELECT ${InvoiceDatabaseHelper.COL_HAS_DETAIL} FROM ${InvoiceDatabaseHelper.TABLE_INVOICES} WHERE ${InvoiceDatabaseHelper.COL_INV_NUM} = ? LIMIT 1",
                        arrayOf(cleanInvNum)
                    ).use { c ->
                        if (c.moveToFirst()) c.getInt(0) else null
                    }

                    val incomingHasDetail = entry.hasDetail || entry.items.isNotEmpty()

                    when {
                        existingHasDetail == null -> {
                            val cv = ContentValues().apply {
                                put(InvoiceDatabaseHelper.COL_INV_NUM, cleanInvNum)
                                put(InvoiceDatabaseHelper.COL_ACCOUNT_ID, cleanAccountId)
                                put(InvoiceDatabaseHelper.COL_INV_PERIOD, entry.invPeriod)
                                put(InvoiceDatabaseHelper.COL_SELLER_NAME, entry.sellerName)
                                put(InvoiceDatabaseHelper.COL_SELLER_BAN, entry.sellerBan)
                                put(InvoiceDatabaseHelper.COL_SELLER_ADDRESS, entry.sellerAddress)
                                put(InvoiceDatabaseHelper.COL_BUYER_BAN, entry.buyerBan)
                                put(InvoiceDatabaseHelper.COL_AMOUNT, entry.amount)
                                put(InvoiceDatabaseHelper.COL_INV_DATE, entry.invDate)
                                put(InvoiceDatabaseHelper.COL_INVOICE_TIME, entry.invoiceTime)
                                put(InvoiceDatabaseHelper.COL_CARD_NO, entry.cardNo)
                                put(InvoiceDatabaseHelper.COL_HAS_DETAIL, if (incomingHasDetail) 1 else 0)
                                put(InvoiceDatabaseHelper.COL_CREATED_AT, now)
                                put(InvoiceDatabaseHelper.COL_UPDATED_AT, now)
                            }
                            db.insert(InvoiceDatabaseHelper.TABLE_INVOICES, null, cv)

                            if (incomingHasDetail && entry.items.isNotEmpty()) {
                                insertLineItems(db, cleanInvNum, entry.items)
                            }
                            newlyAdded++
                        }

                        existingHasDetail == 0 && incomingHasDetail -> {
                            val cv = ContentValues().apply {
                                put(InvoiceDatabaseHelper.COL_ACCOUNT_ID, cleanAccountId)
                                if (entry.sellerAddress.isNotBlank()) {
                                    put(InvoiceDatabaseHelper.COL_SELLER_ADDRESS, entry.sellerAddress)
                                }
                                if (entry.buyerBan.isNotBlank()) {
                                    put(InvoiceDatabaseHelper.COL_BUYER_BAN, entry.buyerBan)
                                }
                                put(InvoiceDatabaseHelper.COL_HAS_DETAIL, 1)
                                put(InvoiceDatabaseHelper.COL_UPDATED_AT, now)
                            }
                            db.update(
                                InvoiceDatabaseHelper.TABLE_INVOICES,
                                cv,
                                "${InvoiceDatabaseHelper.COL_INV_NUM} = ?",
                                arrayOf(cleanInvNum)
                            )
                            db.delete(
                                InvoiceDatabaseHelper.TABLE_INVOICE_ITEMS,
                                "${InvoiceDatabaseHelper.COL_ITEM_INV_NUM} = ?",
                                arrayOf(cleanInvNum)
                            )
                            insertLineItems(db, cleanInvNum, entry.items)
                            detailsUpgraded++
                        }

                        else -> {
                            skippedExisting++
                        }
                    }

                    for (exp in entry.exportRecords) {
                        val expCv = ContentValues().apply {
                            put(InvoiceDatabaseHelper.COL_EXPORT_INV_NUM, cleanInvNum)
                            put(InvoiceDatabaseHelper.COL_EXPORT_TARGET, exp.target)
                            put(InvoiceDatabaseHelper.COL_EXPORT_EXPORTED_AT, exp.exportedAtEpochMillis)
                        }
                        val rowId = db.insertWithOnConflict(
                            InvoiceDatabaseHelper.TABLE_INVOICE_EXPORT_RECORDS,
                            null,
                            expCv,
                            SQLiteDatabase.CONFLICT_IGNORE
                        )
                        if (rowId != -1L) {
                            exportRecordsRestored++
                        }
                    }
                }

                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }

            BackupImportSummary(
                totalInArchive = entries.size,
                newlyAddedCount = newlyAdded,
                detailsUpgradedCount = detailsUpgraded,
                skippedExistingCount = skippedExisting,
                exportRecordsRestored = exportRecordsRestored
            )
        }

    override suspend fun getLocalBackupStats(): LocalBackupStats =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            db.rawQuery(
                "SELECT COUNT(*), COALESCE(SUM(CASE WHEN ${InvoiceDatabaseHelper.COL_HAS_DETAIL} = 1 THEN 1 ELSE 0 END), 0) FROM ${InvoiceDatabaseHelper.TABLE_INVOICES}",
                null
            ).use { c ->
                if (c.moveToFirst()) {
                    LocalBackupStats(
                        totalInvoices = c.getInt(0),
                        detailedInvoices = c.getInt(1)
                    )
                } else {
                    LocalBackupStats()
                }
            }
        }

    private fun insertLineItems(db: SQLiteDatabase, invNum: String, items: List<InvoiceLineItem>) {
        for (item in items) {
            val itemCv = ContentValues().apply {
                put(InvoiceDatabaseHelper.COL_ITEM_INV_NUM, invNum)
                put(InvoiceDatabaseHelper.COL_ITEM_ROW_NUM, item.rowNum)
                put(InvoiceDatabaseHelper.COL_ITEM_DESCRIPTION, item.description)
                put(InvoiceDatabaseHelper.COL_ITEM_QUANTITY, item.quantity)
                put(InvoiceDatabaseHelper.COL_ITEM_UNIT_PRICE, item.unitPrice)
                put(InvoiceDatabaseHelper.COL_ITEM_AMOUNT, item.amount)
            }
            db.insert(InvoiceDatabaseHelper.TABLE_INVOICE_ITEMS, null, itemCv)
        }
    }

    override suspend fun clearAll(): Unit =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                db.delete(InvoiceDatabaseHelper.TABLE_INVOICE_ITEMS, null, null)
                db.delete(InvoiceDatabaseHelper.TABLE_INVOICE_EXPORT_RECORDS, null, null)
                db.delete(InvoiceDatabaseHelper.TABLE_INVOICES, null, null)
                db.delete(InvoiceDatabaseHelper.TABLE_PERIOD_METADATA, null, null)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
}
