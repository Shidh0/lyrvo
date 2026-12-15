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
     * Returns the body, or null on 404 or on any status listed in [soft]. Throws IOException on any other failure.
     * Cancelling the caller (for example the repository's timeout) disconnects the socket,
     * so a slow server can no longer keep a lookup running past its deadline.
     */
    suspend fun get(url: String, soft: Set<Int> = emptySet()): String? = suspendCancellableCoroutine { cont ->
        val conn = URL(url).openConnection() as HttpURLConnection
        cont.invokeOnCancellation { conn.disconnect() }
        Thread {
            try {
                val body = blockingGet(conn, soft)
                if (cont.isActive) cont.resume(body)
            } catch (e: Throwable) {
                if (cont.isActive) cont.resumeWithException(e)
            } finally {
                conn.disconnect()
            }
        }.start()
    }

    /** An answer with its status code, also for 4xx and 5xx (then [body] is the error body, possibly empty). */
    class Reply(val code: Int, val body: String, val etag: String? = null)

    /** Like [get] but never throws because of the status; the caller decides what each status means. */
    suspend fun getReply(url: String, headers: Map<String, String> = emptyMap()): Reply = suspendCancellableCoroutine { cont ->
        val conn = URL(url).openConnection() as HttpURLConnection
        cont.invokeOnCancellation { conn.disconnect() }
        Thread {
            try {
                val reply = blockingReply(conn, headers)
                if (cont.isActive) cont.resume(reply)
            } catch (e: Throwable) {
                if (cont.isActive) cont.resumeWithException(e)
            } finally {
                conn.disconnect()
            }
        }.start()
    }

    private fun blockingReply(conn: HttpURLConnection, headers: Map<String, String>): Reply {
        conn.connectTimeout = 8_000
        conn.readTimeout = 12_000
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        for ((name, value) in headers) conn.setRequestProperty(name, value)
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return Reply(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty(), conn.getHeaderField("ETag"))
    }

    private fun blockingGet(conn: HttpURLConnection, soft: Set<Int>): String? {
        conn.connectTimeout = 8_000
        conn.readTimeout = 12_000
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        val code = conn.responseCode
        if (code == 404 || code in soft) return null
        if (code == 429) throw IOException("HTTP 429: too many requests, try again later")
        if (code !in 200..299) throw IOException("HTTP $code")
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    fun query(params: List<Pair<String, String>>): String =
        params.joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
