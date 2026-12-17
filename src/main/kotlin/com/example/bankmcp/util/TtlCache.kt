package com.example.bankmcp.util

import java.util.concurrent.ConcurrentHashMap

class TtlCache<K, V>(
    private val ttlMillis: Long
) {
    private data class Entry<V>(
        val value: V,
        val createdAt: Long = System.currentTimeMillis()
    )

    private val map = ConcurrentHashMap<K, Entry<V>>()

    fun get(key: K): V? {
        val entry = map[key] ?: return null
        if (System.currentTimeMillis() - entry.createdAt > ttlMillis) {
            return null
        }
        return entry.value
    }

    /**
     * Значение без учёта TTL: для stale-фолбэка, когда свежее получить не удалось.
     * Просроченная запись намеренно остаётся в кэше — иначе getStale() после
     * истёкшего TTL в get() всегда возвращал бы null; запись перезаписывается
     * следующим успешным set().
     */
    fun getStale(key: K): V? {
        return map[key]?.value
    }

    fun set(key: K, value: V) {
        map[key] = Entry(value)
    }
}
