package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ConversionProgress
import com.example.core.ConversionStatus
import com.example.core.DiagnosticIsoGenerator
import com.example.core.IsoMetadata
import com.example.core.IsoValidator
import com.example.core.PaddingMode
import com.example.core.QueueItem
import com.example.core.ValidationReport
import com.example.data.AppContainer
import com.example.data.ConversionRecordEntity
import com.example.data.UserPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

enum class AppTab(val label: String) {
    CONVERT("Convert"),
    QUEUE("Queue"),
    HISTORY("History"),
    TOOLS("Tools"),
}

enum class HistoryFilter(val label: String) {
    ALL("All"),
    COMPLETED("Done"),
    CANCELLED("Cancelled"),
    FAILED("Failed"),
}

data class MainUiState(
    val selectedTab: AppTab = AppTab.CONVERT,
    val selectedIso: IsoMetadata? = null,
    val isParsingIso: Boolean = false,
    val paddingMode: PaddingMode = PaddingMode.FULL,
    val createTitleFolder: Boolean = true,
    val verifySha1: Boolean = true,
    val outputTreeUri: String = "",
    val outputFolderName: String = "",
    val keepScreenAwake: Boolean = true,
    val queue: List<QueueItem> = emptyList(),
    val activeProgress: ConversionProgress? = null,
    val isConverting: Boolean = false,
    val inspectedIso: IsoMetadata? = null,
    val editingIso: IsoMetadata? = null,
    val selectedHistoryRecord: ConversionRecordEntity? = null,
    val historyFilter: HistoryFilter = HistoryFilter.ALL,
    val userMessage: String? = null,
    val isGeneratingTestIso: Boolean = false,
    val validationReport: ValidationReport? = null,
)

