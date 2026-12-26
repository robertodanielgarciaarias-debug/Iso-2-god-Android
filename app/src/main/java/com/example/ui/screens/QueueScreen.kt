package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ConversionStatus
import com.example.core.Formatters
import com.example.core.QueueItem
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.MonoBadge
import com.example.ui.components.PanelCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.PhosphorEmerald
import com.example.ui.theme.SignalRed

@Composable
fun QueueScreen(
    queue: List<QueueItem>,
    isConverting: Boolean,
    onAddIsoToQueue: () -> Unit,
    onStartBatch: () -> Unit,
    onCancel: () -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val queuedCount = queue.count { it.status == ConversionStatus.QUEUED }
    val finishedCount = queue.count {
        it.status == ConversionStatus.COMPLETED ||
            it.status == ConversionStatus.CANCELLED ||
            it.status == ConversionStatus.FAILED
    }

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
                        text = "Batch Queue",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = if (queue.isEmpty()) "Ready for sequential ISO jobs"
                        else "$queuedCount pending • ${queue.size} total",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (finishedCount > 0) {
                    TextButton(
                        onClick = onClearCompleted,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("clear_done_queue_button"),
                    ) {
                        Text(stringResource(R.string.action_clear_completed))
                    }
                }
            }

            if (queue.isEmpty()) {
                EmptyArtworkState(
                    title = stringResource(R.string.label_empty_queue_title),
                    description = stringResource(R.string.label_empty_queue_desc),
                    actionLabel = "Add ISO to Queue",
                    actionIcon = Icons.Outlined.Add,
                    onAction = onAddIsoToQueue,
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = if (isConverting) onCancel else onStartBatch,
                        enabled = isConverting || queuedCount > 0,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isConverting) SignalRed else MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("queue_primary_action_button"),
                    ) {
                        Icon(
                            imageVector = if (isConverting) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isConverting) "Stop Batch" else stringResource(R.string.action_start_batch))
                    }
                    OutlinedButton(
                        onClick = onAddIsoToQueue,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("queue_add_iso_button"),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add ISO")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items = queue, key = { it.id }) { item ->
                        QueueItemCard(
                            item = item,
                            onRemove = { onRemoveItem(item.id) },
                        )
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun QueueItemCard(
    item: QueueItem,
    onRemove: () -> Unit,
) {
    val estimate = item.metadata.estimateGod(item.paddingMode)
    val accent = when (item.status) {
        ConversionStatus.COMPLETED -> PhosphorEmerald
        ConversionStatus.CONVERTING -> CyberCyan
        ConversionStatus.FAILED -> SignalRed
        else -> MaterialTheme.colorScheme.outline
    }

    PanelCard(borderColor = accent.copy(alpha = if (item.status == ConversionStatus.QUEUED) 1f else 0.45f)) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.metadata.titleName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${item.metadata.titleId} • ${Formatters.formatBytes(estimate.totalGodBytes)} • ${item.outputDisplayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (item.status != ConversionStatus.CONVERTING) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.testTag("remove_queue_item_${item.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_remove_queue),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(item.status)
                MonoBadge(text = item.metadata.formatType.label)
                MonoBadge(text = "TRIM: ${item.paddingMode.label.uppercase()}")
            }
            if (item.status == ConversionStatus.CONVERTING || item.progressFraction > 0f) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { item.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = if (item.status == ConversionStatus.COMPLETED) PhosphorEmerald else CyberCyan,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
            if (item.errorMessage.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = item.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = SignalRed,
                )
            }
        }
    }
}
