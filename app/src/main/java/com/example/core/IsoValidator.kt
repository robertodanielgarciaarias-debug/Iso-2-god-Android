package com.example.core

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.util.Locale

enum class ValidationSeverity {
    PASS,
    WARNING,
    ERROR,
}

data class ValidationIssue(
    val code: String,
    val title: String,
    val message: String,
    val severity: ValidationSeverity,
)

data class ValidationReport(
    val issues: List<ValidationIssue>,
    val estimatedOutputBytes: Long = 0L,
    val availableStorageBytes: Long? = null,
) {
    val errorCount: Int
        get() = issues.count { it.severity == ValidationSeverity.ERROR }

    val warningCount: Int
        get() = issues.count { it.severity == ValidationSeverity.WARNING }

    val passCount: Int
        get() = issues.count { it.severity == ValidationSeverity.PASS }

    val canConvert: Boolean
        get() = errorCount == 0

    val overallSeverity: ValidationSeverity
        get() = when {
            errorCount > 0 -> ValidationSeverity.ERROR
            warningCount > 0 -> ValidationSeverity.WARNING
            else -> ValidationSeverity.PASS
        }

    val firstError: ValidationIssue?
        get() = issues.firstOrNull { it.severity == ValidationSeverity.ERROR }
}

data class MetadataFormErrors(
    val titleNameError: String? = null,
    val titleIdError: String? = null,
    val mediaIdError: String? = null,
    val discError: String? = null,
) {
    val isValid: Boolean
        get() = titleNameError == null &&
            titleIdError == null &&
            mediaIdError == null &&
            discError == null
}

object IsoValidator {

    private val HEX_8_REGEX = Regex("^[0-9A-Fa-f]{8}$")
    private const val ZERO_ID = "00000000"
    private const val SAFETY_MARGIN_BYTES = 16L * 1024L * 1024L // 16 MB buffer for filesystem overhead

    fun isValidHexId(value: String): Boolean = HEX_8_REGEX.matches(value.trim())

    fun sanitizeHexInput(raw: String, maxLen: Int = 8): String {
        return raw.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            .uppercase(Locale.US)
            .take(maxLen)
    }

    fun validateMetadataForm(
        titleName: String,
        titleId: String,
        mediaId: String,
        discNumberText: String,
        discCountText: String,
    ): MetadataFormErrors {
        val cleanTitle = titleName.trim()
        val titleError = when {
            cleanTitle.isEmpty() -> "Title name is required."
            cleanTitle.length > 64 -> "Maximum 64 characters."
            else -> null
        }

        val cleanTitleId = titleId.trim().uppercase(Locale.US)
        val titleIdErr = when {
            cleanTitleId.isEmpty() -> "Title ID is required."
            cleanTitleId.length != 8 -> "Must be exactly 8 hex digits."
            !HEX_8_REGEX.matches(cleanTitleId) -> "Use only hex digits (0-9, A-F)."
            else -> null
        }

        val cleanMediaId = mediaId.trim().uppercase(Locale.US)
        val mediaIdErr = when {
            cleanMediaId.isEmpty() -> "Media ID is required."
            cleanMediaId.length != 8 -> "Must be exactly 8 hex digits."
            !HEX_8_REGEX.matches(cleanMediaId) -> "Use only hex digits (0-9, A-F)."
            else -> null
        }

        val discNum = discNumberText.trim().toIntOrNull()
        val discTotal = discCountText.trim().toIntOrNull()
        val discErr = when {
            discNum == null || discTotal == null -> "Enter valid disc numbers (1-9)."
            discNum !in 1..9 || discTotal !in 1..9 -> "Disc numbers must be between 1 and 9."
            discNum > discTotal -> "Disc # cannot exceed total discs."
            else -> null
        }

        return MetadataFormErrors(
            titleNameError = titleError,
            titleIdError = titleIdErr,
            mediaIdError = mediaIdErr,
            discError = discErr,
        )
    }

