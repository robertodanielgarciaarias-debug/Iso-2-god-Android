package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.ConversionProgress
import com.example.core.ConversionStatus
import com.example.core.Formatters
import com.example.core.IsoMetadata
import com.example.core.PaddingMode
import com.example.core.ValidationReport
import com.example.core.ValidationSeverity
import com.example.ui.MainUiState
import com.example.ui.components.MonoBadge
import com.example.ui.components.PanelCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedProgressRing
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryStat
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.PhosphorEmerald
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalRed

@Composable
fun ConvertScreen(
    state: MainUiState,
    onPickIso: () -> Unit,
    onPickOutputFolder: () -> Unit,
    onSelectPaddingMode: (PaddingMode) -> Unit,
    onToggleTitleFolder: (Boolean) -> Unit,
    onToggleVerifySha1: (Boolean) -> Unit,
    onInspectIso: (IsoMetadata) -> Unit,
    onEditIso: (IsoMetadata) -> Unit,
    onConvertNow: () -> Unit,
    onAddToQueue: () -> Unit,
    onCancelConversion: () -> Unit,
    onDismissProgress: () -> Unit,
    onGenerateTestIso: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                HeroBannerCard(
                    isConverting = state.isConverting,
                    isReady = state.selectedIso != null && state.outputTreeUri.isNotEmpty(),
                    queuePending = state.queue.count { it.status == ConversionStatus.QUEUED },
                )
            }

            item {
                AnimatedVisibility(
                    visible = state.activeProgress != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    state.activeProgress?.let { progress ->
                        LiveProgressCard(
                            progress = progress,
                            isActive = state.isConverting,
                            onCancel = onCancelConversion,
                            onDismiss = onDismissProgress,
                        )
                    }
                }
            }

            item {
                SourceIsoCard(
                    iso = state.selectedIso,
                    isParsing = state.isParsingIso,
                    isGeneratingTestIso = state.isGeneratingTestIso,
                    paddingMode = state.paddingMode,
                    onPickIso = onPickIso,
                    onInspect = onInspectIso,
                    onEdit = onEditIso,
                    onGenerateTestIso = onGenerateTestIso,
                )
            }

            item {
                AnimatedVisibility(
                    visible = state.validationReport != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    state.validationReport?.let { report ->
                        ValidationSummaryCard(report = report)
                    }
                }
            }

            item {
                OutputConfigCard(
                    selectedIso = state.selectedIso,
                    outputFolderName = state.outputFolderName,
                    hasOutputUri = state.outputTreeUri.isNotEmpty(),
                    paddingMode = state.paddingMode,
                    createTitleFolder = state.createTitleFolder,
                    verifySha1 = state.verifySha1,
                    onPickOutputFolder = onPickOutputFolder,
                    onSelectPaddingMode = onSelectPaddingMode,
                    onToggleTitleFolder = onToggleTitleFolder,
                    onToggleVerifySha1 = onToggleVerifySha1,
                )
            }

            item {
                val canConvert = state.selectedIso != null &&
                    state.outputTreeUri.isNotEmpty() &&
                    (state.validationReport?.canConvert != false) &&
                    !state.isConverting
                PrimaryActionRow(
                    canStart = canConvert,
                    isConverting = state.isConverting,
                    onConvertNow = onConvertNow,
                    onAddToQueue = onAddToQueue,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun HeroBannerCard(
    isConverting: Boolean,
    isReady: Boolean,
    queuePending: Int,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_hero_disc_1798253197609)
    } else {
        null
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 7.8f),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = R.drawable.img_hero_disc_1798253197609,
                contentDescription = stringResource(R.string.cd_hero_banner),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xEE080C0A),
                            0.55f to Color(0xB8080C0A),
                            1.0f to Color(0x28080C0A),
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val dotColor = when {
                        isConverting -> CyberCyan
                        isReady -> PhosphorEmerald
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val statusLabel = when {
                        isConverting -> "PACKAGING SVOD"
                        isReady -> "READY TO CONVERT"
                        else -> "SAF • ZERO PERMISSIONS"
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xCC0B0F0D),
                        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = dotColor,
                            )
                        }
                    }
                    if (queuePending > 0) {
                        MonoBadge(
                            text = "$queuePending QUEUED",
                            containerColor = Color(0xCC0B0F0D),
                            contentColor = MaterialTheme.colorScheme.primary,
                            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                        )
                    }
                }

                Column {
                    Text(
                        text = "ISO2GOD",
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Xbox 360 ISO → Games on Demand",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceIsoCard(
    iso: IsoMetadata?,
    isParsing: Boolean,
    isGeneratingTestIso: Boolean,
    paddingMode: PaddingMode,
    onPickIso: () -> Unit,
    onInspect: (IsoMetadata) -> Unit,
    onEdit: (IsoMetadata) -> Unit,
    onGenerateTestIso: () -> Unit,
) {
    PanelCard {
        Column {
            SectionHeader(
                stepTag = "01",
                title = stringResource(R.string.label_source_iso),
                trailing = if (iso != null) {
                    {
                        TextButton(
                            onClick = onPickIso,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("change_iso_button"),
                        ) {
                            Text(stringResource(R.string.action_change_iso))
                        }
                    }
                } else null,
            )
            Spacer(modifier = Modifier.height(12.dp))

            when {
                isParsing -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Scanning XDVDFS & XEX2 headers…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                iso == null -> {
                    Text(
                        text = "Pick an Xbox 360 .iso image to inspect Title ID, Media ID, XGD partition offset, and trim savings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onPickIso,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("select_iso_button"),
                        ) {
                            Icon(Icons.Outlined.Album, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_select_iso))
                        }
                        OutlinedButton(
                            onClick = onGenerateTestIso,
                            enabled = !isGeneratingTestIso,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("quick_test_iso_button"),
                        ) {
                            if (isGeneratingTestIso) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test ISO")
                            }
                        }
                    }
                }

                else -> {
                    val est = iso.estimateGod(paddingMode)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Surface(
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Album,
                                    contentDescription = stringResource(R.string.cd_disc_icon),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = iso.titleName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = iso.fileName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MonoBadge(
                                    text = iso.formatType.label,
                                    containerColor = if (iso.isValidXboxMedia) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    },
                                    contentColor = if (iso.isValidXboxMedia) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    },
                                )
                                MonoBadge(text = "DISC ${iso.discNumber}/${iso.discCount}")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TelemetryStat("Title ID", iso.titleId, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        TelemetryStat("Media ID", iso.mediaId, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        TelemetryStat("ISO Size", Formatters.formatBytes(iso.fileSize), modifier = Modifier.weight(1f))
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    val ratio = if (iso.fileSize > 0) {
                        (est.totalGodBytes.toFloat() / iso.fileSize.toFloat()).coerceIn(0.04f, 1f)
                    } else 1f
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .padding(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Est. GOD: ${Formatters.formatBytes(est.totalGodBytes)} (${est.partCount} part${if (est.partCount == 1) "" else "s"})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (est.savedBytes > 0) {
                                    "-${String.format(java.util.Locale.US, "%.0f%%", est.savedPercent)}"
                                } else "0% trim",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (est.savedBytes > 0) PhosphorEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = PhosphorEmerald,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onInspect(iso) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("inspect_iso_button"),
                        ) {
                            Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_inspect))
                        }
                        OutlinedButton(
                            onClick = { onEdit(iso) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("edit_iso_button"),
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Edit IDs")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputConfigCard(
    selectedIso: IsoMetadata?,
    outputFolderName: String,
    hasOutputUri: Boolean,
    paddingMode: PaddingMode,
    createTitleFolder: Boolean,
    verifySha1: Boolean,
    onPickOutputFolder: () -> Unit,
    onSelectPaddingMode: (PaddingMode) -> Unit,
    onToggleTitleFolder: (Boolean) -> Unit,
    onToggleVerifySha1: (Boolean) -> Unit,
) {
    PanelCard {
        Column {
            SectionHeader(
                stepTag = "02",
                title = stringResource(R.string.label_output_config),
            )
            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clickable(onClick = onPickOutputFolder)
                    .testTag("select_output_folder_button"),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    1.dp,
                    if (hasOutputUri) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outline,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = stringResource(R.string.cd_folder_icon),
                        tint = if (hasOutputUri) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasOutputUri) outputFolderName.ifEmpty { "Selected Folder" } else "Choose Output Folder",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (hasOutputUri) {
                                val pathSuffix = selectedIso?.let {
                                    if (createTitleFolder) "${it.titleId}/00007000/" else "${it.godContainerName()}.data/"
                                } ?: "Persisted SAF directory"
                                pathSuffix
                            } else {
                                "Tap to grant folder access via SAF"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (hasOutputUri) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.label_padding_mode).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaddingMode.entries.forEach { mode ->
                    val selected = mode == paddingMode
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clickable { onSelectPaddingMode(mode) }
                            .testTag("padding_mode_${mode.name.lowercase()}"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = paddingMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(4.dp))

            CompactSwitchRow(
                title = "Organize in <TitleID>/00007000/",
                subtitle = "Ready for Xbox 360 Content folder layout",
                checked = createTitleFolder,
                onCheckedChange = onToggleTitleFolder,
                testTag = "toggle_title_folder",
            )
            CompactSwitchRow(
                title = "Compute SVOD SHA-1 Hash Tables",
                subtitle = "Populates L0, L1, and header integrity hashes",
                checked = verifySha1,
                onCheckedChange = onToggleVerifySha1,
                testTag = "toggle_verify_sha1",
            )
        }
    }
}

@Composable
private fun CompactSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable { onCheckedChange(!checked) }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
private fun PrimaryActionRow(
    canStart: Boolean,
    isConverting: Boolean,
    onConvertNow: () -> Unit,
    onAddToQueue: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onConvertNow,
            enabled = canStart,
            modifier = Modifier
                .weight(1f)
                .height(56.dp)
                .testTag("convert_now_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Icon(
                imageVector = if (isConverting) Icons.Outlined.VerifiedUser else Icons.Outlined.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isConverting) "Converting…" else stringResource(R.string.action_convert_now),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        OutlinedButton(
            onClick = onAddToQueue,
            enabled = canStart,
            modifier = Modifier
                .height(56.dp)
                .testTag("add_to_queue_button"),
            shape = RoundedCornerShape(14.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.PlaylistAdd,
                contentDescription = stringResource(R.string.action_add_to_queue),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun LiveProgressCard(
    progress: ConversionProgress,
    isActive: Boolean,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showLogs by remember { mutableStateOf(true) }
    val accent = when (progress.status) {
        ConversionStatus.COMPLETED -> PhosphorEmerald
        ConversionStatus.FAILED -> SignalRed
        ConversionStatus.CANCELLED -> SignalAmber
        else -> CyberCyan
    }

    PanelCard(
        borderColor = accent.copy(alpha = 0.5f),
        backgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SegmentedProgressRing(
                    progress = progress.fraction,
                    color = accent,
                    size = 66.dp,
                    strokeWidth = 6.dp,
                ) {
                    Text(
                        text = "${progress.percent}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = accent,
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(progress.status)
                        Text(
                            text = "Data ${progress.currentPart}/${progress.totalParts}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = progress.titleName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${Formatters.formatBytes(progress.bytesProcessed)} / ${Formatters.formatBytes(progress.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isActive) {
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("cancel_conversion_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Stop,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = SignalRed,
                        )
                    }
                } else {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("dismiss_progress_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TelemetryStat("Speed", Formatters.formatSpeed(progress.speedBytesPerSec), accent, Modifier.weight(1f))
                TelemetryStat("ETA", Formatters.formatEta(progress.etaSeconds), modifier = Modifier.weight(1f))
                TelemetryStat("SHA-1 Blks", progress.hashedBlocks.toString(), modifier = Modifier.weight(1f))
            }

            if (progress.errorMessage.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = progress.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = SignalRed,
                )
            }

            if (progress.integrityWarnings.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = SignalAmber,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "INTEGRITY WARNINGS (${progress.integrityWarnings.size})",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = SignalAmber,
                        )
                    }
                    progress.integrityWarnings.forEach { warn ->
                        Text(
                            text = "• $warn",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (progress.logs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showLogs = !showLogs }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Terminal,
                            contentDescription = stringResource(R.string.cd_toggle_log),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "LIVE LOG (${progress.logs.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = if (showLogs) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = showLogs) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        progress.logs.takeLast(6).forEach { line ->
                            Text(
                                text = "> $line",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ValidationSummaryCard(report: ValidationReport) {
    var expanded by remember(report.overallSeverity, report.errorCount, report.warningCount) {
        mutableStateOf(report.errorCount > 0 || report.warningCount > 0)
    }
    val (accent, badgeText, headerIcon) = when (report.overallSeverity) {
        ValidationSeverity.ERROR -> Triple(SignalRed, "BLOCKED (${report.errorCount})", Icons.Outlined.ErrorOutline)
        ValidationSeverity.WARNING -> Triple(SignalAmber, "WARNINGS (${report.warningCount})", Icons.Outlined.WarningAmber)
        ValidationSeverity.PASS -> Triple(PhosphorEmerald, "CHECKS PASSED", Icons.Outlined.CheckCircle)
    }

    PanelCard(
        borderColor = accent.copy(alpha = 0.45f),
        backgroundColor = MaterialTheme.colorScheme.surface,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable { expanded = !expanded }
                    .testTag("validation_summary_toggle"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = headerIcon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pre-flight Validation",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${report.passCount} pass • ${report.warningCount} warn • ${report.errorCount} error",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MonoBadge(
                    text = badgeText,
                    containerColor = accent.copy(alpha = 0.14f),
                    contentColor = accent,
                    borderColor = accent.copy(alpha = 0.35f),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    report.issues.forEach { issue ->
                        val (issueColor, issueIcon) = when (issue.severity) {
                            ValidationSeverity.ERROR -> SignalRed to Icons.Outlined.ErrorOutline
                            ValidationSeverity.WARNING -> SignalAmber to Icons.Outlined.WarningAmber
                            ValidationSeverity.PASS -> PhosphorEmerald to Icons.Outlined.CheckCircle
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = issueIcon,
                                contentDescription = null,
                                tint = issueColor,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = issue.title,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = issueColor,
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
            }
        }
    }
}

