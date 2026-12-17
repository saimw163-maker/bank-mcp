package com.example.bankmcp.cbrexchange

import org.slf4j.LoggerFactory

object CbrFormatter {
    private val log = LoggerFactory.getLogger(CbrFormatter::class.java)
    private val monthNames = mapOf(
        1 to "января", 2 to "февраля", 3 to "марта", 4 to "апреля",
        5 to "мая", 6 to "июня", 7 to "июля", 8 to "августа",
        9 to "сентября", 10 to "октября", 11 to "ноября", 12 to "декабря"
    )

    fun formatResponse(response: CbrResponse): String {
        val dateStr = parseDate(response.Date)

        val sb = StringBuilder()
        sb.append("\ud83d\udcca Курсы валют ЦБ РФ на $dateStr\n\n")

        val popular = listOf("USD", "EUR", "CNY", "GBP", "JPY", "CHF", "AZN", "KZT", "UAH", "BYN")
        val popularValutes = response.Valute.filterKeys { it in popular }
            .toList().sortedBy { it.second.CharCode }

        if (popularValutes.isNotEmpty()) {
            sb.append("\ud83d\udcb0 Популярные валюты:\n")
            for ((_, v) in popularValutes) {
                val change = v.Value - v.Previous
                val changeStr = if (change > 0) "\u25b2 +${"%.2f".format(change)}" else if (change < 0) "\u25bc ${"%.2f".format(change)}" else "\u25cf 0.00"
                sb.append("  ${v.Nominal} ${v.CharCode}: ${"%.4f".format(v.Value)} \u20bd ($changeStr)\n")
            }
            sb.append("\n")
        }

        val allValutes = response.Valute.values.sortedBy { it.CharCode }
        sb.append("\ud83d\udccb Все валюты:\n")
        for (v in allValutes) {
            sb.append("  ${v.Nominal} ${v.CharCode} | ${v.Name}: ${"%.4f".format(v.Value)} \u20bd\n")
        }

        return sb.toString()
    }

    fun formatCurrencyRate(response: CbrResponse, charCode: String): String {
        val valute = response.Valute[charCode]
        if (valute == null) {
            return "\u274c Валюта '$charCode' не найдена.\n\nДоступные коды:\n${getAllCurrencyCodes(response)}"
        }

        val dateStr = parseDate(response.Date)
        val change = valute.Value - valute.Previous
        val changeStr = if (change > 0) "\u25b2 +${"%.2f".format(change)}" else if (change < 0) "\u25bc ${"%.2f".format(change)}" else "\u25cf 0.00"

        return """
\ud83d\udcb1 Курс ${valute.CharCode} на $dateStr

  Валюта: ${valute.Name}
  Код: ${valute.CharCode}
  Номинал: ${valute.Nominal}
  Курс: ${valute.Nominal} ${valute.CharCode} = ${"%.4f".format(valute.Value)} \u20bd
  Изменение: $changeStr
        """.trimIndent()
    }

    fun formatSearchResults(response: CbrResponse, query: String): String {
        val q = query.lowercase()
        val results = response.Valute.values.filter {
            it.CharCode.lowercase().contains(q) || it.Name.lowercase().contains(q)
        }.sortedBy { it.CharCode }

        if (results.isEmpty()) {
            return "\u274c По запросу '$query' ничего не найдено.\n\nДоступные валюты:\n${getAllCurrencyCodes(response)}"
        }

        val dateStr = parseDate(response.Date)

        val sb = StringBuilder()
        sb.append("\ud83d\udd0d Результаты поиска '$query' на $dateStr:\n\n")
        for (v in results) {
            sb.append("  ${v.Nominal} ${v.CharCode} | ${v.Name}: ${"%.4f".format(v.Value)} \u20bd\n")
        }
        return sb.toString()
    }

    private fun getAllCurrencyCodes(response: CbrResponse): String {
        return response.Valute.values.map { it.CharCode }.joinToString(", ")
    }

    private fun parseDate(dateStr: String): String {
        return try {
            val parts = dateStr.split("T")
            val datePart = parts[0]
            val dateComponents = datePart.split("-")
            if (dateComponents.size >= 3) {
                val day = dateComponents[2].toInt()
                val month = dateComponents[1].toInt()
                val year = dateComponents[0].toInt()
                "$day ${monthNames[month]} $year г."
            } else {
                dateStr
            }
        } catch (e: Exception) {
            log.debug("Failed to parse date: $dateStr", e)
            dateStr
        }
    }
}
