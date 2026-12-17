package com.example.bankmcp.cbrexchange

import java.util.regex.Pattern

/**
 * Парсер официальной страницы ежедневных курсов ЦБ РФ
 * (https://cbr.ru/currency_base/daily/).
 *
 * Запасной источник данных, если зеркало cbr-xml-daily.ru недоступно.
 * Страница содержит таблицу из 5 колонок:
 * NumCode | CharCode | Nominal | Name | Value (десятичная запятая).
 * Дата таблицы — в атрибуте data-default-value (dd.MM.yyyy).
 * Предыдущий курс на странице не публикуется, поэтому Previous = Value.
 */
object CbrHtmlParser {

    private val rowPattern = Pattern.compile(
        "<tr>\\s*<td>(\\d{3})</td>\\s*<td>([A-Z]{3})</td>\\s*<td>(\\d+)</td>\\s*<td>([^<]+)</td>\\s*<td>([^<]+)</td>\\s*</tr>"
    )

    private val datePattern = Pattern.compile("data-default-value=\"(\\d{2})\\.(\\d{2})\\.(\\d{4})\"")

    private val isoDatePattern = Pattern.compile("\"DT\":\"(\\d{4}-\\d{2}-\\d{2})")

    fun parse(html: String): CbrResponse {
        val valutes = LinkedHashMap<String, Valute>()
        val matcher = rowPattern.matcher(html)
        while (matcher.find()) {
            val numCode = matcher.group(1)
            val charCode = matcher.group(2)
            val nominal = matcher.group(3).toInt()
            val name = matcher.group(4).trim()
            val value = matcher.group(5).replace(',', '.').toDouble()
            valutes[charCode] = Valute(
                ID = "",
                NumCode = numCode,
                CharCode = charCode,
                Nominal = nominal,
                Name = name,
                Value = value,
                Previous = value
            )
        }
        require(valutes.isNotEmpty()) { "CBR HTML: currency rows not found" }

        val dateMatcher = datePattern.matcher(html)
        val isoMatcher = isoDatePattern.matcher(html)
        val date = if (dateMatcher.find()) {
            "${dateMatcher.group(3)}-${dateMatcher.group(2)}-${dateMatcher.group(1)}"
        } else if (isoMatcher.find()) {
            isoMatcher.group(1)
        } else {
            ""
        }

        return CbrResponse(
            Date = date,
            PreviousDate = date,
            Timestamp = "",
            Valute = valutes
        )
    }
}
