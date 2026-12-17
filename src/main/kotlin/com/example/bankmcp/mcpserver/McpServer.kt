package com.example.bankmcp.mcpserver

import com.example.bankmcp.config.AppConfig
import com.example.bankmcp.cbrexchange.CbrExchangeProvider
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import io.modelcontextprotocol.kotlin.sdk.types.*
import kotlinx.io.asSource
import kotlinx.io.asSink
import kotlinx.io.buffered
import kotlinx.serialization.json.*
import kotlinx.coroutines.awaitCancellation
import org.slf4j.LoggerFactory

internal class McpServer(
    private val cbrProvider: CbrExchangeProvider,
    private val config: AppConfig
) {
    private val log = LoggerFactory.getLogger(McpServer::class.java)

    suspend fun run() {
        val server = Server(
            serverInfo = Implementation(
                name = config.serverName,
                version = config.serverVersion
            ),
            options = ServerOptions(
                capabilities = ServerCapabilities(
                    tools = ServerCapabilities.Tools(listChanged = false)
                )
            )
        )

        server.addTool(
            Tool(
                name = "get_all_rates",
                description = "Get all currency exchange rates from the Central Bank of Russia (CBR). Returns rates for all available currencies including popular ones (USD, EUR, CNY, etc.).",
                inputSchema = ToolSchema(
                    properties = buildJsonObject {},
                    required = emptyList()
                )
            )
        ) { _: CallToolRequest ->
            handleGetAllRates()
        }

        server.addTool(
            Tool(
                name = "get_currency_rate",
                description = "Get the exchange rate for a specific currency from the Central Bank of Russia. Use the currency code (e.g., USD, EUR, CNY, GBP, JPY).",
                inputSchema = ToolSchema(
                    properties = buildJsonObject {
                        put("currency_code", buildJsonObject {
                            put("type", JsonPrimitive("string"))
                            put("description", JsonPrimitive("Currency code, e.g. USD, EUR, CNY, GBP, JPY, CHF, AZN, KZT, UAH, BYN"))
                        })
                    },
                    required = listOf("currency_code")
                )
            )
        ) { request: CallToolRequest -> handleGetCurrencyRate(request) }

        server.addTool(
            Tool(
                name = "search_currencies",
                description = "Search for currencies by name or code. Returns matching currencies with their exchange rates.",
                inputSchema = ToolSchema(
                    properties = buildJsonObject {
                        put("query", buildJsonObject {
                            put("type", JsonPrimitive("string"))
                            put("description", JsonPrimitive("Search query - currency code (e.g. USD) or name part (e.g. 'доллар', 'franc', 'yuan'))"))
                        })
                    },
                    required = listOf("query")
                )
            )
        ) { request: CallToolRequest -> handleSearchCurrencies(request) }

        server.addTool(
            Tool(
                name = "currencies_list",
                description = "Get a complete list of all available currencies with their full names and numeric codes.",
                inputSchema = ToolSchema(
                    properties = buildJsonObject {},
                    required = emptyList()
                )
            )
        ) { _: CallToolRequest ->
            handleCurrenciesList()
        }

        // Health check tool - quick connectivity verification
        server.addTool(
            Tool(
                name = "health_check",
                description = "Check if the MCP server is running and connected. Returns server info and status.",
                inputSchema = ToolSchema(
                    properties = buildJsonObject {},
                    required = emptyList()
                )
            )
        ) { _: CallToolRequest -> handleHealthCheck() }

        val transport = StdioServerTransport(
            System.`in`.asSource().buffered(),
            System.out.asSink().buffered()
        ) { }
        server.createSession(transport)
        awaitCancellation()
    }

    private suspend fun handleGetAllRates(): CallToolResult {
        return try {
            val rates = cbrProvider.getAllRates()
            CallToolResult(content = listOf(TextContent(rates)))
        } catch (e: Exception) {
            log.error("get_all_rates failed", e)
            CallToolResult(
                content = listOf(TextContent(
                    "Error fetching CBR rates: ${e.message}. " +
                        "The CBR API may be temporarily unavailable; retry shortly."
                )),
                isError = true
            )
        }
    }

    private suspend fun handleGetCurrencyRate(request: CallToolRequest): CallToolResult {
        val arguments = request.arguments
        val currencyCode = arguments?.get("currency_code")?.jsonPrimitive?.contentOrNull
            ?: return CallToolResult(
                content = listOf(TextContent("Missing required argument: currency_code")),
                isError = true
            )

        if (currencyCode.isBlank()) {
            return CallToolResult(
                content = listOf(TextContent("currency_code cannot be empty")),
                isError = true
            )
        }

        return try {
            val rate = cbrProvider.getCurrencyRate(currencyCode)
            CallToolResult(content = listOf(TextContent(rate)))
        } catch (e: Exception) {
            log.error("get_currency_rate failed for $currencyCode", e)
            CallToolResult(
                content = listOf(TextContent("Error fetching rate for $currencyCode: ${e.message}")),
                isError = true
            )
        }
    }

    private suspend fun handleSearchCurrencies(request: CallToolRequest): CallToolResult {
        val arguments = request.arguments
        val query = arguments?.get("query")?.jsonPrimitive?.contentOrNull
            ?: return CallToolResult(
                content = listOf(TextContent("Missing required argument: query")),
                isError = true
            )

        if (query.isBlank()) {
            return CallToolResult(
                content = listOf(TextContent("query cannot be empty")),
                isError = true
            )
        }

        return try {
            val results = cbrProvider.searchCurrencies(query)
            CallToolResult(content = listOf(TextContent(results)))
        } catch (e: Exception) {
            log.error("search_currencies failed for '$query'", e)
            CallToolResult(
                content = listOf(TextContent("Error searching currencies for '$query': ${e.message}")),
                isError = true
            )
        }
    }

    private suspend fun handleCurrenciesList(): CallToolResult {
        return try {
            val list = cbrProvider.getCurrenciesList()
            CallToolResult(content = listOf(TextContent(list)))
        } catch (e: Exception) {
            log.error("currencies_list failed", e)
            CallToolResult(
                content = listOf(TextContent("Error fetching currency list: ${e.message}")),
                isError = true
            )
        }
    }

    private suspend fun handleHealthCheck(): CallToolResult {
        // buildJsonObject вместо интерполяции строк: текст ошибки может содержать кавычки
        val payload = buildJsonObject {
            put("server", config.serverName)
            put("version", config.serverVersion)
            put("cbrApiUrl", config.cbrApiUrl)
            try {
                // Quick validation - try to get rates (may use cache)
                cbrProvider.getAllRates()
                put("status", "ok")
                put("message", "MCP server is operational")
            } catch (e: Exception) {
                put("status", "degraded")
                put("error", e.message ?: "unknown error")
                put("message", "Server running but CBR API unavailable")
            }
        }
        val degraded = payload["status"]?.jsonPrimitive?.contentOrNull == "degraded"
        return CallToolResult(content = listOf(TextContent(payload.toString())), isError = degraded)
    }
}
