package com.receiptmgr.app.data.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.receiptmgr.app.domain.model.autosync.AutoSyncConfig
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunStatus
import com.receiptmgr.app.domain.model.autosync.AutoSyncTriggerSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.autoSyncDataStore: DataStore<Preferences> by preferencesDataStore(name = "receipt_mgr_auto_sync")

class AutoSyncDataStore(private val context: Context) {

    companion object {
        private val KEY_ENABLED = booleanPreferencesKey("auto_sync_enabled")
        private val KEY_HOUR = intPreferencesKey("auto_sync_hour")
        private val KEY_MINUTE = intPreferencesKey("auto_sync_minute")
        private val KEY_BASELINE_DATE = stringPreferencesKey("auto_sync_baseline_date")

        private val KEY_LAST_RUN_AT = longPreferencesKey("last_run_at")
        private val KEY_LAST_RUN_SOURCE = stringPreferencesKey("last_run_source")
        private val KEY_LAST_RUN_STATUS = stringPreferencesKey("last_run_status")
        private val KEY_LAST_RUN_SUMMARY = stringPreferencesKey("last_run_summary")
        private val KEY_LAST_RUN_IMPORTED = intPreferencesKey("last_run_imported")
        private val KEY_LAST_RUN_FAILED = intPreferencesKey("last_run_failed")
    }

    val configFlow: Flow<AutoSyncConfig> = context.autoSyncDataStore.data.map { prefs ->
        AutoSyncConfig(
            enabled = prefs[KEY_ENABLED] ?: false,
            scheduledHour = (prefs[KEY_HOUR] ?: 0).coerceIn(0, 23),
            scheduledMinute = (prefs[KEY_MINUTE] ?: 0).coerceIn(0, 59),
            baselineDate = prefs[KEY_BASELINE_DATE]
        )
    }

    val lastRunRecordFlow: Flow<AutoSyncRunRecord?> = context.autoSyncDataStore.data.map { prefs ->
        val executedAt = prefs[KEY_LAST_RUN_AT] ?: return@map null
        val statusName = prefs[KEY_LAST_RUN_STATUS] ?: return@map null
        val status = runCatching { AutoSyncRunStatus.valueOf(statusName) }.getOrNull() ?: return@map null
        val source = prefs[KEY_LAST_RUN_SOURCE]
            ?.let { runCatching { AutoSyncTriggerSource.valueOf(it) }.getOrNull() }
            ?: AutoSyncTriggerSource.SCHEDULED

        AutoSyncRunRecord(
            executedAtEpochMillis = executedAt,
            triggerSource = source,
            status = status,
            summaryMessage = prefs[KEY_LAST_RUN_SUMMARY] ?: "",
            importedCount = prefs[KEY_LAST_RUN_IMPORTED] ?: 0,
            failedCount = prefs[KEY_LAST_RUN_FAILED] ?: 0
        )
    }

    suspend fun getConfig(): AutoSyncConfig = configFlow.first()

    suspend fun saveConfig(config: AutoSyncConfig) {
        context.autoSyncDataStore.edit { prefs ->
            prefs[KEY_ENABLED] = config.enabled
            prefs[KEY_HOUR] = config.scheduledHour
            prefs[KEY_MINUTE] = config.scheduledMinute
            if (config.baselineDate != null) {
                prefs[KEY_BASELINE_DATE] = config.baselineDate
            } else {
                prefs.remove(KEY_BASELINE_DATE)
            }
        }
    }

    suspend fun saveLastRunRecord(record: AutoSyncRunRecord) {
        context.autoSyncDataStore.edit { prefs ->
            prefs[KEY_LAST_RUN_AT] = record.executedAtEpochMillis
            prefs[KEY_LAST_RUN_SOURCE] = record.triggerSource.name
            prefs[KEY_LAST_RUN_STATUS] = record.status.name
            prefs[KEY_LAST_RUN_SUMMARY] = record.summaryMessage
            prefs[KEY_LAST_RUN_IMPORTED] = record.importedCount
            prefs[KEY_LAST_RUN_FAILED] = record.failedCount
        }
    }
}
