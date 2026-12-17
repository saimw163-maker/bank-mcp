package com.example.bankmcp

import com.example.bankmcp.config.AppConfig
import com.example.bankmcp.cbrexchange.CbrExchangeProvider
import com.example.bankmcp.mcpserver.McpServer
import io.github.oshai.kotlinlogging.KotlinLoggingConfiguration
import kotlinx.coroutines.runBlocking

fun main() {
    // stdout — канал MCP-протокола: запрещаем стартовый println kotlin-logging
    KotlinLoggingConfiguration.logStartupMessage = false

    val config = AppConfig()
    val provider = CbrExchangeProvider(config)
    val mcpServer = McpServer(provider, config)
    runBlocking {
        mcpServer.run()
    }
}
