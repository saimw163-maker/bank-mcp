package com.example.bankmcp.config

import kotlinx.serialization.Serializable

@Serializable
data class AppConfig(
    val serverName: String = "cb-rates-mcp-server",
    val serverVersion: String = "1.0.0",
    val cbrApiUrl: String = "https://www.cbr-xml-daily.ru/daily_json.js"
)
