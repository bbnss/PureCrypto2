package com.bbnss.purecrypto2.data.provider

import com.bbnss.purecrypto2.core.net.HttpJson
import com.bbnss.purecrypto2.data.identity.CoinIdentityResolver
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import java.io.File

object Fixtures {
    fun read(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("fixtures/$name")) { "missing fixture $name" }.readText()

    fun json(name: String, code: Int = 200, headers: Map<String, String> = emptyMap()): MockResponse =
        MockResponse.Builder().code(code).body(read(name)).apply {
            addHeader("Content-Type", "application/json")
            headers.forEach { (k, v) -> addHeader(k, v) }
        }.build()

    fun http() = HttpJson(OkHttpClient())

    /** The real mapping table shipped in the app. */
    fun resolver() = CoinIdentityResolver {
        File("src/main/assets/coin_ids.json").takeIf { it.exists() }?.readText()
            ?: File("app/src/main/assets/coin_ids.json").readText()
    }
}

inline fun <T> withServer(block: (MockWebServer) -> T): T {
    val server = MockWebServer()
    server.start()
    try {
        return block(server)
    } finally {
        server.close()
    }
}
