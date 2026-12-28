package com.ledgerline.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvCodecTest {

    @Test
    fun `format quotes fields containing commas quotes and newlines`() {
        val csv = CsvCodec.format(
            listOf(
                listOf("symbol", "notes"),
                listOf("AAPL", "held, waited"),
                listOf("EURUSD", "said \"no FOMO\""),
                listOf("BTCUSDT", "line1\nline2"),
            ),
        )
        assertEquals(
            "symbol,notes\n" +
                "AAPL,\"held, waited\"\n" +
                "EURUSD,\"said \"\"no FOMO\"\"\"\n" +
                "BTCUSDT,\"line1\nline2\"\n",
            csv,
        )
    }

    @Test
    fun `parse handles quoted commas quotes and embedded newlines`() {
        val csv = "symbol,notes\n" +
            "AAPL,\"held, waited\"\n" +
            "EURUSD,\"said \"\"no FOMO\"\"\"\n" +
            "BTCUSDT,\"line1\nline2\"\n"
        val rows = CsvCodec.parse(csv)
        assertEquals(4, rows.size)
        assertEquals(listOf("symbol", "notes"), rows[0])
        assertEquals(listOf("AAPL", "held, waited"), rows[1])
        assertEquals(listOf("EURUSD", "said \"no FOMO\""), rows[2])
        assertEquals(listOf("BTCUSDT", "line1\nline2"), rows[3])
    }

    @Test
    fun `parse handles CRLF and missing trailing newline`() {
        val rows = CsvCodec.parse("a,b\r\n1,2\r\n3,4")
        assertEquals(
            listOf(listOf("a", "b"), listOf("1", "2"), listOf("3", "4")),
            rows,
        )
    }

    @Test
    fun `format then parse round-trips`() {
        val original = listOf(
            listOf("symbol", "empty", "notes"),
            listOf("XAUUSD", "", "multi\nline, with \"quotes\""),
        )
        assertEquals(original, CsvCodec.parse(CsvCodec.format(original)))
    }

    @Test
    fun `parseWithHeader maps rows by header name`() {
        val parsed = CsvCodec.parseWithHeader("symbol,direction\nAAPL,LONG\nTSLA,SHORT")
        assertEquals(2, parsed.size)
        assertEquals("AAPL", parsed[0]["symbol"])
        assertEquals("SHORT", parsed[1]["direction"])
    }

    @Test
    fun `parse of empty text returns no rows`() {
        assertEquals(emptyList<List<String>>(), CsvCodec.parse(""))
    }
}
