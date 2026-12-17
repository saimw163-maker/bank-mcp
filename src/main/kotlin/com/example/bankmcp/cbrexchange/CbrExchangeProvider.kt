package com.example.bankmcp.cbrexchange

import com.example.bankmcp.config.AppConfig

class CbrExchangeProvider(private val config: AppConfig) {
    private val service = CbrExchangeService(config)

    suspend fun getAllRates(): String {
        val response = service.getDailyRates()
        return CbrFormatter.formatResponse(response)
    }

    suspend fun getCurrencyRate(charCode: String): String {
        val response = service.getDailyRates()
        return CbrFormatter.formatCurrencyRate(response, charCode.uppercase())
    }

    suspend fun searchCurrencies(query: String): String {
        val response = service.getDailyRates()
        return CbrFormatter.formatSearchResults(response, query)
    }

    suspend fun getCurrenciesList(): String {
        val response = service.getDailyRates()
        val allValutes = response.Valute.values.sortedBy { it.CharCode }
        val sb = StringBuilder()
        sb.append("📋 Полный список валют ЦБ РФ:\n\n")
        for (v in allValutes) {
            sb.append("  ${v.CharCode} — ${v.Name} (код: ${v.NumCode})\n")
        }
        sb.append("\nВсего: ${allValutes.size} валют")
        return sb.toString()
    }
}
