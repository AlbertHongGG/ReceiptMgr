package com.receiptmgr.app.di

import android.content.Context
import com.receiptmgr.app.data.backup.DefaultInvoiceBackupService
import com.receiptmgr.app.data.crypto.UiaGcmCipher
import com.receiptmgr.app.data.crypto.UiaPacketCodec
import com.receiptmgr.app.data.crypto.UpiJwtPacketCodec
import com.receiptmgr.app.data.device.BatteryOptimizationHelper
import com.receiptmgr.app.data.device.DeviceEnvironmentProvider
import com.receiptmgr.app.data.export.AndroidEquityTrackerTransport
import com.receiptmgr.app.data.export.DefaultInvoiceExportService
import com.receiptmgr.app.data.network.UiaAuthApiClient
import com.receiptmgr.app.data.network.UiaHttpExecutor
import com.receiptmgr.app.data.network.UiaWinningNumberApiClient
import com.receiptmgr.app.data.network.UpiInvoiceApiClient
import com.receiptmgr.app.data.notification.AndroidSystemNotifier
import com.receiptmgr.app.data.repository.AccountRepositoryImpl
import com.receiptmgr.app.data.repository.AutoSyncRepositoryImpl
import com.receiptmgr.app.data.repository.ExportRecordRepositoryImpl
import com.receiptmgr.app.data.repository.InvoiceRepositoryImpl
import com.receiptmgr.app.data.repository.SettingsRepositoryImpl
import com.receiptmgr.app.data.repository.WinningNumberRepositoryImpl
import com.receiptmgr.app.data.storage.AccountVaultDataSource
import com.receiptmgr.app.data.storage.ApiLogManager
import com.receiptmgr.app.data.storage.AutoSyncDataStore
import com.receiptmgr.app.data.storage.EncryptedAccountVaultDataSource
import com.receiptmgr.app.data.storage.ExportRecordLocalDataSource
import com.receiptmgr.app.data.storage.ExportRecordLocalDataSourceImpl
import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.data.storage.InvoiceLocalDataSourceImpl
import com.receiptmgr.app.data.storage.NotificationLogManager
import com.receiptmgr.app.data.storage.SettingsDataStore
import com.receiptmgr.app.data.storage.WinningNumberLocalDataSource
import com.receiptmgr.app.data.storage.WinningNumberLocalDataSourceImpl
import com.receiptmgr.app.data.storage.db.InvoiceDatabaseHelper
import com.receiptmgr.app.data.sync.InvoiceDetailSyncEngine
import com.receiptmgr.app.data.sync.InvoiceDetailSyncEngineImpl
import com.receiptmgr.app.data.worker.WorkManagerAutoSyncScheduler
import com.receiptmgr.app.domain.barcode.BarcodeEncoder
import com.receiptmgr.app.domain.barcode.code39.Code39Encoder
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.domain.repository.AutoSyncRepository
import com.receiptmgr.app.domain.repository.ExportRecordRepository
import com.receiptmgr.app.domain.repository.InvoiceRepository
import com.receiptmgr.app.domain.repository.SettingsRepository
import com.receiptmgr.app.domain.repository.WinningNumberRepository
import com.receiptmgr.app.domain.service.AutoSyncScheduler
import com.receiptmgr.app.domain.service.DailyInvoiceAutoSyncOrchestrator
import com.receiptmgr.app.domain.service.InvoiceBackupService
import com.receiptmgr.app.domain.service.InvoiceExportService
import com.receiptmgr.app.domain.service.ReceiptTransport
import com.receiptmgr.app.domain.service.SystemNotifier
import com.receiptmgr.app.domain.widget.CarrierWidgetRefresher
import com.receiptmgr.app.domain.widget.GetCarrierWidgetSnapshotUseCase
import com.receiptmgr.app.presentation.notification.NotificationController
import com.receiptmgr.app.presentation.widget.GlanceCarrierWidgetRefresher
import com.receiptmgr.app.presentation.widget.renderer.BarcodeBitmapRenderer

