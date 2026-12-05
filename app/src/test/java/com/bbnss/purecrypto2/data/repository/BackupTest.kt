package com.bbnss.purecrypto2.data.repository

import com.bbnss.purecrypto2.core.net.AppJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupTest {
    private val repo = BackupRepository(
        // parse() doesn't touch the repositories.
        watchlist = WatchlistRepository(dao = throwingProxy()),
        portfolio = PortfolioRepository(dao = throwingProxy()),
        alerts = AlertRepository(dao = throwingProxy()),
    )

    @Test
    fun roundTripsThroughJson() {
        val file = BackupFile(
            format = BackupFile.FORMAT,
            exportedAt = 1L,
            favorites = listOf(BackupFavorite("bitcoin", "BTC", "Bitcoin")),
            transactions = listOf(BackupTransaction("bitcoin", "BTC", "Bitcoin", null, "BUY", 0.5, 40_000.0, "EUR", 10L, "note")),
            alerts = listOf(BackupAlert("bitcoin", "BTC", "Bitcoin", "PRICE_ABOVE", 60_000.0, "EUR")),
        )
        val json = AppJson.encodeToString(BackupFile.serializer(), file)
        // The marker fields must be in the file, not left to defaults.
        assertTrue(json.contains("\"format\":\"specula-backup\""))
        assertTrue(json.contains("\"version\":1"))
        assertEquals(file, repo.parse(json))
    }

    @Test
    fun rejectsForeignOrCorruptFiles() {
        for (json in listOf("{}", "not json", """{"exportedAt":1}""", """{"format":"other","exportedAt":1}""",
            """{"format":"specula-backup","exportedAt":1,"version":99}""",
            """{"format":"specula-backup","exportedAt":1,"transactions":[{"coinId":"b","symbol":"B","name":"B","type":"BUY","quantity":-1,"currency":"EUR","timestamp":1}]}""")) {
            try {
                repo.parse(json)
                fail("accepted: $json")
            } catch (_: InvalidBackupException) {
            }
        }
    }

    private inline fun <reified T> throwingProxy(): T = java.lang.reflect.Proxy.newProxyInstance(
        T::class.java.classLoader, arrayOf(T::class.java),
    ) { _, method, _ -> throw UnsupportedOperationException(method.name) } as T
}
