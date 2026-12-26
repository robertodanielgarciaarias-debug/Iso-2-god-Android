package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.core.IsoMetadata
import com.example.core.IsoValidator
import com.example.core.PaddingMode
import com.example.core.ValidationReport
import com.example.core.ValidationSeverity
import com.example.ui.theme.PhosphorEmerald
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalRed
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IsoInspectorSheet(
    metadata: IsoMetadata,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
    validationReport: ValidationReport? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
                        text = metadata.titleName,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = metadata.fileName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                MonoBadge(
                    text = metadata.formatType.label,
                    containerColor = if (metadata.isValidXboxMedia) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                    contentColor = if (metadata.isValidXboxMedia) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    },
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (metadata.isValidXboxMedia) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                        }
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = if (metadata.isValidXboxMedia) Icons.Outlined.Verified else Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = if (metadata.isValidXboxMedia) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    },
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = metadata.diagnosticNote.ifEmpty { "Parsed ISO metadata ready for packaging." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "EXECUTION INFO",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))

            InspectorKeyValue("Title ID", metadata.titleId)
            InspectorKeyValue("Media ID", metadata.mediaId)
            InspectorKeyValue("Savegame ID", metadata.savegameId)
            InspectorKeyValue("Version / Base", "${metadata.versionHex} / ${metadata.baseVersionHex}")
            InspectorKeyValue("Disc", "${metadata.discNumber} of ${metadata.discCount}")
            InspectorKeyValue("Container Name", metadata.godContainerName())

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outline,
            )

            Text(
                text = "VOLUME & TRIMMING",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            InspectorKeyValue(
                "Partition Offset",
                "0x${metadata.gamePartitionOffset.toString(16).uppercase(Locale.US)}",
            )
            InspectorKeyValue("Raw ISO Size", Formatters.formatBytes(metadata.fileSize))
            InspectorKeyValue("Used XDVDFS End", Formatters.formatBytes(metadata.usedDataEndOffset))
            InspectorKeyValue("Root Dir Sector", "${metadata.rootDirSector} (${metadata.rootDirSize} B)")
            InspectorKeyValue("Entries", "${metadata.totalFiles} files • ${metadata.totalDirectories} dirs")

            val fullEst = metadata.estimateGod(PaddingMode.FULL)
            InspectorKeyValue(
                "Full Trim Est.",
                "${Formatters.formatBytes(fullEst.totalGodBytes)} (${fullEst.partCount} part(s))",
            )
            if (metadata.truncatedEntryCount > 0 || metadata.directoryReadFailures > 0) {
                InspectorKeyValue(
                    "Truncated / Read Err",
                    "${metadata.truncatedEntryCount} / ${metadata.directoryReadFailures}",
                )
            }

            if (validationReport != null && validationReport.issues.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outline,
                )
                Text(
                    text = "INTEGRITY CHECKS (${validationReport.issues.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                validationReport.issues.forEach { issue ->
                    val (tint, icon) = when (issue.severity) {
                        ValidationSeverity.ERROR -> SignalRed to Icons.Outlined.ErrorOutline
                        ValidationSeverity.WARNING -> SignalAmber to Icons.Outlined.WarningAmber
                        ValidationSeverity.PASS -> PhosphorEmerald to Icons.Outlined.CheckCircle
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = issue.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = tint,
                            )
                            Text(
                                text = issue.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (metadata.sampleEntries.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outline,
                )
                Text(
                    text = "XDVDFS ROOT ENTRIES (${metadata.sampleEntries.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                metadata.sampleEntries.take(12).forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (entry.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                            contentDescription = null,
                            tint = if (entry.isDirectory) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = entry.path,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = Formatters.formatBytes(entry.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("inspector_edit_button"),
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Edit IDs")
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("inspector_close_button"),
                ) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
private fun InspectorKeyValue(key: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditMetadataSheet(
    metadata: IsoMetadata,
    onSave: (String, String, String, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var titleName by remember(metadata) { mutableStateOf(metadata.titleName) }
    var titleId by remember(metadata) { mutableStateOf(metadata.titleId) }
    var mediaId by remember(metadata) { mutableStateOf(metadata.mediaId) }
    var discNumber by remember(metadata) { mutableStateOf(metadata.discNumber.toString()) }
    var discCount by remember(metadata) { mutableStateOf(metadata.discCount.toString()) }

    val formErrors = remember(titleName, titleId, mediaId, discNumber, discCount) {
        IsoValidator.validateMetadataForm(
            titleName = titleName,
            titleId = titleId,
            mediaId = mediaId,
            discNumberText = discNumber,
            discCountText = discCount,
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Edit GOD Header Metadata",
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text = "Override the embedded title name, strict 8-digit hex IDs (0-9, A-F), or disc numbering written into the LIVE header.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = titleName,
                onValueChange = { titleName = it.take(64) },
                label = { Text("Title Name") },
                isError = formErrors.titleNameError != null,
                supportingText = formErrors.titleNameError?.let { err -> { Text(err) } },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_title_name_input"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = titleId,
                    onValueChange = { v -> titleId = IsoValidator.sanitizeHexInput(v) },
                    label = { Text("Title ID (Hex)") },
                    isError = formErrors.titleIdError != null,
                    supportingText = formErrors.titleIdError?.let { err -> { Text(err) } },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_title_id_input"),
                )
                OutlinedTextField(
                    value = mediaId,
                    onValueChange = { v -> mediaId = IsoValidator.sanitizeHexInput(v) },
                    label = { Text("Media ID (Hex)") },
                    isError = formErrors.mediaIdError != null,
                    supportingText = formErrors.mediaIdError?.let { err -> { Text(err) } },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_media_id_input"),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = discNumber,
                    onValueChange = { v -> discNumber = v.filter { it.isDigit() }.take(1) },
                    label = { Text("Disc #") },
                    isError = formErrors.discError != null,
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_disc_number_input"),
                )
                OutlinedTextField(
                    value = discCount,
                    onValueChange = { v -> discCount = v.filter { it.isDigit() }.take(1) },
                    label = { Text("Total Discs") },
                    isError = formErrors.discError != null,
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_disc_count_input"),
                )
            }
            if (formErrors.discError != null) {
                Text(
                    text = formErrors.discError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        onSave(
                            titleName,
                            titleId,
                            mediaId,
                            discNumber.toIntOrNull() ?: 0,
                            discCount.toIntOrNull() ?: 0,
                        )
                    },
                    enabled = formErrors.isValid,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("edit_metadata_save_button"),
                ) {
                    Text("Save Metadata")
                }
            }
        }
    }
}
