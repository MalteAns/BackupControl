package de.malteans.backup_control.backup.services.util

import de.malteans.backup_control.backup.domain.Backup
import de.malteans.backup_control.backup.domain.BackupStatus
import de.malteans.backup_control.backup.domain.FileDistribution
import kotlinx.datetime.toKotlinLocalDateTime
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.*

/**
 * @param logLines the last lines of the log file. All statistics are parsed from whatever lines
 * are present, also when the backup failed. The start timestamp is read from the second to last
 * non-blank line, the end timestamp from the last non-blank line.
 */
fun parseRsyncLog(fileName: String, logLines: MutableList<String>): Backup {
    val validLines = logLines.filter { it.isNotBlank() }

    val status = when {
        logLines.any { it.contains("Backup completed successfully") } -> BackupStatus.SUCCESS
        logLines.any { it.contains("Backup failed") } -> {
            val hasRsyncWarning = logLines.any { it.contains("rsync warning:") }
            val hasRsyncError = logLines.any { it.contains("rsync error:") }
            if (hasRsyncWarning && !hasRsyncError) BackupStatus.WARNING else BackupStatus.ERROR
        }
        logLines.any { it.contains("rsync warning:") } -> BackupStatus.WARNING
        else -> null
    }

    // Helper to extract dates from either "2026/09/27 01:02:09" OR "Sun 27 Sep 01:02:09 CEST 2026"
    fun extractDate(line: String?): LocalDateTime? {
        if (line == null) return null
        val formatter = DateTimeFormatter.ofPattern("EEE [ ]d MMM HH:mm:ss zzz yyyy", Locale.ENGLISH)
        return runCatching {
            ZonedDateTime.parse(line, formatter).toLocalDateTime()
        }.getOrNull()
    }

    // 1. Parse Datetime (Strictly from the second to last line)
    val parsedStartTime = extractDate(validLines.getOrNull(validLines.size - 2))

    // 2. Parse Duration (Difference between second to last and last line)
    val endDatetime = extractDate(validLines.lastOrNull())

    val computedDuration = if (parsedStartTime != null && endDatetime != null) {
        val zoneOffset = ZoneId.systemDefault().rules.getOffset(endDatetime)
        (endDatetime.toEpochSecond(zoneOffset) - parsedStartTime.toEpochSecond(zoneOffset)).toInt()
    } else null

    // 3. Parse all statistics, no matter if the backup succeeded or failed
    fun String.toCleanLong(): Long = this.replace(",", "").toLongOrNull() ?: 0L
    fun String.toCleanInt(): Int = this.replace(",", "").substringBefore('.').toIntOrNull() ?: 0

    var totalFiles: FileDistribution? = null
    var createdFiles: FileDistribution? = null
    var deletedFiles: FileDistribution? = null
    var transRegFiles: Int? = null
    var totalSize: Long? = null
    var transSize: Long? = null
    var bytesSent: Long? = null
    var bytesReceived: Long? = null
    var bytesPerSec: Int? = null
    var parsedSpeedup: Int? = null

    fun parseFileDistribution(line: String): FileDistribution {
        if (line.contains("files: 0")) return FileDistribution(0, 0, 0)

        val parts = line.substringAfter("(").substringBefore(")").split(", ")
        var regCount = 0
        var dirCount = 0
        var linkCount = 0
        parts.forEach { part ->
            when {
                part.startsWith("reg:") -> {
                    regCount = part.substringAfter("reg: ").toCleanInt()
                }
                part.startsWith("dir:") -> {
                    dirCount = part.substringAfter("dir: ").toCleanInt()
                }
                part.startsWith("link:") -> {
                    linkCount = part.substringAfter("link: ").toCleanInt()
                }
            }
        }
        return FileDistribution(regCount, dirCount, linkCount)
    }

    // Matches both "sent 1 bytes  received 2 bytes  3.00 bytes/sec" (success)
    // and "sent 1 bytes  received 2 bytes  total size 0" (rsync failure summary)
    val bytesLineRegex = """sent\s+([\d,]+)\s+bytes\s+received\s+([\d,]+)\s+bytes(?:\s+([\d.,]+)\s+bytes/sec)?""".toRegex()

    // Matches failure lines like
    // "rsync: connection unexpectedly closed (1212624909 bytes received so far) [receiver]".
    // The log is written on the receiving side of a pull (see backup script): the local [receiver]
    // and [generator] processes each count the bytes they read from the connection before it
    // dropped, so their values are summed into totalBytesReceived. [sender] lines describe the
    // remote side of the pull and are ignored.
    val partialBytesRegex =
        """connection unexpectedly closed \(([\d,]+) bytes received so far\) \[(receiver|generator)]""".toRegex()

    validLines.forEach { line ->
        when {
            line.contains("Number of files:") -> totalFiles = parseFileDistribution(line)
            line.contains("Number of created files:") -> createdFiles = parseFileDistribution(line)
            line.contains("Number of deleted files:") -> deletedFiles = parseFileDistribution(line)
            line.contains("Number of regular files transferred:") ->
                transRegFiles = """transferred:\s*([\d,]+)""".toRegex().find(line)?.groupValues?.get(1)?.toCleanInt()
            line.contains("Total file size:") ->
                totalSize = """size:\s*([\d,]+)""".toRegex().find(line)?.groupValues?.get(1)?.toCleanLong()
            line.contains("Total transferred file size:") ->
                transSize = """size:\s*([\d,]+)""".toRegex().find(line)?.groupValues?.get(1)?.toCleanLong()
            bytesLineRegex.containsMatchIn(line) -> {
                val match = bytesLineRegex.find(line)
                match?.let {
                    bytesSent = it.groupValues[1].toCleanLong()
                    bytesReceived = it.groupValues[2].toCleanLong()
                    it.groupValues.getOrNull(3)?.takeIf(String::isNotBlank)?.let { value ->
                        bytesPerSec = value.toCleanInt()
                    }
                }
            }
            partialBytesRegex.containsMatchIn(line) -> {
                val match = partialBytesRegex.find(line)
                match?.let {
                    bytesReceived = (bytesReceived ?: 0L) + it.groupValues[1].toCleanLong()
                }
            }
            line.contains("speedup is") ->
                parsedSpeedup = """speedup is\s+([\d.,]+)""".toRegex().find(line)?.groupValues?.get(1)?.toCleanInt()
        }
    }

    return Backup(
        fileName = fileName,
        startTime = parsedStartTime?.toKotlinLocalDateTime(),
        status = status,
        duration = computedDuration,
        totalFiles = totalFiles,
        createdFiles = createdFiles,
        deletedFiles = deletedFiles,
        transferredRegularFiles = transRegFiles,
        totalFileSize = totalSize,
        transferredFileSize = transSize,
        totalBytesSent = bytesSent,
        totalBytesReceived = bytesReceived,
        bytesPerSecond = bytesPerSec,
        speedup = parsedSpeedup
    )
}
