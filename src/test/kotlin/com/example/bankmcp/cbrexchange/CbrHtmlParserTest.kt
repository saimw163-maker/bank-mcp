package com.example.bankmcp.cbrexchange

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets

class CbrHtmlParserTest {

    // Снапшот реальной страницы https://cbr.ru/currency_base/daily/ от 20.10.2026
    private val sampleHtml: String by lazy {
        javaClass.getResourceAsStream("/cbr-daily-sample.html")!!
            .bufferedReader(StandardCharsets.UTF_8)
            .use { it.readText() }
    }

    @Test
    fun `parses currency rows from real CBR daily page snapshot`() {
        val response = CbrHtmlParser.parse(sampleHtml)

        assertEquals(54, response.Valute.size)
        assertEquals("2026-10-20", response.Date)

        val usd = response.Valute["USD"]!!
        assertEquals("Доллар США", usd.Name)
        assertEquals("840", usd.NumCode)
        assertEquals(1, usd.Nominal)
        assertEquals(82.8504, usd.Value, 1e-9)

        val eur = response.Valute["EUR"]!!
        assertEquals("Евро", eur.Name)
        assertEquals("978", eur.NumCode)
        assertEquals(93.2316, eur.Value, 1e-9)
    }

    @Test
    fun `parses rows with non-trivial nominal`() {
        val response = CbrHtmlParser.parse(sampleHtml)

        val krw = response.Valute["KRW"]!!
        assertEquals(1000, krw.Nominal)
        assertEquals(61.7181, krw.Value, 1e-9)

        val uah = response.Valute["UAH"]!!
        assertEquals(10, uah.Nominal)
        assertEquals(18.4107, uah.Value, 1e-9)
    }

    @Test
    fun `fails on html without currency rows`() {
        assertThrows(IllegalArgumentException::class.java) {
            CbrHtmlParser.parse("<html><body>no rates here</body></html>")
        }
    }
}
