import com.google.gson.JsonParser
import kotlin.test.*

class HoverAndTransferTest {
    @Test fun chartCursorTracksTimeAndOrdinateWithTheSamePlotMargins() {
        val end = 1800000000.0
        val left = gpuChartCursor(42f, 8f, 247f, 116f, 1f, end, 60)!!
        assertEquals(end-3600,left.timestampSeconds)
        assertEquals(100.0,left.percent)
        val center = gpuChartCursor(142f, 58f, 247f, 116f, 1f, end, 60)!!
        assertEquals(end-1800,center.timestampSeconds)
        assertEquals(50.0,center.percent)
        assertNull(gpuChartCursor(41f,58f,247f,116f,1f,end,60))
        assertNull(gpuChartCursor(42f,8f,20f,10f,1f,end,60))
    }
    @Test fun chartUsesDrawnSegmentValuesWithoutExtrapolating() {
        val p = listOf(HistoryPoint(10.0,20.0),HistoryPoint(20.0,80.0))
        assertEquals(50.0,gpuChartValueAt(p,15.0))
        assertEquals(20.0,gpuChartValueAt(p,10.0))
        assertNull(gpuChartValueAt(p,9.0))
        assertNull(gpuChartValueAt(p,21.0))
        assertNull(gpuChartValueAt(emptyList(),15.0))
    }
    @Test fun sshParsingFillsOnlyConnectionDataAndRejectsRemoteCommands() {
        assertEquals(SshAddress("example.test",2222,"root"), parseSshAddress("ssh -p 2222 root@example.test"))
        assertEquals(SshAddress("example.test",2222,"root"), parseSshAddress("root@example.test:2222"))
        assertEquals(SshAddress("2001:db8::1",2222,"root"), parseSshAddress("ssh -p2222 root@[2001:db8::1]"))
        assertEquals("key path",parseSshAddress("ssh -i 'key path' -l root example.test").key)
        for (text in listOf("ssh -p 70000 root@host", "ssh root@host bash", "ssh -o ProxyCommand=bad root@host", "ssh", "root@")) {
            assertFails { parseSshAddress(text) }
        }
    }
    @Test fun exportOmitsSecretsByDefaultAndNeverExportsOtherSettings() {
        val config=JsonParser.parseString("""{"ui":{"wallpaper_path":"private"},"servers":[{"name":"a","host":"host","user":"root","password":"secret","passphrase":"pass","key":"/key","unexpected":"private"}]}""").asJsonObject
        val plain = serverExportJson(config,false)
        assertFalse(plain.has("ui"))
        val server = plain.getAsJsonArray("servers")[0].asJsonObject
        assertFalse(server.has("password"));assertFalse(server.has("passphrase"));assertFalse(server.has("unexpected"))
        assertEquals("/key",server["key"].asString)
        assertEquals("secret",serverExportJson(config,true).getAsJsonArray("servers")[0].asJsonObject["password"].asString)
    }
    @Test fun networkIsCompactAndAgeUsesMinutes() {
        assertEquals(4,networkColumns(1200f,1.35f));assertEquals(2,networkColumns(800f,1.35f))
        assertEquals(2,networkColumns(1200f,1.82f))
        assertEquals("刚刚",networkAgeLabel(59.0));assertEquals("2 分钟前",networkAgeLabel(121.0))
        assertEquals("刚刚",networkAgeLabel(-1.0))
    }

    @Test fun aDayUsesTwoHourTicksWithFewerLabelsInNarrowPlots() {
        val end = 1800000000.0
        val wide = gpuChartTimeTicks(end, 1440, 1200f, 1.35f)
        assertTrue(wide.size in 12..13)
        assertEquals(7200.0, wide[1].timestampSeconds-wide[0].timestampSeconds)
        val narrow = gpuChartTimeTicks(end,1440,350f,1.35f)
        assertTrue(narrow.size < wide.size)
        assertTrue(narrow.zipWithNext().all { (a,b) -> b.timestampSeconds-a.timestampSeconds >= 14400 })
        assertTrue(wide.all { it.timestampSeconds <= end && it.timestampSeconds >= end-86400 })
        val aligned = java.time.LocalDate.of(2026,12,2).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond().toDouble()
        for (scale in listOf(1.35f,1.82f)) for (width in listOf(350f,600f,1000f,1200f)) {
            val labelWidth = maxOf(48f,37f*scale)
            val positions = gpuChartTimeTicks(aligned,1440,width,scale).map {
                (gpuHistoryWindowFraction(it.timestampSeconds,aligned,1440)*width-labelWidth/2).coerceIn(0f,width-labelWidth)
            }
            assertTrue(positions.zipWithNext().all { (a,b) -> b-a >= labelWidth+7.5f }, "labels overlap at width=$width scale=$scale")
        }
    }

    @Test fun exportRejectsAChangedExtensionAndTheActiveConfig() {
        val folder = kotlin.io.path.createTempDirectory("xerver-transfer-test").toFile()
        try {
            val config = folder.resolve("config.json").apply { writeText("""{"servers":[]}""") }
            val backup = folder.resolve("config.backup.json").apply { writeText("recovery contents") }
            assertFails { ServerTransfer.export(config, config, true) }
            assertFails { ServerTransfer.export(config, backup, false) }
            assertEquals("recovery contents", backup.readText())
            assertEquals("""{"servers":[]}""", config.readText())
            assertFails { ServerTransfer.export(config, folder.resolve("backup.txt"), false) }
            assertFalse(folder.resolve("backup.txt").exists())
        } finally { folder.deleteRecursively() }
    }
}
