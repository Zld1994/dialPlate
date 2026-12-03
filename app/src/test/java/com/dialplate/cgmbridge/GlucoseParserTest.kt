package com.dialplate.cgmbridge

import com.dialplate.cgmbridge.core.GlucoseParser
import com.dialplate.cgmbridge.core.InputSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GlucoseParserTest {

    @Test
    fun parsesRealCapturedOttaiNotification() {
        val parsed = GlucoseParser.parseNotificationText(
            title = "欧态健康",
            text = "4.9 mmol/L → · 更新时间：下午11:11",
            timestampMs = 1_796_310_676_153L
        )
        assertNotNull(parsed)
        assertEquals(4.9, parsed!!.mmol, 0.001)
        assertEquals("→", parsed.trendArrow)
        assertEquals("下午11:11", parsed.sourceTimeLabel)
        assertEquals(InputSource.NOTIFICATION, parsed.source)
    }

    @Test
    fun parsesAllTrendArrowVariants() {
        val cases = listOf(
            "6.4 mmol/L ↑↑" to "↑↑",
            "6.4 mmol/L ⇈" to "↑↑",
            "6.4 mmol/L ↑" to "↑",
            "6.4 mmol/L ↗" to "↗",
            "6.4 mmol/L →" to "→",
            "6.4 mmol/L ↘" to "↘",
            "6.4 mmol/L ↓" to "↓",
            "6.4 mmol/L ↓↓" to "↓↓",
            "6.4 mmol/L ⇊" to "↓↓"
        )
        for ((text, expectedArrow) in cases) {
            val parsed = GlucoseParser.parseNotificationText("欧态健康", text, 1000L)
            assertNotNull("Expected parse for $text", parsed)
            assertEquals(expectedArrow, parsed!!.trendArrow)
        }
    }

    @Test
    fun parsesChineseTrendDescriptions() {
        val rising = GlucoseParser.parseNotificationText("欧态", "血糖 7.2 mmol/L 快速上升", 1000L)
        val slowUp = GlucoseParser.parseNotificationText("欧态", "血糖 7.2 mmol/L 缓慢上升", 1000L)
        val flat = GlucoseParser.parseNotificationText("欧态", "血糖 5.5 mmol/L 平稳", 1000L)
        val slowDown = GlucoseParser.parseNotificationText("欧态", "血糖 4.8 mmol/L 缓慢下降", 1000L)
        val falling = GlucoseParser.parseNotificationText("欧态", "血糖 3.7 mmol/L 快速下降", 1000L)

        assertEquals("↑↑", rising?.trendArrow)
        assertEquals("↗", slowUp?.trendArrow)
        assertEquals("→", flat?.trendArrow)
        assertEquals("↘", slowDown?.trendArrow)
        assertEquals("↓↓", falling?.trendArrow)
    }

    @Test
    fun parsesEnglishNotificationsAndTimeLabels() {
        val sample1 = GlucoseParser.parseNotificationText(
            title = "Ottai Health",
            text = "6.4 mmol/L ↗ · Updated: 11:11 PM",
            timestampMs = 10_000L
        )
        assertNotNull(sample1)
        assertEquals(6.4, sample1!!.mmol, 0.001)
        assertEquals("↗", sample1.trendArrow)
        assertEquals("11:11 PM", sample1.sourceTimeLabel)

        val sample2 = GlucoseParser.parseNotificationText(
            title = "CGM",
            text = "115 mg/dL Rising slowly · Updated at 08:30",
            timestampMs = 20_000L
        )
        assertNotNull(sample2)
        assertEquals(6.4, sample2!!.mmol, 0.001)
        assertEquals("↗", sample2.trendArrow)
        assertEquals("08:30", sample2.sourceTimeLabel)

        val steady = GlucoseParser.parseNotificationText("Ottai", "5.2 mmol/L Steady", 30_000L)
        val fallingFast = GlucoseParser.parseNotificationText("Ottai", "3.5 mmol/L Falling quickly", 40_000L)
        assertEquals("→", steady?.trendArrow)
        assertEquals("↓↓", fallingFast?.trendArrow)
    }

    @Test
    fun convertsMgdlToMmol() {
        val parsed = GlucoseParser.parseNotificationText(
            title = "CGM",
            text = "115 mg/dL ↗ 更新时间：23:15",
            timestampMs = 2000L
        )
        assertNotNull(parsed)
        assertEquals(6.4, parsed!!.mmol, 0.001)
        assertEquals("↗", parsed.trendArrow)
        assertEquals("23:15", parsed.sourceTimeLabel)
    }

    @Test
    fun supportsCustomRegexAndFallsBackOnInvalidPattern() {
        val custom = GlucoseParser.parseNotificationText(
            title = "自定义",
            text = "当前血糖值: 8.3 (正常)",
            timestampMs = 3000L,
            customRegex = """当前血糖值[:：]\s*(\d+\.\d+)"""
        )
        assertNotNull(custom)
        assertEquals(8.3, custom!!.mmol, 0.001)

        val fallback = GlucoseParser.parseNotificationText(
            title = "欧态健康",
            text = "4.9 mmol/L → · 更新时间：下午11:11",
            timestampMs = 4000L,
            customRegex = "[broken("
        )
        assertNotNull(fallback)
        assertEquals(4.9, fallback!!.mmol, 0.001)
    }

    @Test
    fun ignoresUnrelatedNotifications() {
        assertNull(
            GlucoseParser.parseNotificationText(
                title = "微信",
                text = "今晚8点开会，记得准时参加 24小时不打烊",
                timestampMs = 5000L
            )
        )
        assertNull(
            GlucoseParser.parseNotificationText(
                title = "欧态健康",
                text = "传感器预热中，请稍候",
                timestampMs = 5000L
            )
        )
    }

    @Test
    fun parsesNightscoutArrayAndSingleObjectPickingLatest() {
        val arrayPayload = """
            [
              {"type":"sgv","sgv":112,"direction":"Flat","date":1700000000000},
              {"type":"sgv","sgv":115,"direction":"FortyFiveUp","date":1700000300000}
            ]
        """.trimIndent()
        val parsedArr = GlucoseParser.parseNightscoutEntriesJson(arrayPayload)
        assertNotNull(parsedArr)
        assertEquals(6.4, parsedArr!!.mmol, 0.001)
        assertEquals("↗", parsedArr.trendArrow)
        assertEquals(1700000300000L, parsedArr.timestampMs)
        assertEquals(InputSource.LOCAL_NIGHTSCOUT, parsedArr.source)

        val singlePayload = """{"sgv":180,"direction":"DoubleUp","date":1700000600000}"""
        val parsedObj = GlucoseParser.parseNightscoutEntriesJson(singlePayload)
        assertNotNull(parsedObj)
        assertEquals(10.0, parsedObj!!.mmol, 0.001)
        assertEquals("↑↑", parsedObj.trendArrow)
    }
}
