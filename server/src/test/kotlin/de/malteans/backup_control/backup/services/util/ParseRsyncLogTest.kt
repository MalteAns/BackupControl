package de.malteans.backup_control.backup.services.util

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

        assertEquals(true, backup.success)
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

        assertEquals(false, backup.success)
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

        assertEquals(false, backup.success)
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
    fun `log without success or failure marker has unknown success but still parses statistics`() {
        val log = """
            2026/09/27 01:02:09 [642163] Number of files: 10 (reg: 8, dir: 2, link: 0)
            Sun 27 Sep 01:02:00 CEST 2026
            Sun 27 Sep 01:02:05 CEST 2026
        """.trimIndent().split("\n").toMutableList()

        val backup = parseRsyncLog("unknown.log", log)

        assertNull(backup.success)
        assertEquals(LocalDateTime(2026, 9, 27, 1, 2, 0), backup.startTime)
        assertEquals(5, backup.duration)
        assertEquals(FileDistribution(8, 2, 0), backup.totalFiles)
    }
}
