package com.receiptmgr.app.data.repository

import com.receiptmgr.app.data.storage.AutoSyncDataStore
import com.receiptmgr.app.domain.model.autosync.AutoSyncConfig
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import com.receiptmgr.app.domain.repository.AutoSyncRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class AutoSyncRepositoryImpl(
    private val dataStore: AutoSyncDataStore,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : AutoSyncRepository {

    override val configFlow: StateFlow<AutoSyncConfig> = dataStore.configFlow
        .stateIn(scope, SharingStarted.Eagerly, AutoSyncConfig())

    override val lastRunRecordFlow: StateFlow<AutoSyncRunRecord?> = dataStore.lastRunRecordFlow
        .stateIn(scope, SharingStarted.Eagerly, null)

    override suspend fun getCurrentConfig(): AutoSyncConfig = dataStore.getConfig()

    override suspend fun updateConfig(config: AutoSyncConfig) {
        dataStore.saveConfig(config)
    }

    override suspend fun saveLastRunRecord(record: AutoSyncRunRecord) {
        dataStore.saveLastRunRecord(record)
    }
}
