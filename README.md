# bank-mcp

[![CI](https://github.com/saimw163-maker/bank-mcp/actions/workflows/ci.yml/badge.svg)](https://github.com/saimw163-maker/bank-mcp/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

MCP-сервер ([Model Context Protocol](https://modelcontextprotocol.io)) с официальными курсами валют ЦБ РФ. Даёт AI-клиентам (Claude Desktop, Cursor и другие MCP-совместимые инструменты) актуальные курсы валют через пять инструментов.

## Инструменты

| Инструмент | Описание |
|---|---|
| `get_all_rates` | Все курсы валют ЦБ РФ на текущую дату |
| `get_currency_rate` | Курс конкретной валюты по коду (USD, EUR, CNY, GBP, JPY, ...) |
| `search_currencies` | Поиск валют по коду или названию (поддерживает запросы на русском и английском) |
| `currencies_list` | Полный список валют с названиями и числовыми кодами |
| `health_check` | Проверка работоспособности сервера и доступности источников |

## Источники данных

1. **Основной** — JSON-зеркало [`cbr-xml-daily.ru/daily_json.js`](https://www.cbr-xml-daily.ru/daily_json.js)
2. **Запасной** — официальная HTML-страница [`cbr.ru/currency_base/daily/`](https://cbr.ru/currency_base/daily/)

Источники опрашиваются параллельно, используется первый успешно ответивший. На каждый источник — до 3 попыток с экспоненциальной задержкой (1s → 2s → 4s), общий бюджет отказа — 30 секунд.

**Кэширование:** ответ кэшируется на 30 минут. Если источники недоступны, отдаётся устаревший (stale) кэш с прошлых успешных запросов — сервер деградирует плавно, а не отказывает целиком.

**TLS-нюанс:** сертификат cbr.ru подписан HARICA, корневой сертификат которой отсутствует в стандартном хранилище JDK. В ресурсы включена цепочка [`cbr-chain.pem`](src/main/resources/cbr-chain.pem), которой расширяется доверие (`CbrExchangeService.buildSslContext`).

## Сборка и запуск

Требования: JDK 17+ (Gradle и зависимости подтянет wrapper).

```bash
./gradlew build          # сборка + тесты
./gradlew installDist    # установка в build/install/bank-mcp-server
build/install/bank-mcp-server/bin/bank-mcp-server   # запуск (транспорт — stdio)
```

Сервер общается по stdio: stdout занят только протоколом MCP, логи пишутся в stderr — это нормально и необходимо.

## Подключение к MCP-клиенту

Укажите в конфигурации клиента абсолютный путь к установленному бинарнику, например `mcp.json` (Claude Desktop / другие клиенты):

```json
{
  "mcpServers": {
    "cb-rates": {
      "command": "/абсолютный/путь/к/bank-mcp/build/install/bank-mcp-server/bin/bank-mcp-server",
      "args": []
    }
  }
}
```

После каждого изменения кода не забывайте пересобирать: `./gradlew installDist`.

## Структура проекта

```
src/main/kotlin/com/example/bankmcp/
├── Main.kt                       # точка входа
├── config/AppConfig.kt           # настройки (имя сервера, URL основного источника)
├── cbrexchange/
│   ├── CbrExchangeService.kt     # загрузка курсов: гонка источников, retry, кэш, SSL
│   ├── CbrExchangeProvider.kt    # фасад для MCP-инструментов
│   ├── CbrHtmlParser.kt          # парсер запасного HTML-источника (cbr.ru)
│   ├── CbrFormatter.kt           # форматирование выдачи для LLM
│   └── CbrModels.kt              # модели данных ЦБ
├── mcpserver/McpServer.kt        # регистрация инструментов и stdio-транспорт
└── util/TtlCache.kt              # кэш с TTL и stale-фолбэком
```

## Разработка

```bash
./gradlew test    # юнит-тесты (парсер на снапшоте реальной страницы ЦБ)
```

CI: GitHub Actions ([.github/workflows/ci.yml](.github/workflows/ci.yml)) — сборка и тесты на каждый push и pull request.

## Лицензия

[MIT](LICENSE)