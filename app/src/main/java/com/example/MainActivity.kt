package com.example

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ConversionStatus
import com.example.data.AppContainer
import com.example.ui.AppTab
import com.example.ui.MainViewModel
import com.example.ui.components.EditMetadataSheet
import com.example.ui.components.IsoInspectorSheet
import com.example.ui.screens.ConvertScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.Iso2GodTheme

class MainActivity : ComponentActivity() {

    private val appContainer by lazy { AppContainer(applicationContext) }
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(application, appContainer)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            Iso2GodTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val historyRecords by viewModel.historyRecords.collectAsStateWithLifecycle()
                val totalHistoryCount by viewModel.totalHistoryCount.collectAsStateWithLifecycle()

                LaunchedEffect(uiState.isConverting, uiState.keepScreenAwake) {
                    if (uiState.isConverting && uiState.keepScreenAwake) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                Iso2GodApp(
                    uiState = uiState,
                    historyRecords = historyRecords,
                    totalHistoryCount = totalHistoryCount,
                    viewModel = viewModel,
                )
            }
        }
    }
}

private data class NavItemSpec(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val navItems = listOf(
    NavItemSpec(AppTab.CONVERT, Icons.Filled.Transform, Icons.Outlined.Transform),
    NavItemSpec(AppTab.QUEUE, Icons.AutoMirrored.Filled.QueueMusic, Icons.AutoMirrored.Outlined.QueueMusic),
    NavItemSpec(AppTab.HISTORY, Icons.Filled.History, Icons.Outlined.History),
    NavItemSpec(AppTab.TOOLS, Icons.Filled.Build, Icons.Outlined.Build),
)

@Composable
private fun Iso2GodApp(
    uiState: com.example.ui.MainUiState,
    historyRecords: List<com.example.data.ConversionRecordEntity>,
    totalHistoryCount: Int,
    viewModel: MainViewModel,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUserMessage()
        }
    }

    val pickIsoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: SecurityException) {
            }
            viewModel.onIsoSelected(uri, openInspectorOnly = false)
        }
    }

    val inspectIsoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.onIsoSelected(uri, openInspectorOnly = true)
        }
    }

    val addQueueIsoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: SecurityException) {
            }
            viewModel.onIsoAddedDirectlyToQueue(uri)
        }
    }

    val pickOutputFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: SecurityException) {
            }
            viewModel.onOutputFolderSelected(treeUri)
        }
    }

    val pendingQueueCount = uiState.queue.count {
        it.status == ConversionStatus.QUEUED || it.status == ConversionStatus.CONVERTING
    }

    if (uiState.selectedTab != AppTab.CONVERT) {
        BackHandler {
            viewModel.selectTab(AppTab.CONVERT)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        tonalElevation = 0.dp,
                    ) {
                        navItems.forEach { item ->
                            val selected = uiState.selectedTab == item.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}"),
                                icon = {
                                    NavTabIcon(
                                        item = item,
                                        selected = selected,
                                        pendingQueueCount = pendingQueueCount,
                                    )
                                },
                                label = {
                                    Text(
                                        text = item.tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ) {
                        navItems.forEach { item ->
                            val selected = uiState.selectedTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                modifier = Modifier.testTag("rail_${item.tab.name.lowercase()}"),
                                icon = {
                                    NavTabIcon(
                                        item = item,
                                        selected = selected,
                                        pendingQueueCount = pendingQueueCount,
                                    )
                                },
                                label = { Text(item.tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Crossfade(
                        targetState = uiState.selectedTab,
                        label = "tab_crossfade",
                    ) { tab ->
                        when (tab) {
                            AppTab.CONVERT -> ConvertScreen(
                                state = uiState,
                                onPickIso = { pickIsoLauncher.launch(arrayOf("*/*")) },
                                onPickOutputFolder = { pickOutputFolderLauncher.launch(null) },
                                onSelectPaddingMode = { viewModel.setPaddingMode(it) },
                                onToggleTitleFolder = { viewModel.setCreateTitleFolder(it) },
                                onToggleVerifySha1 = { viewModel.setVerifySha1(it) },
                                onInspectIso = { viewModel.openInspector(it) },
                                onEditIso = { viewModel.openMetadataEditor(it) },
                                onConvertNow = { viewModel.startSingleConversion() },
                                onAddToQueue = { viewModel.addCurrentToQueue() },
                                onCancelConversion = { viewModel.cancelActiveConversion() },
                                onDismissProgress = { viewModel.dismissActiveProgress() },
                                onGenerateTestIso = { viewModel.generateDiagnosticTestIso(selectIntoConverter = true) },
                            )

                            AppTab.QUEUE -> QueueScreen(
                                queue = uiState.queue,
                                isConverting = uiState.isConverting,
                                onAddIsoToQueue = { addQueueIsoLauncher.launch(arrayOf("*/*")) },
                                onStartBatch = { viewModel.startBatchQueue() },
                                onCancel = { viewModel.cancelActiveConversion() },
                                onRemoveItem = { viewModel.removeFromQueue(it) },
                                onClearCompleted = { viewModel.clearFinishedQueueItems() },
                            )

                            AppTab.HISTORY -> HistoryScreen(
                                records = historyRecords,
                                totalCount = totalHistoryCount,
                                selectedFilter = uiState.historyFilter,
                                selectedRecord = uiState.selectedHistoryRecord,
                                onSelectFilter = { viewModel.setHistoryFilter(it) },
                                onSelectRecord = { viewModel.openHistoryDetail(it) },
                                onDeleteRecord = { viewModel.deleteHistoryRecord(it) },
                                onClearAll = { viewModel.clearAllHistory() },
                                onGoConvert = { viewModel.selectTab(AppTab.CONVERT) },
                                onCopyMessage = { viewModel.showMessage(it) },
                            )

                            AppTab.TOOLS -> ToolsScreen(
                                state = uiState,
                                onPickInspectIso = { inspectIsoLauncher.launch(arrayOf("*/*")) },
                                onGenerateTestIso = { viewModel.generateDiagnosticTestIso(selectIntoConverter = false) },
                                onPickDefaultOutput = { pickOutputFolderLauncher.launch(null) },
                                onSetDefaultPadding = { viewModel.setPaddingMode(it, persistAsDefault = true) },
                                onToggleTitleFolder = { viewModel.setCreateTitleFolder(it) },
                                onToggleVerifySha1 = { viewModel.setVerifySha1(it) },
                                onToggleKeepAwake = { viewModel.setKeepScreenAwake(it) },
                            )
                        }
                    }
                }
            }
        }
    }

    uiState.inspectedIso?.let { meta ->
        val inspectorReport = remember(meta, uiState.validationReport, uiState.paddingMode, uiState.outputTreeUri, uiState.verifySha1) {
            if (uiState.selectedIso?.sourceUri == meta.sourceUri && uiState.validationReport != null) {
                uiState.validationReport
            } else {
                com.example.core.IsoValidator.validate(
                    metadata = meta,
                    paddingMode = uiState.paddingMode,
                    outputTreeUri = uiState.outputTreeUri,
                    verifySha1 = uiState.verifySha1,
                    context = context,
                )
            }
        }
        IsoInspectorSheet(
            metadata = meta,
            onEdit = { viewModel.openMetadataEditor(meta) },
            onDismiss = { viewModel.openInspector(null) },
            validationReport = inspectorReport,
        )
    }

    uiState.editingIso?.let { meta ->
        EditMetadataSheet(
            metadata = meta,
            onSave = { title, titleId, mediaId, disc, count ->
                viewModel.saveEditedMetadata(title, titleId, mediaId, disc, count)
            },
            onDismiss = { viewModel.openMetadataEditor(null) },
        )
    }
}

@Composable
private fun NavTabIcon(
    item: NavItemSpec,
    selected: Boolean,
    pendingQueueCount: Int,
) {
    val icon = if (selected) item.selectedIcon else item.unselectedIcon
    if (item.tab == AppTab.QUEUE && pendingQueueCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Text(pendingQueueCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = item.tab.label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = item.tab.label)
    }
}