    fun validate(
        metadata: IsoMetadata,
        paddingMode: PaddingMode,
        outputTreeUri: String,
        verifySha1: Boolean,
        context: Context? = null,
        availableStorageOverrideBytes: Long? = null,
    ): ValidationReport {
        val issues = mutableListOf<ValidationIssue>()
        val estimate = metadata.estimateGod(paddingMode)

        // 1. Source file size & partition bounds
        when {
            metadata.fileSize <= 0L -> {
                issues.add(
                    ValidationIssue(
                        code = "SOURCE_EMPTY",
                        title = "Empty or unreadable ISO",
                        message = "Reported source file size is 0 bytes. Re-select the ISO file.",
                        severity = ValidationSeverity.ERROR,
                    )
                )
            }
            metadata.gamePartitionOffset >= metadata.fileSize -> {
                issues.add(
                    ValidationIssue(
                        code = "PARTITION_OUT_OF_RANGE",
                        title = "Invalid partition offset",
                        message = "Game partition offset exceeds total ISO size (${Formatters.formatBytes(metadata.fileSize)}).",
                        severity = ValidationSeverity.ERROR,
                    )
                )
            }
            metadata.gamePartitionSize < IsoMetadata.SECTOR_SIZE.toLong() -> {
                issues.add(
                    ValidationIssue(
                        code = "PARTITION_TOO_SMALL",
                        title = "Truncated game partition",
                        message = "Partition payload is smaller than one 2048-byte sector.",
                        severity = ValidationSeverity.ERROR,
                    )
                )
            }
            else -> {
                issues.add(
                    ValidationIssue(
                        code = "SOURCE_SIZE_OK",
                        title = "Source image size",
                        message = "${Formatters.formatBytes(metadata.fileSize)} readable (${Formatters.formatBytes(metadata.gamePartitionSize)} partition).",
                        severity = ValidationSeverity.PASS,
                    )
                )
            }
        }

        // 2. Source URI read access check (when Context is provided)
        if (context != null) {
            val sourceUri = runCatching { Uri.parse(metadata.sourceUri) }.getOrNull()
            val readable = checkSourceReadable(context, sourceUri)
            if (!readable) {
                issues.add(
                    ValidationIssue(
                        code = "SOURCE_ACCESS_LOST",
                        title = "Source access unavailable",
                        message = "Cannot open source ISO URI. Re-select the file to restore permission.",
                        severity = ValidationSeverity.ERROR,
                    )
                )
            }
        }

        // 3. Xbox media descriptor & XDVDFS integrity
        if (!metadata.isValidXboxMedia) {
            issues.add(
                ValidationIssue(
                    code = "RAW_IMAGE_FORMAT",
                    title = "Unrecognized Xbox descriptor",
                    message = "No MICROSOFT*XBOX*MEDIA magic found. Packaging proceeds as raw data using fallback IDs.",
                    severity = ValidationSeverity.WARNING,
                )
            )
        } else {
            issues.add(
                ValidationIssue(
                    code = "VOLUME_VALID",
                    title = "Valid ${metadata.formatType.label} volume",
                    message = "XDVDFS descriptor verified at 0x${metadata.gamePartitionOffset.toString(16).uppercase(Locale.US)}.",
                    severity = ValidationSeverity.PASS,
                )
            )

            if (metadata.usedDataEndOffset > metadata.gamePartitionSize && metadata.gamePartitionSize > 0L) {
                issues.add(
                    ValidationIssue(
                        code = "XDVDFS_EXCEEDS_EOF",
                        title = "ISO appears truncated",
                        message = "Referenced XDVDFS end (${Formatters.formatBytes(metadata.usedDataEndOffset)}) exceeds partition size.",
                        severity = ValidationSeverity.WARNING,
                    )
                )
            }

            if (metadata.truncatedEntryCount > 0) {
                issues.add(
                    ValidationIssue(
                        code = "TRUNCATED_ENTRIES",
                        title = "Truncated file entries (${metadata.truncatedEntryCount})",
                        message = "${metadata.truncatedEntryCount} XDVDFS entry reference(s) point past end of file. Verify your ISO dump.",
                        severity = ValidationSeverity.WARNING,
                    )
                )
            }

            if (metadata.directoryReadFailures > 0) {
                issues.add(
                    ValidationIssue(
                        code = "DIR_READ_FAILURES",
                        title = "Incomplete directory reads (${metadata.directoryReadFailures})",
                        message = "${metadata.directoryReadFailures} XDVDFS directory table(s) could not be read completely.",
                        severity = ValidationSeverity.WARNING,
                    )
                )
            }

            if (metadata.hasDefaultXex) {
                issues.add(
                    ValidationIssue(
                        code = "XEX_PRESENT",
                        title = "default.xex detected",
                        message = "Xbox 360 executable located and ready for GOD launch.",
                        severity = ValidationSeverity.PASS,
                    )
                )
            } else if (metadata.hasDefaultXbe) {
                issues.add(
                    ValidationIssue(
                        code = "XBE_PRESENT",
                        title = "Original Xbox executable (default.xbe)",
                        message = "Found default.xbe instead of default.xex; compatibility depends on console emulator support.",
                        severity = ValidationSeverity.WARNING,
                    )
                )
            } else {
                issues.add(
                    ValidationIssue(
                        code = "XEX_MISSING",
                        title = "Missing default.xex",
                        message = "No default.xex found in root tree; verify Title ID and Media ID manually.",
                        severity = ValidationSeverity.WARNING,
                    )
                )
            }
        }

        // 4. Strict hex ID validation
        val titleIdValid = isValidHexId(metadata.titleId)
        val mediaIdValid = isValidHexId(metadata.mediaId)
        when {
            !titleIdValid -> {
                issues.add(
                    ValidationIssue(
                        code = "INVALID_TITLE_ID",
                        title = "Invalid Title ID",
                        message = "'${metadata.titleId}' is not a valid 8-digit hex value (0-9, A-F).",
                        severity = ValidationSeverity.ERROR,
                    )
                )
            }
            !mediaIdValid -> {
                issues.add(
                    ValidationIssue(
                        code = "INVALID_MEDIA_ID",
                        title = "Invalid Media ID",
                        message = "'${metadata.mediaId}' is not a valid 8-digit hex value (0-9, A-F).",
                        severity = ValidationSeverity.ERROR,
                    )
                )
            }
            metadata.titleId == ZERO_ID || metadata.mediaId == ZERO_ID -> {
                issues.add(
                    ValidationIssue(
                        code = "ZERO_ID_WARNING",
                        title = "Zeroed identifier detected",
                        message = "Title ID or Media ID is 00000000; Xbox 360 dashboard may fail to index the title.",
                        severity = ValidationSeverity.WARNING,
                    )
                )
            }
            else -> {
                issues.add(
                    ValidationIssue(
                        code = "IDS_VALID",
                        title = "Hex identifiers valid",
                        message = "Title ${metadata.titleId.uppercase(Locale.US)} / Media ${metadata.mediaId.uppercase(Locale.US)}.",
                        severity = ValidationSeverity.PASS,
                    )
                )
            }
        }

        // 5. Disc numbering validation
        if (metadata.discNumber !in 1..9 || metadata.discCount !in 1..9 || metadata.discNumber > metadata.discCount) {
            issues.add(
                ValidationIssue(
                    code = "INVALID_DISC_NUMBER",
                    title = "Invalid disc numbering",
                    message = "Disc ${metadata.discNumber}/${metadata.discCount} is out of valid range (1 <= Disc <= Total <= 9).",
                    severity = ValidationSeverity.ERROR,
                )
            )
        }

        // 6. Output folder & SAF write permission
        if (outputTreeUri.isBlank()) {
            issues.add(
                ValidationIssue(
                    code = "OUTPUT_MISSING",
                    title = "No output folder selected",
                    message = "Choose a destination directory via SAF before converting.",
                    severity = ValidationSeverity.ERROR,
                )
            )
        } else if (context != null) {
            val treeUri = runCatching { Uri.parse(outputTreeUri) }.getOrNull()
            if (treeUri != null && treeUri.scheme == "content") {
                val persisted = context.contentResolver.persistedUriPermissions.firstOrNull {
                    it.uri == treeUri
                }
                if (persisted != null && !persisted.isWritePermission) {
                    issues.add(
                        ValidationIssue(
                            code = "OUTPUT_READ_ONLY",
                            title = "Output folder is read-only",
                            message = "Selected folder does not have write permission. Re-pick a writable folder.",
                            severity = ValidationSeverity.ERROR,
                        )
                    )
                } else {
                    issues.add(
                        ValidationIssue(
                            code = "OUTPUT_READY",
                            title = "Output folder ready",
                            message = "SAF write permission available for GOD container export.",
                            severity = ValidationSeverity.PASS,
                        )
                    )
                }
            } else {
                issues.add(
                    ValidationIssue(
                        code = "OUTPUT_READY",
                        title = "Output folder ready",
                        message = "Destination URI configured for export.",
                        severity = ValidationSeverity.PASS,
                    )
                )
            }
        }

        // 7. Available storage estimation
        val availableBytes = availableStorageOverrideBytes ?: queryAvailableStorageBytes()
        if (availableBytes != null && estimate.totalGodBytes > 0L) {
            val requiredWithMargin = estimate.totalGodBytes + SAFETY_MARGIN_BYTES
            when {
                availableBytes < estimate.totalGodBytes -> {
                    issues.add(
                        ValidationIssue(
                            code = "INSUFFICIENT_SPACE",
                            title = "Insufficient free space",
                            message = "Need ${Formatters.formatBytes(estimate.totalGodBytes)}, only ${Formatters.formatBytes(availableBytes)} available on primary storage.",
                            severity = ValidationSeverity.ERROR,
                        )
                    )
                }
                availableBytes < requiredWithMargin -> {
                    issues.add(
                        ValidationIssue(
                            code = "LOW_SPACE",
                            title = "Low storage margin",
                            message = "Est. GOD ${Formatters.formatBytes(estimate.totalGodBytes)} leaves under 16 MB free.",
                            severity = ValidationSeverity.WARNING,
                        )
                    )
                }
                else -> {
                    issues.add(
                        ValidationIssue(
                            code = "STORAGE_OK",
                            title = "Storage capacity OK",
                            message = "${Formatters.formatBytes(availableBytes)} free (est. ${Formatters.formatBytes(estimate.totalGodBytes)} needed).",
                            severity = ValidationSeverity.PASS,
                        )
                    )
                }
            }
        }

        // 8. SHA-1 integrity note
        if (!verifySha1) {
            issues.add(
                ValidationIssue(
                    code = "SHA1_DISABLED",
                    title = "SVOD SHA-1 hashing disabled",
                    message = "L0/L1 hash tables will be zeroed; some Xbox 360 dashboards require valid SHA-1 hashes.",
                    severity = ValidationSeverity.WARNING,
                )
            )
        }

        return ValidationReport(
            issues = issues,
            estimatedOutputBytes = estimate.totalGodBytes,
            availableStorageBytes = availableBytes,
        )
    }

    private fun checkSourceReadable(context: Context, uri: Uri?): Boolean {
        if (uri == null) return false
        return try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return false
                val file = File(path)
                file.exists() && file.canRead()
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun queryAvailableStorageBytes(): Long? {
        return try {
            val dir = Environment.getExternalStorageDirectory() ?: Environment.getDataDirectory()
            if (dir != null && dir.exists()) {
                StatFs(dir.path).availableBytes
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}
