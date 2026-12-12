package com.lyrvo.app.lyrics

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The Japanese dictionary used for romanization. It is not part of the app: the user downloads it once
 * from Maven Central (the Kuromoji ipadic jar, Apache 2.0), checked against the SHA-1 Maven publishes.
 */
object DictionaryPack {
    private const val JAR =
        "https://repo1.maven.org/maven2/com/atilika/kuromoji/kuromoji-ipadic/0.9.0/kuromoji-ipadic-0.9.0.jar"
    private const val ENTRY_DIR = "com/atilika/kuromoji/ipadic/"

    fun dir(c: Context) = File(c.applicationContext.filesDir, "ja-dict")
    fun installed(c: Context) = File(dir(c), "ok").exists()
    fun sizeMb(c: Context) = (dir(c).listFiles().orEmpty().sumOf { it.length() } / 1_000_000).toInt()

    fun delete(c: Context) {
        dir(c).deleteRecursively()
        PhoneRomanizer.reset()
    }

    /** Blocking. Throws on any problem and leaves nothing half-installed. */
    fun download(c: Context) {
        val target = dir(c)
        val temp = File(c.cacheDir, "kuromoji.jar")
        try {
            val expected = String(open("$JAR.sha1").use { it.readBytes() }).trim().take(40).lowercase()
            val digest = MessageDigest.getInstance("SHA-1")
            open(JAR).use { input ->
                temp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != expected) throw java.io.IOException("The download did not match its checksum")

            target.deleteRecursively()
            target.mkdirs()
            var files = 0
            ZipInputStream(temp.inputStream()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory || !e.name.startsWith(ENTRY_DIR) || !e.name.endsWith(".bin")) continue
                    File(target, e.name.removePrefix(ENTRY_DIR)).outputStream().use { zip.copyTo(it) }
                    files++
                }
            }
            if (files == 0) throw java.io.IOException("Dictionary files not found in the download")
            File(target, "ok").writeText("1")
            PhoneRomanizer.reset()
        } catch (e: Exception) {
            target.deleteRecursively()
            throw e
        } finally {
            temp.delete()
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 15_000
        readTimeout = 30_000
        if (responseCode != 200) throw java.io.IOException("Download failed (HTTP $responseCode)")
        inputStream
    }
}
