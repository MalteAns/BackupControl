package de.malteans.backup_control.backup.services.util

import de.malteans.backup_control.backup.domain.BackupStatus
import de.malteans.backup_control.backup.domain.FileDistribution
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ParseRsyncLogTest {

    @Test
    fun `successful backup parses all statistics`() {
        val log = """
            2026/09/27 01:02:09 [642163] Number of files: 226,076 (reg: 162,412, dir: 63,543, link: 121)
            2026/09/27 01:02:09 [642163] Number of created files: 7,246 (reg: 6,815, dir: 393, link: 38)
            2026/09/27 01:02:09 [642163] Number of deleted files: 0
            2026/09/27 01:02:09 [642163] Number of regular files transferred: 29,741
            2026/09/27 01:02:09 [642163] Total file size: 204,937,456,429 bytes
            2026/09/27 01:02:09 [642163] Total transferred file size: 1,541,261,548 bytes
            2026/09/27 01:02:09 [642163] Total bytes sent: 208,961,618
            2026/09/27 01:02:09 [642163] Total bytes received: 4,317,865
            2026/09/27 01:02:09 [642163] sent 208,961,618 bytes  received 4,317,865 bytes  1,659,762.51 bytes/sec
            2026/09/27 01:02:09 [642163] total size is 204,937,456,429  speedup is 960.89
            Backup completed successfully
            Sun 27 Sep 01:02:00 CEST 2026
            Sun 27 Sep 01:02:09 CEST 2026
        """.trimIndent().split("\n").toMutableList()

        val backup = parseRsyncLog("success.log", log)

        assertEquals(BackupStatus.SUCCESS, backup.status)
        assertEquals(LocalDateTime(2026, 9, 27, 1, 2, 0), backup.startTime)
        assertEquals(9, backup.duration)
        assertEquals(FileDistribution(162412, 63543, 121), backup.totalFiles)
        assertEquals(FileDistribution(6815, 393, 38), backup.createdFiles)
        assertEquals(FileDistribution(0, 0, 0), backup.deletedFiles)
        assertEquals(29741, backup.transferredRegularFiles)
        assertEquals(204937456429L, backup.totalFileSize)
        assertEquals(1541261548L, backup.transferredFileSize)
        assertEquals(208961618L, backup.totalBytesSent)
        assertEquals(4317865L, backup.totalBytesReceived)
        assertEquals(1659762, backup.bytesPerSecond)
        assertEquals(960, backup.speedup)
    }

    @Test
    fun `failed backup still parses the statistics that are present`() {
        val log = """
            2026/09/27 01:02:09 [642163] Number of files: 226,076 (reg: 162,412, dir: 63,543, link: 121)
            2026/09/27 01:02:09 [642163] Number of regular files transferred: 100
            2026/09/27 01:02:09 [642163] Total transferred file size: 1,000 bytes
            2026/09/27 01:02:15 [642163] sent 500 bytes  received 10 bytes  42.00 bytes/sec
            2026/09/27 01:02:15 [642163] rsync error: error in rsync protocol data stream (code 12) at io.c(232) [sender=3.4.1]
            Backup failed
            Sun 27 Sep 01:02:00 CEST 2026
            Sun 27 Sep 01:02:15 CEST 2026
        """.trimIndent().split("\n").toMutableList()

        val backup = parseRsyncLog("failed.log", log)

        assertEquals(BackupStatus.ERROR, backup.status)
        assertEquals(LocalDateTime(2026, 9, 27, 1, 2, 0), backup.startTime)
        assertEquals(15, backup.duration)
        assertEquals(FileDistribution(162412, 63543, 121), backup.totalFiles)
        assertEquals(100, backup.transferredRegularFiles)
        assertEquals(1000L, backup.transferredFileSize)
        assertEquals(500L, backup.totalBytesSent)
        assertEquals(10L, backup.totalBytesReceived)
        assertEquals(42, backup.bytesPerSecond)
        assertNull(backup.totalFileSize)
        assertNull(backup.createdFiles)
        assertNull(backup.speedup)
    }

    @Test
    fun `failed backup without statistics parses the rsync failure summary line`() {
        val log = """
            ssh: connect to host 192.168.178.31 port 22: Connection timed out
            2026/09/20 01:02:15 [231539] rsync: connection unexpectedly closed (0 bytes received so far) [sender]
            2026/09/20 01:02:15 [231539] sent 0 bytes  received 0 bytes  total size 0
            2026/09/20 01:02:15 [231539] rsync error: error in rsync protocol data stream (code 12) at io.c(232) [sender=3.4.1]
            Backup failed
            Sun 20 Sep 01:02:00 CEST 2026
            Sun 20 Sep 01:02:15 CEST 2026
        """.trimIndent().split("\n").toMutableList()

        val backup = parseRsyncLog("failed-empty.log", log)

        assertEquals(BackupStatus.ERROR, backup.status)
        assertEquals(LocalDateTime(2026, 9, 20, 1, 2, 0), backup.startTime)
        assertEquals(15, backup.duration)
        assertEquals(0L, backup.totalBytesSent)
        assertEquals(0L, backup.totalBytesReceived)
        assertNull(backup.bytesPerSecond)
        assertNull(backup.totalFiles)
        assertNull(backup.transferredFileSize)
        assertNull(backup.speedup)
    }

    @Test
    fun `log without success or failure marker has unknown status but still parses statistics`() {
        val log = """
            2026/09/27 01:02:09 [642163] Number of files: 10 (reg: 8, dir: 2, link: 0)
            Sun 27 Sep 01:02:00 CEST 2026
            Sun 27 Sep 01:02:05 CEST 2026
        """.trimIndent().split("\n").toMutableList()

        val backup = parseRsyncLog("unknown.log", log)

        assertNull(backup.status)
        assertEquals(LocalDateTime(2026, 9, 27, 1, 2, 0), backup.startTime)
        assertEquals(5, backup.duration)
        assertEquals(FileDistribution(8, 2, 0), backup.totalFiles)
    }

    @Test
    fun `failed backup mid-transfer sums the partial byte counters from the connection error lines`() {
        // Tail of a real production log: rsync died mid-transfer and never printed a statistics
        // block, only the connection error lines carrying partial byte counters.
        val log = """
            2026/12/03 01:03:13 [145755] >f+++++++++ nextcloud/data/malte/files_trashbin/files/.env.d1796212305
            2026/12/03 01:22:53 [145755] rsync: connection unexpectedly closed (1212624909 bytes received so far) [receiver]
            2026/12/03 01:22:54 [145755] rsync error: error in rsync protocol data stream (code 12) at io.c(285) [receiver=3.5.0]
            2026/12/03 01:22:54 [145752] rsync: connection unexpectedly closed (4737147 bytes received so far) [generator]
            2026/12/03 01:22:54 [145752] rsync error: unexplained error (code 255) at io.c(285) [generator=3.5.0]
            2026/12/03 01:22:54 [145752] rsync: [generator] write error: Broken pipe (32)
            Backup failed
            Thu  3 Dec 01:00:04 CET 2026
            Thu  3 Dec 01:22:54 CET 2026
        """.trimIndent().split("\n").toMutableList()

        val backup = parseRsyncLog("2026-12-03_log-backup.txt", log)

        assertEquals(BackupStatus.ERROR, backup.status)
        assertEquals(LocalDateTime(2026, 12, 3, 1, 0, 4), backup.startTime)
        assertEquals(1370, backup.duration)
        assertEquals(1217362056L, backup.totalBytesReceived)
        assertNull(backup.totalBytesSent)
        assertNull(backup.totalFiles)
        assertNull(backup.createdFiles)
        assertNull(backup.deletedFiles)
        assertNull(backup.transferredRegularFiles)
        assertNull(backup.totalFileSize)
        assertNull(backup.transferredFileSize)
        assertNull(backup.bytesPerSecond)
        assertNull(backup.speedup)
    }

    @Test
    fun `backup with rsync warning and old 'Backup failed' marker is classified as WARNING`() {
        // Simulates the production log from 2026-12-13: rsync exited with code 24 (files vanished),
        // the old backup.sh wrote "Backup failed" because it only checked for exit code 0.
        // The parser should recognise this as a warning, not an error.
        val log = """
            WireGuard connection successful
            2026/12/13 01:04:45 [806354] Number of files: 294,499 (reg: 210,136, dir: 84,237, link: 126)
            2026/12/13 01:04:45 [806354] Number of created files: 31 (reg: 21, dir: 10)
            2026/12/13 01:04:45 [806354] Number of deleted files: 0
            2026/12/13 01:04:45 [806354] Number of regular files transferred: 90
            2026/12/13 01:04:45 [806354] Total file size: 183,950,499,091 bytes
            2026/12/13 01:04:45 [806354] Total transferred file size: 1,554,996,721 bytes
            2026/12/13 01:04:45 [806354] Total bytes sent: 1,090,277
            2026/12/13 01:04:45 [806354] Total bytes received: 313,049,461
            2026/12/13 01:04:45 [806354] sent 1,090,277 bytes  received 313,049,461 bytes  1,119,927.76 bytes/sec
            2026/12/13 01:04:45 [806354] total size is 183,950,499,091  speedup is 585.57
            2026/12/13 01:04:45 [806352] rsync warning: some files vanished before they could be transferred (code 24) at main.c(1956) [generator=3.5.0]
            Backup failed
            Sun 13 Dec 01:00:05 CET 2026
            Sun 13 Dec 01:04:45 CET 2026
        """.trimIndent().split("\n").toMutableList()

        val backup = parseRsyncLog("2026-12-13_log-backup.txt", log)

        assertEquals(BackupStatus.WARNING, backup.status)
        assertEquals(LocalDateTime(2026, 12, 13, 1, 0, 5), backup.startTime)
        assertEquals(280, backup.duration)
        assertEquals(FileDistribution(210136, 84237, 126), backup.totalFiles)
        assertEquals(FileDistribution(21, 10, 0), backup.createdFiles)
        assertEquals(FileDistribution(0, 0, 0), backup.deletedFiles)
        assertEquals(90, backup.transferredRegularFiles)
        assertEquals(183950499091L, backup.totalFileSize)
        assertEquals(1554996721L, backup.transferredFileSize)
        assertEquals(1090277L, backup.totalBytesSent)
        assertEquals(313049461L, backup.totalBytesReceived)
        assertEquals(1119927, backup.bytesPerSecond)
        assertEquals(585, backup.speedup)
    }

    @Test
    fun `backup with new 'Backup completed with warnings' marker is classified as WARNING`() {
        // Simulates a log written by the updated backup.sh that checks rsync exit codes.
        val log = """
            2026/12/13 01:04:45 [806354] Number of files: 294,499 (reg: 210,136, dir: 84,237, link: 126)
            2026/12/13 01:04:45 [806354] sent 1,090,277 bytes  received 313,049,461 bytes  1,119,927.76 bytes/sec
            2026/12/13 01:04:45 [806352] rsync warning: some files vanished before they could be transferred (code 24) at main.c(1956) [generator=3.5.0]
            Backup completed with warnings
            Sun 13 Dec 01:00:05 CET 2026
            Sun 13 Dec 01:04:45 CET 2026
        """.trimIndent().split("\n").toMutableList()

        val backup = parseRsyncLog("2026-12-13_log-backup.txt", log)

        assertEquals(BackupStatus.WARNING, backup.status)
    }

    @Test
    fun `backup with rsync warning and rsync error is classified as ERROR`() {
        // If both warning and error lines are present, the error takes precedence.
        val log = """
            2026/12/13 01:04:45 [806354] rsync warning: some files vanished before they could be transferred (code 24) at main.c(1956) [generator=3.5.0]
            2026/12/13 01:04:45 [806354] rsync error: error in rsync protocol data stream (code 12) at io.c(232) [sender=3.4.1]
            Backup failed
            Sun 13 Dec 01:00:05 CET 2026
            Sun 13 Dec 01:04:45 CET 2026
        """.trimIndent().split("\n").toMutableList()

        val backup = parseRsyncLog("mixed.log", log)

        assertEquals(BackupStatus.ERROR, backup.status)
    }
}
