package com.receiptmgr.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.receiptmgr.app.presentation.features.accounts.AccountDetailScreen
import com.receiptmgr.app.presentation.features.accounts.AccountManagementScreen
import com.receiptmgr.app.presentation.features.accounts.AccountManagementViewModel
import com.receiptmgr.app.presentation.features.home.HomeScreen
import com.receiptmgr.app.presentation.features.home.HomeViewModel
import com.receiptmgr.app.presentation.features.invoice.detail.InvoiceDetailScreen
import com.receiptmgr.app.presentation.features.invoice.detail.InvoiceDetailViewModel
import com.receiptmgr.app.presentation.features.invoice.list.InvoiceListScreen
import com.receiptmgr.app.presentation.features.invoice.list.InvoiceListViewModel
import com.receiptmgr.app.presentation.features.log.ApiLogDetailScreen
import com.receiptmgr.app.presentation.features.log.ApiLogViewerScreen
import com.receiptmgr.app.presentation.features.log.SystemNotificationLogScreen
import com.receiptmgr.app.presentation.features.login.LoginScreen
import com.receiptmgr.app.presentation.features.login.LoginViewModel
import com.receiptmgr.app.presentation.features.lottery.WinningNumbersScreen
import com.receiptmgr.app.presentation.features.lottery.WinningNumbersViewModel
import com.receiptmgr.app.presentation.features.settings.SettingsScreen
import com.receiptmgr.app.presentation.features.settings.SettingsViewModel
import com.receiptmgr.app.presentation.features.splash.SplashScreen
import com.receiptmgr.app.presentation.navigation.components.CupertinoSwipeBackContainer
import com.receiptmgr.app.presentation.navigation.model.AppRoute
import com.receiptmgr.app.presentation.notification.GlobalNotificationOverlay
import com.receiptmgr.app.presentation.theme.ReceiptMgrTheme
import com.receiptmgr.app.presentation.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_ReceiptMgr)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        checkAndRequestNotificationPermission()

        val appContainer = (application as ReceiptMgrApplication).appContainer

        setContent {
            ReceiptMgrTheme {
                var showSplash by rememberSaveable { mutableStateOf(true) }

                AnimatedContent(
                    targetState = showSplash,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(400)) togetherWith
                            fadeOut(animationSpec = tween(400))
                    },
                    label = "splashTransition"
                ) { isSplash ->
                    if (isSplash) {
                        SplashScreen(
                            onAnimationFinished = { showSplash = false }
                        )
                    } else {
                        GlobalNotificationOverlay {
                            Surface(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                val navState by mainViewModel.uiState.collectAsState()

                                val homeViewModel = remember {
                                    HomeViewModel(appContainer.accountRepository)
                                }
                                val accountManagementViewModel = remember {
                                    AccountManagementViewModel(appContainer.accountRepository)
                                }
                                val settingsViewModel = remember {
                                    SettingsViewModel(
                                        accountRepository = appContainer.accountRepository,
                                        settingsRepository = appContainer.settingsRepository,
                                        autoSyncRepository = appContainer.autoSyncRepository,
                                        autoSyncScheduler = appContainer.autoSyncScheduler,
                                        invoiceBackupService = appContainer.invoiceBackupService,
                                        deviceEnvironmentProvider = appContainer.deviceEnvironmentProvider,
                                        batteryOptimizationHelper = appContainer.batteryOptimizationHelper
                                    )
                                }
                                val invoiceListViewModel = remember {
                                    InvoiceListViewModel(
                                        accountRepository = appContainer.accountRepository,
                                        invoiceRepository = appContainer.invoiceRepository,
                                        invoiceExportService = appContainer.invoiceExportService,
                                        exportRecordRepository = appContainer.exportRecordRepository
                                    )
                                }
                                val winningNumbersViewModel = remember {
                                    WinningNumbersViewModel(
                                        winningNumberRepository = appContainer.winningNumberRepository,
                                        accountRepository = appContainer.accountRepository
                                    )
                                }

                                CupertinoSwipeBackContainer(
                                    backStack = navState.backStack,
                                    onPushRoute = { route -> mainViewModel.pushRoute(route) },
                                    onPopRoute = { mainViewModel.popRoute() }
                                ) { route ->
                                    when (route) {
                                        is AppRoute.Home -> {
                                            HomeScreen(viewModel = homeViewModel)
                                        }
                                        is AppRoute.Login -> {
                                            // 依路由模式隔離表單生命週期，避免新增／重登狀態殘留
                                            val loginViewModel = remember(route) {
                                                LoginViewModel(
                                                    mode = route.mode,
                                                    accountRepository = appContainer.accountRepository,
                                                    deviceEnvironmentProvider = appContainer.deviceEnvironmentProvider
                                                )
                                            }
                                            LoginScreen(viewModel = loginViewModel)
                                        }
                                        is AppRoute.AccountManagement -> {
                                            AccountManagementScreen(viewModel = accountManagementViewModel)
                                        }
                                        is AppRoute.AccountDetail -> {
                                            AccountDetailScreen(
                                                accountId = route.accountId,
                                                viewModel = accountManagementViewModel
                                            )
                                        }
                                        is AppRoute.Settings -> {
                                            SettingsScreen(viewModel = settingsViewModel)
                                        }
                                        is AppRoute.ApiLogs -> {
                                            ApiLogViewerScreen(apiLogManager = appContainer.apiLogManager)
                                        }
                                        is AppRoute.ApiLogDetail -> {
                                            ApiLogDetailScreen(rawJson = route.rawJson)
                                        }
                                        is AppRoute.NotificationLogs -> {
                                            SystemNotificationLogScreen(notificationLogManager = appContainer.notificationLogManager)
                                        }
                                        is AppRoute.InvoiceList -> {
                                            InvoiceListScreen(viewModel = invoiceListViewModel)
                                        }
                                        is AppRoute.InvoiceDetail -> {
                                            val invoiceDetailViewModel = remember(route.accountId, route.invNum, route.invDate) {
                                                InvoiceDetailViewModel(
                                                    accountId = route.accountId,
                                                    invNum = route.invNum,
                                                    invDate = route.invDate,
                                                    invoiceRepository = appContainer.invoiceRepository,
                                                    invoiceExportService = appContainer.invoiceExportService,
                                                    exportRecordRepository = appContainer.exportRecordRepository
                                                )
                                            }
                                            InvoiceDetailScreen(viewModel = invoiceDetailViewModel)
                                        }
                                        is AppRoute.WinningNumbers -> {
                                            WinningNumbersScreen(viewModel = winningNumbersViewModel)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkAndRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permission = Manifest.permission.POST_NOTIFICATIONS
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                requestNotificationPermissionLauncher.launch(permission)
            }
        }
    }
}
