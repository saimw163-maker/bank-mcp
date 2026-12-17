package com.example.bankmcp.cbrexchange

import com.example.bankmcp.config.AppConfig
import com.example.bankmcp.util.TtlCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.min
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

class CbrExchangeService(private val config: AppConfig) {
    private val log = LoggerFactory.getLogger(CbrExchangeService::class.java)

    private val cache = TtlCache<String, CbrResponse>(30 * 60 * 1000L)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // Стандартный JDK cacerts не содержит корень HARICA TLS RSA Root CA 2021, которым подписан
    // сертификат cbr.ru, поэтому доверие расширяем приложенной цепочкой ЦБ РФ.
    private val sslContext: SSLContext by lazy { buildSslContext() }

    private fun buildSslContext(): SSLContext {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType())
        val cacerts = java.io.File(System.getProperty("java.home"), "lib/security/cacerts")
        val loaded = if (cacerts.exists()) {
            runCatching { cacerts.inputStream().use { ks.load(it, "changeit".toCharArray()) } }.isSuccess
        } else false
        if (!loaded) runCatching { ks.load(null, null) }

        val cf = CertificateFactory.getInstance("X.509")
        CbrExchangeService::class.java.getResourceAsStream("/cbr-chain.pem")?.use { input ->
            var i = 0
            for (cert in cf.generateCertificates(input)) {
                ks.setCertificateEntry("cbr-chain-$i", cert)
                i++
            }
        }

        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(ks)
        return SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, SecureRandom()) }
    }

    private data class Source(
        val name: String,
        val url: String,
        val accept: String,
        val parse: (String) -> CbrResponse
    )

    // Основной источник — JSON-зеркало, запасной — официальная страница ЦБ.
    // Запросы идут параллельно, используется первый успешно полученный.
    private val sources = listOf(
        Source(
            name = "mirror JSON (cbr-xml-daily.ru)",
            url = config.cbrApiUrl,
            accept = "application/json, text/javascript, */*",
            parse = { body -> json.decodeFromString<CbrResponse>(body) }
        ),
        Source(
            name = "official HTML (cbr.ru)",
            url = "https://cbr.ru/currency_base/daily/",
            accept = "text/html,application/xhtml+xml",
            parse = CbrHtmlParser::parse
        )
    )

    private val attemptsPerSource = 3
    private val retryDelayMillis = 1000L
    // Общий бюджет на все попытки всех источников: быстрее отказ при проблемах
    private val fallbackBudgetMillis = 30_000L

    /**
     * Получение курсов валют с приоритетом кэша.
     * Последовательность: кэш -> fallback с отказом -> устаревший кэш -> исключение.
     */
    suspend fun getDailyRates(): CbrResponse {
        // 1. Возвращаем свежий ответ из кэша, если он есть и не устарел
        val cached = cache.get("daily")
        if (cached != null) return cached

        // 2. Кэша нет — пытаемся получить данные с fallback-механизмом
        try {
            val response = fetchWithFallback()
            cache.set("daily", response)
            return response
        } catch (e: Exception) {
            // 3. Запрос не удался — отдаём stale-данные из кэша,
            // если раньше уже были успешные запросы
            val stale = cache.getStale("daily")
            if (stale != null) {
                log.warn("All CBR sources failed, serving stale data from {}", stale.Date, e)
                return stale
            }
            // 4. Никогда не получали данных — пробуем одну последнюю попытку
            throw ResourceUnavailableException("CBR API unavailable", e)
        }
    }

    private suspend fun fetchWithFallback(): CbrResponse {
        val channel = Channel<CbrResponse>(Channel.UNLIMITED)
        // Отдельный scope: гонка источников не должна ждать завершения всех участников.
        // cancel() в finally гарантированно снимает проигравшие запросы.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            sources.forEach { source ->
                scope.async {
                    runCatching { fetchSource(source) }
                        .onSuccess { response ->
                            log.info("CB rates fetched from {}", source.name)
                            channel.trySend(response)
                        }
                        .onFailure { e ->
                            // Отмена проигравшей гонки — нормальная ситуация, не ошибка источника
                            if (e !is CancellationException) {
                                log.warn("CB source {} failed: {}", source.name, e.message)
                            }
                        }
                }
            }
            return withTimeoutOrNull(fallbackBudgetMillis) { channel.receive() }
                ?: throw ResourceUnavailableException("Failed to fetch CB rates from all sources")
        } finally {
            scope.cancel()
        }
    }

    private suspend fun fetchSource(source: Source): CbrResponse {
        var lastError: Exception? = null
        var delayMillis = retryDelayMillis
        repeat(attemptsPerSource) { attempt ->
            if (attempt > 0) delay(delayMillis)
            delayMillis = min(delayMillis * 2, 10_000L) // экспоненциальная задержка: 1s, 2s, 4s...
            try {
                val body = fetchBody(source.url, source.accept)
                return source.parse(body)
            } catch (e: Exception) {
                lastError = e
                log.warn(
                    "{} attempt {}/{} failed: {}",
                    source.name, attempt + 1, attemptsPerSource, e.message
                )
            }
        }
        throw lastError ?: ResourceUnavailableException("CBR source ${source.name} failed")
    }

    /**
     * Исключение, когда CBR API недоступен после всех попыток.
     * Содержит информацию о последней ошибке для отображения пользователю.
     */
    class ResourceUnavailableException(
        message: String,
        cause: Throwable? = null
    ) : RuntimeException(message, cause)

    // HttpURLConnection блокирующий: выполняем в IO-диспетчере,
    // не занимая потоки, на которых крутится MCP-сервер
    private suspend fun fetchBody(url: String, accept: String): String = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            if (connection is HttpsURLConnection) {
                connection.sslSocketFactory = sslContext.socketFactory
            }
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", accept)
            connection.setRequestProperty("User-Agent", "bank-mcp/1.0")
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000

            val responseCode = connection.responseCode
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw RuntimeException("HTTP error code: $responseCode")
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