interface AppContainer {
    val notificationLogManager: NotificationLogManager
    val apiLogManager: ApiLogManager
    val notificationController: NotificationController
    val settingsDataStore: SettingsDataStore
    val accountVaultDataSource: AccountVaultDataSource
    val invoiceDatabaseHelper: InvoiceDatabaseHelper
    val invoiceLocalDataSource: InvoiceLocalDataSource
    val invoiceDetailSyncEngine: InvoiceDetailSyncEngine
    val deviceEnvironmentProvider: DeviceEnvironmentProvider
    val batteryOptimizationHelper: BatteryOptimizationHelper
    val uiaPacketCodec: UiaPacketCodec
    val uiaHttpExecutor: UiaHttpExecutor
    val uiaAuthApiClient: UiaAuthApiClient
    val uiaWinningNumberApiClient: UiaWinningNumberApiClient
    val winningNumberLocalDataSource: WinningNumberLocalDataSource
    val accountRepository: AccountRepository
    val winningNumberRepository: WinningNumberRepository
    val settingsRepository: SettingsRepository
    val upiJwtPacketCodec: UpiJwtPacketCodec
    val upiInvoiceApiClient: UpiInvoiceApiClient
    val invoiceRepository: InvoiceRepository
    val exportRecordRepository: ExportRecordRepository
    val invoiceExportService: InvoiceExportService
    val autoSyncRepository: AutoSyncRepository
    val autoSyncScheduler: AutoSyncScheduler
    val systemNotifier: SystemNotifier
    val invoiceBackupService: InvoiceBackupService
    val dailyInvoiceAutoSyncOrchestrator: DailyInvoiceAutoSyncOrchestrator
    val barcodeEncoder: BarcodeEncoder
    val carrierWidgetRefresher: CarrierWidgetRefresher
    val getCarrierWidgetSnapshotUseCase: GetCarrierWidgetSnapshotUseCase
    val barcodeBitmapRenderer: BarcodeBitmapRenderer
}

class DefaultAppContainer(private val context: Context) : AppContainer {

    override val notificationLogManager: NotificationLogManager by lazy {
        NotificationLogManager(context)
    }

    override val apiLogManager: ApiLogManager by lazy {
        ApiLogManager(context)
    }

    override val notificationController: NotificationController by lazy {
        NotificationController(notificationLogManager).also {
            NotificationController.init(it)
        }
    }

    override val settingsDataStore: SettingsDataStore by lazy {
        SettingsDataStore(context)
    }

    override val accountVaultDataSource: AccountVaultDataSource by lazy {
        EncryptedAccountVaultDataSource(context)
    }

    override val invoiceDatabaseHelper: InvoiceDatabaseHelper by lazy {
        InvoiceDatabaseHelper(context)
    }

    override val invoiceLocalDataSource: InvoiceLocalDataSource by lazy {
        InvoiceLocalDataSourceImpl(invoiceDatabaseHelper)
    }

    override val invoiceDetailSyncEngine: InvoiceDetailSyncEngine by lazy {
        InvoiceDetailSyncEngineImpl(
            upiApiClient = upiInvoiceApiClient,
            accountRepository = accountRepository,
            localDataSource = invoiceLocalDataSource
        )
    }

    override val deviceEnvironmentProvider: DeviceEnvironmentProvider by lazy {
        DeviceEnvironmentProvider(context)
    }

    override val batteryOptimizationHelper: BatteryOptimizationHelper by lazy {
        BatteryOptimizationHelper(context)
    }

    override val uiaPacketCodec: UiaPacketCodec by lazy {
        UiaPacketCodec(cipher = UiaGcmCipher())
    }

    override val uiaHttpExecutor: UiaHttpExecutor by lazy {
        UiaHttpExecutor()
    }

    override val uiaAuthApiClient: UiaAuthApiClient by lazy {
        UiaAuthApiClient(
            apiLogManager = apiLogManager,
            packetCodec = uiaPacketCodec,
            httpExecutor = uiaHttpExecutor
        )
    }

    override val uiaWinningNumberApiClient: UiaWinningNumberApiClient by lazy {
        UiaWinningNumberApiClient(
            apiLogManager = apiLogManager,
            httpExecutor = uiaHttpExecutor
        )
    }

    override val winningNumberLocalDataSource: WinningNumberLocalDataSource by lazy {
        WinningNumberLocalDataSourceImpl(invoiceDatabaseHelper)
    }

    override val barcodeEncoder: BarcodeEncoder by lazy {
        Code39Encoder.Default
    }

    override val carrierWidgetRefresher: CarrierWidgetRefresher by lazy {
        GlanceCarrierWidgetRefresher(context)
    }