class MainViewModel(
    application: Application,
    private val container: AppContainer,
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val historyRecords: StateFlow<List<ConversionRecordEntity>> =
        combine(
            container.historyRepository.allRecords,
            _uiState,
        ) { records, state ->
            when (state.historyFilter) {
                HistoryFilter.ALL -> records
                HistoryFilter.COMPLETED -> records.filter { it.status == ConversionStatus.COMPLETED.name }
                HistoryFilter.CANCELLED -> records.filter { it.status == ConversionStatus.CANCELLED.name }
                HistoryFilter.FAILED -> records.filter { it.status == ConversionStatus.FAILED.name }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val totalHistoryCount: StateFlow<Int> = container.historyRepository.allRecords
        .combine(_uiState) { records, _ -> records.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0,
        )

    private var conversionJob: Job? = null
    private var prefsInitialized = false

    init {
        viewModelScope.launch {
            container.preferencesRepository.preferences.collect { prefs: UserPreferences ->
                _uiState.update { current ->
                    val updated = if (!prefsInitialized) {
                        prefsInitialized = true
                        current.copy(
                            paddingMode = prefs.defaultPaddingMode,
                            outputTreeUri = prefs.outputTreeUri,
                            outputFolderName = prefs.outputFolderName,
                            createTitleFolder = prefs.createTitleFolder,
                            verifySha1 = prefs.verifySha1,
                            keepScreenAwake = prefs.keepScreenAwake,
                        )
                    } else {
                        current.copy(
                            outputTreeUri = prefs.outputTreeUri,
                            outputFolderName = prefs.outputFolderName,
                            createTitleFolder = prefs.createTitleFolder,
                            verifySha1 = prefs.verifySha1,
                            keepScreenAwake = prefs.keepScreenAwake,
                        )
                    }
                    withValidation(updated)
                }
            }
        }
    }

    private fun withValidation(state: MainUiState): MainUiState {
        val iso = state.selectedIso ?: return state.copy(validationReport = null)
        val report = IsoValidator.validate(
            metadata = iso,
            paddingMode = state.paddingMode,
            outputTreeUri = state.outputTreeUri,
            verifySha1 = state.verifySha1,
            context = getApplication(),
        )
        return state.copy(validationReport = report)
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(userMessage = message) }
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _uiState.update { it.copy(historyFilter = filter) }
    }

    fun onIsoSelected(uri: Uri, openInspectorOnly: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isParsingIso = true) }
            try {
                val meta = container.isoParser.parseUri(uri)
                _uiState.update {
                    if (openInspectorOnly) {
                        it.copy(isParsingIso = false, inspectedIso = meta)
                    } else {
                        withValidation(
                            it.copy(
                                isParsingIso = false,
                                selectedIso = meta,
                                selectedTab = AppTab.CONVERT,
                                userMessage = if (meta.isValidXboxMedia) {
                                    "Parsed ${meta.formatType.label}: ${meta.titleName}"
                                } else {
                                    "Loaded raw image (${meta.fileName})"
                                },
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isParsingIso = false,
                        userMessage = "Failed to parse ISO: ${e.message ?: "unknown error"}",
                    )
                }
            }
        }
    }

    fun onIsoAddedDirectlyToQueue(uri: Uri) {
        val state = _uiState.value
        if (state.outputTreeUri.isEmpty()) {
            showMessage("Select an output folder first before queuing.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isParsingIso = true) }
            try {
                val meta = container.isoParser.parseUri(uri)
                enqueueMetadata(meta)
                _uiState.update {
                    it.copy(
                        isParsingIso = false,
                        userMessage = "Queued ${meta.titleName}",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isParsingIso = false,
                        userMessage = "Could not queue ISO: ${e.message ?: "error"}",
                    )
                }
            }
        }
    }

    fun generateDiagnosticTestIso(selectIntoConverter: Boolean = true) {
        if (_uiState.value.isGeneratingTestIso) return
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingTestIso = true) }
            try {
                val uri = DiagnosticIsoGenerator.generateTestIso(getApplication())
                val meta = container.isoParser.parseUri(uri)
                _uiState.update {
                    if (selectIntoConverter) {
                        withValidation(
                            it.copy(
                                isGeneratingTestIso = false,
                                selectedIso = meta,
                                selectedTab = AppTab.CONVERT,
                                userMessage = "Test XDVDFS ISO ready (4.0 MB, Title ID ${meta.titleId})",
                            )
                        )
                    } else {
                        it.copy(
                            isGeneratingTestIso = false,
                            inspectedIso = meta,
                            userMessage = "Generated diagnostic XISO (${meta.titleId})",
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isGeneratingTestIso = false,
                        userMessage = "Test ISO generation failed: ${e.message}",
                    )
                }
            }
        }
    }

    fun onOutputFolderSelected(treeUri: Uri) {
        val displayName = resolveTreeDisplayName(treeUri)
        viewModelScope.launch {
            container.preferencesRepository.setOutputFolder(treeUri.toString(), displayName)
            _uiState.update {
                withValidation(
                    it.copy(
                        outputTreeUri = treeUri.toString(),
                        outputFolderName = displayName,
                        userMessage = "Output folder: $displayName",
                    )
                )
            }
        }
    }

    private fun resolveTreeDisplayName(treeUri: Uri): String {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val tail = docId.substringAfter(':').trim('/')
            if (tail.isNotEmpty()) tail else docId.substringBefore(':').ifEmpty { "Selected Folder" }
        } catch (_: Exception) {
            treeUri.lastPathSegment?.substringAfterLast(':') ?: "Selected Folder"
        }
    }

    fun setPaddingMode(mode: PaddingMode, persistAsDefault: Boolean = false) {
        _uiState.update { withValidation(it.copy(paddingMode = mode)) }
        if (persistAsDefault) {
            viewModelScope.launch { container.preferencesRepository.setDefaultPaddingMode(mode) }
        }
    }

    fun setCreateTitleFolder(enabled: Boolean) {
        _uiState.update { it.copy(createTitleFolder = enabled) }
        viewModelScope.launch { container.preferencesRepository.setCreateTitleFolder(enabled) }
    }

    fun setVerifySha1(enabled: Boolean) {
        _uiState.update { withValidation(it.copy(verifySha1 = enabled)) }
        viewModelScope.launch { container.preferencesRepository.setVerifySha1(enabled) }
    }

    fun setKeepScreenAwake(enabled: Boolean) {
        _uiState.update { it.copy(keepScreenAwake = enabled) }
        viewModelScope.launch { container.preferencesRepository.setKeepScreenAwake(enabled) }
    }

    fun openInspector(metadata: IsoMetadata?) {
        _uiState.update { it.copy(inspectedIso = metadata) }
    }

    fun openMetadataEditor(metadata: IsoMetadata?) {
        _uiState.update { it.copy(editingIso = metadata) }
    }

    fun saveEditedMetadata(
        titleName: String,
        titleId: String,
        mediaId: String,
        discNumber: Int,
        discCount: Int,
    ) {
        val current = _uiState.value.editingIso ?: return
        val cleanTitle = titleName.trim()
        val cleanTitleId = IsoValidator.sanitizeHexInput(titleId)
        val cleanMediaId = IsoValidator.sanitizeHexInput(mediaId)
        val errors = IsoValidator.validateMetadataForm(
            titleName = cleanTitle,
            titleId = cleanTitleId,
            mediaId = cleanMediaId,
            discNumberText = discNumber.toString(),
            discCountText = discCount.toString(),
        )
        if (!errors.isValid) {
            val reason = errors.titleNameError
                ?: errors.titleIdError
                ?: errors.mediaIdError
                ?: errors.discError
                ?: "Invalid metadata."
            showMessage(reason)
            return
        }
        val updated = current.copy(
            titleName = cleanTitle,
            titleId = cleanTitleId,
            mediaId = cleanMediaId,
            discNumber = discNumber,
            discCount = discCount,
        )
        _uiState.update { state ->
            withValidation(
                state.copy(
                    selectedIso = if (state.selectedIso?.sourceUri == current.sourceUri) updated else state.selectedIso,
                    inspectedIso = if (state.inspectedIso?.sourceUri == current.sourceUri) updated else state.inspectedIso,
                    editingIso = null,
                    userMessage = "Updated metadata for ${updated.titleName}",
                )
            )
        }
    }

    fun openHistoryDetail(record: ConversionRecordEntity?) {
        _uiState.update { it.copy(selectedHistoryRecord = record) }
    }

    fun deleteHistoryRecord(id: Long) {
        viewModelScope.launch {
            container.historyRepository.deleteById(id)
            _uiState.update {
                it.copy(
                    selectedHistoryRecord = if (it.selectedHistoryRecord?.id == id) null else it.selectedHistoryRecord,
                    userMessage = "History record removed",
                )
            }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            container.historyRepository.clearAll()
            _uiState.update { it.copy(selectedHistoryRecord = null, userMessage = "History cleared") }
        }
    }

    fun addCurrentToQueue() {
        val state = _uiState.value
        val iso = state.selectedIso ?: run {
            showMessage("Select a source ISO first.")
            return
        }
        val report = IsoValidator.validate(
            metadata = iso,
            paddingMode = state.paddingMode,
            outputTreeUri = state.outputTreeUri,
            verifySha1 = state.verifySha1,
            context = getApplication(),
        )
        _uiState.update { it.copy(validationReport = report) }
        if (!report.canConvert) {
            showMessage(report.firstError?.message ?: "Fix validation errors before queuing.")
            return
        }
        enqueueMetadata(iso)
        val suffix = if (report.warningCount > 0) " (${report.warningCount} warning(s))" else ""
        showMessage("Added ${iso.titleName} to queue$suffix")
    }

    private fun enqueueMetadata(iso: IsoMetadata) {
        val state = _uiState.value
        val item = QueueItem(
            id = UUID.randomUUID().toString(),
            metadata = iso,
            paddingMode = state.paddingMode,
            createTitleFolder = state.createTitleFolder,
            verifySha1 = state.verifySha1,
            outputTreeUri = state.outputTreeUri,
            outputDisplayName = state.outputFolderName.ifEmpty { "Output" },
        )
        _uiState.update { it.copy(queue = it.queue + item) }
    }

    fun removeFromQueue(id: String) {
        _uiState.update { state ->
            state.copy(queue = state.queue.filterNot { it.id == id && it.status != ConversionStatus.CONVERTING })
        }
    }

    fun clearFinishedQueueItems() {
        _uiState.update { state ->
            state.copy(
                queue = state.queue.filter {
                    it.status == ConversionStatus.QUEUED || it.status == ConversionStatus.CONVERTING
                }
            )
        }
    }

    fun startSingleConversion() {
        val state = _uiState.value
        if (state.isConverting) {
            showMessage("A conversion is already running.")
            return
        }
        val iso = state.selectedIso ?: run {
            showMessage("Select a source ISO image first.")
            return
        }
        val report = IsoValidator.validate(
            metadata = iso,
            paddingMode = state.paddingMode,
            outputTreeUri = state.outputTreeUri,
            verifySha1 = state.verifySha1,
            context = getApplication(),
        )
        _uiState.update { it.copy(validationReport = report) }
        if (!report.canConvert) {
            showMessage(report.firstError?.message ?: "Fix validation errors before converting.")
            return
        }

        val item = QueueItem(
            id = UUID.randomUUID().toString(),
            metadata = iso,
            paddingMode = state.paddingMode,
            createTitleFolder = state.createTitleFolder,
            verifySha1 = state.verifySha1,
            outputTreeUri = state.outputTreeUri,
            outputDisplayName = state.outputFolderName.ifEmpty { "Output" },
        )
        _uiState.update { it.copy(queue = listOf(item) + it.queue.filter { q -> q.status != ConversionStatus.QUEUED }) }
        startBatchQueue(fromItemId = item.id)
    }

    fun startBatchQueue(fromItemId: String? = null) {
        if (_uiState.value.isConverting) return
        val hasQueued = _uiState.value.queue.any { it.status == ConversionStatus.QUEUED }
        if (!hasQueued) {
            showMessage("No queued ISO files to convert.")
            return
        }

        conversionJob = viewModelScope.launch {
            _uiState.update { it.copy(isConverting = true) }
            while (true) {
                val nextItem = if (fromItemId != null) {
                    _uiState.value.queue.firstOrNull { it.id == fromItemId && it.status == ConversionStatus.QUEUED }
                        ?: _uiState.value.queue.firstOrNull { it.status == ConversionStatus.QUEUED }
                } else {
                    _uiState.value.queue.firstOrNull { it.status == ConversionStatus.QUEUED }
                } ?: break

                val itemReport = IsoValidator.validate(
                    metadata = nextItem.metadata,
                    paddingMode = nextItem.paddingMode,
                    outputTreeUri = nextItem.outputTreeUri,
                    verifySha1 = nextItem.verifySha1,
                    context = getApplication(),
                )
                if (!itemReport.canConvert) {
                    val reason = itemReport.firstError?.message ?: "Pre-flight validation failed."
                    updateQueueItem(nextItem.id) {
                        it.copy(
                            status = ConversionStatus.FAILED,
                            progressFraction = 0f,
                            errorMessage = reason,
                        )
                    }
                    container.historyRepository.insert(
                        ConversionRecordEntity(
                            titleName = nextItem.metadata.titleName,
                            fileName = nextItem.metadata.fileName,
                            titleId = nextItem.metadata.titleId,
                            mediaId = nextItem.metadata.mediaId,
                            discNumber = nextItem.metadata.discNumber,
                            discCount = nextItem.metadata.discCount,
                            formatLabel = nextItem.metadata.formatType.label,
                            paddingMode = nextItem.paddingMode.label,
                            status = ConversionStatus.FAILED.name,
                            originalBytes = nextItem.metadata.fileSize,
                            outputGodBytes = 0L,
                            partCount = 0,
                            hashedBlocks = 0L,
                            durationMs = 1L,
                            averageSpeedBytesPerSec = 0L,
                            rootHashHex = "",
                            outputPathSummary = nextItem.outputDisplayName,
                            errorMessage = reason,
                        )
                    )
                    showMessage("Skipped ${nextItem.metadata.titleName}: $reason")
                    continue
                }

                updateQueueItem(nextItem.id) { it.copy(status = ConversionStatus.CONVERTING, progressFraction = 0f) }

                val result = container.godConverter.convert(
                    jobId = nextItem.id,
                    metadata = nextItem.metadata,
                    paddingMode = nextItem.paddingMode,
                    outputTreeUri = Uri.parse(nextItem.outputTreeUri),
                    createTitleFolder = nextItem.createTitleFolder,
                    verifySha1 = nextItem.verifySha1,
                    onProgress = { progress ->
                        _uiState.update { it.copy(activeProgress = progress) }
                        updateQueueItem(nextItem.id) { q ->
                            q.copy(
                                status = progress.status,
                                progressFraction = progress.fraction,
                            )
                        }
                    },
                )

                val warningSummary = if (result.integrityWarnings.isNotEmpty() && result.errorMessage.isEmpty()) {
                    result.integrityWarnings.joinToString(" | ")
                } else {
                    result.errorMessage
                }

                updateQueueItem(nextItem.id) {
                    it.copy(
                        status = result.status,
                        progressFraction = if (result.status == ConversionStatus.COMPLETED) 1f else it.progressFraction,
                        errorMessage = warningSummary,
                    )
                }

                container.historyRepository.insert(
                    ConversionRecordEntity(
                        titleName = nextItem.metadata.titleName,
                        fileName = nextItem.metadata.fileName,
                        titleId = nextItem.metadata.titleId,
                        mediaId = nextItem.metadata.mediaId,
                        discNumber = nextItem.metadata.discNumber,
                        discCount = nextItem.metadata.discCount,
                        formatLabel = nextItem.metadata.formatType.label,
                        paddingMode = nextItem.paddingMode.label,
                        status = result.status.name,
                        originalBytes = nextItem.metadata.fileSize,
                        outputGodBytes = result.outputGodBytes,
                        partCount = result.partCount,
                        hashedBlocks = result.hashedBlocks,
                        durationMs = result.durationMs,
                        averageSpeedBytesPerSec = result.averageSpeedBytesPerSec,
                        rootHashHex = result.rootHashHex,
                        outputPathSummary = result.outputPathSummary,
                        errorMessage = warningSummary,
                    )
                )

                if (result.status == ConversionStatus.COMPLETED && result.integrityWarnings.isNotEmpty()) {
                    showMessage("Converted with ${result.integrityWarnings.size} integrity warning(s).")
                }

                if (result.status == ConversionStatus.CANCELLED) {
                    break
                }
            }
            _uiState.update { it.copy(isConverting = false) }
        }
    }

    fun cancelActiveConversion() {
        conversionJob?.cancel()
    }

    fun dismissActiveProgress() {
        if (!_uiState.value.isConverting) {
            _uiState.update { it.copy(activeProgress = null) }
        }
    }

    private fun updateQueueItem(id: String, transform: (QueueItem) -> QueueItem) {
        _uiState.update { state ->
            state.copy(queue = state.queue.map { if (it.id == id) transform(it) else it })
        }
    }

    class Factory(
        private val application: Application,
        private val container: AppContainer,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(application, container) as T
        }
    }
}
