package com.lyrvo.app.lyrics

import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object Http {
    private const val USER_AGENT = "Lyrvo/0.1 (https://github.com/Shidh0/lyrvo)"

    /**
     * Returns the body, or null on 404. Throws IOException on any other failure.
     * Cancelling the caller (for example the repository's timeout) disconnects the socket,
     * so a slow server can no longer keep a lookup running past its deadline.
     */
    suspend fun get(url: String): String? = suspendCancellableCoroutine { cont ->
        val conn = URL(url).openConnection() as HttpURLConnection
        cont.invokeOnCancellation { conn.disconnect() }
        Thread {
            try {
                val body = blockingGet(conn)
                if (cont.isActive) cont.resume(body)
            } catch (e: Throwable) {
                if (cont.isActive) cont.resumeWithException(e)
            } finally {
                conn.disconnect()
            }
        }.start()
    }

    private fun blockingGet(conn: HttpURLConnection): String? {
        conn.connectTimeout = 8_000
        conn.readTimeout = 12_000
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        val code = conn.responseCode
        if (code == 404) return null
        if (code !in 200..299) throw IOException("HTTP $code")
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    fun query(params: List<Pair<String, String>>): String =
        params.joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
