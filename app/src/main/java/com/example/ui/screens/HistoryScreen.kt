package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ConversionStatus
import com.example.core.Formatters
import com.example.data.ConversionRecordEntity
import com.example.ui.HistoryFilter
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.MonoBadge
import com.example.ui.components.PanelCard
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryStat
import com.example.ui.theme.PhosphorEmerald
import com.example.ui.theme.SignalRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    records: List<ConversionRecordEntity>,
    totalCount: Int,
    selectedFilter: HistoryFilter,
    selectedRecord: ConversionRecordEntity?,
    onSelectFilter: (HistoryFilter) -> Unit,
    onSelectRecord: (ConversionRecordEntity?) -> Unit,
    onDeleteRecord: (Long) -> Unit,
    onClearAll: () -> Unit,
    onGoConvert: () -> Unit,
    onCopyMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalSaved = records
        .filter { it.status == ConversionStatus.COMPLETED.name }
        .sumOf { (it.originalBytes - it.outputGodBytes).coerceAtLeast(0L) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "History",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = if (totalCount == 0) "Local conversion archive"
                        else "$totalCount record(s) • ${Formatters.formatBytes(totalSaved)} saved",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (totalCount > 0) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("clear_all_history_button"),
                    ) {
                        Text("Clear All")
                    }
                }
            }

            if (totalCount > 0) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(HistoryFilter.entries) { filter ->
                        FilterChip(
                            selected = filter == selectedFilter,
                            onClick = { onSelectFilter(filter) },
                            label = { Text(filter.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("history_filter_${filter.name.lowercase()}"),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (records.isEmpty()) {
                EmptyArtworkState(
                    title = stringResource(R.string.label_empty_history_title),
                    description = if (totalCount > 0) {
                        "No entries match the current filter. Switch filters to see all records."
                    } else {
                        stringResource(R.string.label_empty_history_desc)
                    },
                    actionLabel = if (totalCount > 0) "Show All" else "Convert an ISO",
                    actionIcon = Icons.Outlined.Album,
                    onAction = {
                        if (totalCount > 0) onSelectFilter(HistoryFilter.ALL) else onGoConvert()
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items = records, key = { it.id }) { record ->
                        HistoryRecordCard(
                            record = record,
                            onClick = { onSelectRecord(record) },
                        )
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }

    if (selectedRecord != null) {
        HistoryDetailSheet(
            record = selectedRecord,
            onCopyHash = onCopyMessage,
            onDelete = { onDeleteRecord(selectedRecord.id) },
            onDismiss = { onSelectRecord(null) },
        )
    }
}

@Composable
private fun HistoryRecordCard(
    record: ConversionRecordEntity,
    onClick: () -> Unit,
) {
    val status = ConversionStatus.entries.firstOrNull { it.name == record.status } ?: ConversionStatus.COMPLETED
    val savedBytes = (record.originalBytes - record.outputGodBytes).coerceAtLeast(0L)
    val dateStr = SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(record.timestampMs))

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("history_card_${record.id}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = record.titleName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                StatusPill(status)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoBadge(text = record.titleId, contentColor = MaterialTheme.colorScheme.primary)
                MonoBadge(text = record.formatLabel)
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TelemetryStat(
                    "Size",
                    "${Formatters.formatBytes(record.originalBytes)} → ${Formatters.formatBytes(record.outputGodBytes)}",
                    modifier = Modifier.weight(1.4f),
                )
                TelemetryStat(
                    "Saved",
                    if (status == ConversionStatus.COMPLETED && savedBytes > 0) Formatters.formatBytes(savedBytes) else "--",
                    valueColor = if (savedBytes > 0) PhosphorEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.7f),
                )
                TelemetryStat(
                    "Time",
                    Formatters.formatDurationMs(record.durationMs),
                    modifier = Modifier.weight(0.6f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryDetailSheet(
    record: ConversionRecordEntity,
    onCopyHash: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val status = ConversionStatus.entries.firstOrNull { it.name == record.status } ?: ConversionStatus.COMPLETED

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.titleName,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = record.fileName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusPill(status)
            }

            Spacer(modifier = Modifier.height(14.dp))
            PanelCard(backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailRow("Title ID", record.titleId)
                    DetailRow("Media ID", record.mediaId)
                    DetailRow("Disc", "${record.discNumber} / ${record.discCount}")
                    DetailRow("Padding Mode", record.paddingMode)
                    DetailRow("Parts Written", "${record.partCount} Data file(s)")
                    DetailRow("Avg Speed", Formatters.formatSpeed(record.averageSpeedBytesPerSec))
                    DetailRow("SHA-1 Blocks", record.hashedBlocks.toString())
                    DetailRow("Output Path", record.outputPathSummary)
                }
            }

            if (record.rootHashHex.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ROOT SHA-1",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = record.rootHashHex,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("GOD Root SHA-1", record.rootHashHex))
                                onCopyHash("Root SHA-1 copied to clipboard")
                            },
                            modifier = Modifier.testTag("copy_hash_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_hash),
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (record.errorMessage.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = record.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = SignalRed,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 16.dp),
                color = MaterialTheme.colorScheme.outline,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("delete_history_record_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_record),
                        tint = SignalRed,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete", color = SignalRed)
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