    override val getCarrierWidgetSnapshotUseCase: GetCarrierWidgetSnapshotUseCase by lazy {
        GetCarrierWidgetSnapshotUseCase(
            accountRepository = accountRepository,
            barcodeEncoder = barcodeEncoder
        )
    }

    override val barcodeBitmapRenderer: BarcodeBitmapRenderer by lazy {
        BarcodeBitmapRenderer()
    }

    override val accountRepository: AccountRepository by lazy {
        AccountRepositoryImpl(
            apiClient = uiaAuthApiClient,
            vaultDataSource = accountVaultDataSource,
            widgetRefresher = carrierWidgetRefresher,
            onAccountRemoved = { removedId, mode ->
                invoiceRepository.clearCacheForAccount(removedId)
                if (mode == AccountRemovalMode.CREDENTIALS_AND_INVOICES) {
                    invoiceLocalDataSource.deleteInvoicesByAccount(removedId)
                    exportRecordRepository.reload()
                }
            }
        )
    }

    override val winningNumberRepository: WinningNumberRepository by lazy {
        WinningNumberRepositoryImpl(
            apiClient = uiaWinningNumberApiClient,
            localDataSource = winningNumberLocalDataSource,
            accountRepository = accountRepository
        )
    }

    override val settingsRepository: SettingsRepository by lazy {
        SettingsRepositoryImpl(settingsDataStore, apiLogManager, notificationLogManager)
    }

    override val upiJwtPacketCodec: UpiJwtPacketCodec by lazy {
        UpiJwtPacketCodec()
    }

    override val upiInvoiceApiClient: UpiInvoiceApiClient by lazy {
        UpiInvoiceApiClient(
            apiLogManager = apiLogManager,
            packetCodec = upiJwtPacketCodec
        )
    }

    override val invoiceRepository: InvoiceRepository by lazy {
        InvoiceRepositoryImpl(
            upiApiClient = upiInvoiceApiClient,
            accountRepository = accountRepository,
            localDataSource = invoiceLocalDataSource,
            syncEngine = invoiceDetailSyncEngine
        )
    }

    val exportRecordLocalDataSource: ExportRecordLocalDataSource by lazy {
        ExportRecordLocalDataSourceImpl(invoiceDatabaseHelper)
    }

    override val exportRecordRepository: ExportRecordRepository by lazy {
        ExportRecordRepositoryImpl(exportRecordLocalDataSource)
    }

    val receiptTransport: ReceiptTransport by lazy {
        AndroidEquityTrackerTransport(context)
    }

    override val invoiceExportService: InvoiceExportService by lazy {
        DefaultInvoiceExportService(
            transport = receiptTransport,
            invoiceLocalDataSource = invoiceLocalDataSource,
            exportRecordRepository = exportRecordRepository,
            detailSyncEngine = invoiceDetailSyncEngine
        )
    }

    private val autoSyncDataStore: AutoSyncDataStore by lazy {
        AutoSyncDataStore(context)
    }

    override val autoSyncRepository: AutoSyncRepository by lazy {
        AutoSyncRepositoryImpl(autoSyncDataStore)
    }

    override val autoSyncScheduler: AutoSyncScheduler by lazy {
        WorkManagerAutoSyncScheduler(context)
    }

    override val systemNotifier: SystemNotifier by lazy {
        AndroidSystemNotifier(
            context = context,
            notificationLogManager = notificationLogManager
        )
    }

    override val invoiceBackupService: InvoiceBackupService by lazy {
        DefaultInvoiceBackupService(
            context = context,
            invoiceLocalDataSource = invoiceLocalDataSource,
            accountRepository = accountRepository,
            exportRecordRepository = exportRecordRepository,
            invoiceRepository = invoiceRepository,
            appVersionProvider = { deviceEnvironmentProvider.getHostAppVersion() }
        )
    }

    override val dailyInvoiceAutoSyncOrchestrator: DailyInvoiceAutoSyncOrchestrator by lazy {
        DailyInvoiceAutoSyncOrchestrator(
            autoSyncRepository = autoSyncRepository,
            accountRepository = accountRepository,
            invoiceRepository = invoiceRepository,
            detailSyncEngine = invoiceDetailSyncEngine,
            exportRecordRepository = exportRecordRepository,
            backupService = invoiceBackupService,
            invoiceExportService = invoiceExportService,
            systemNotifier = systemNotifier
        )
    }
}
