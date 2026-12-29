package com.omni.browser.browser

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 30.3: the abusive-ads list. It names domains that run deceptive ads and popups that trap the
 * reader. Blocking these is part of every level except Off, and it applies to a site's
 * sub-resources and to popups. It never blocks a page the reader opens by typing an address.
 *
 * The list is stored encrypted (AES-256-GCM) on the device. The app refreshes it in the
 * background at most once a day from [SOURCE_URL]. A download is kept only when it decrypts;
 * a bad or missing file leaves the list empty, so a failed update never breaks browsing.
 *
 * The key is derived from a fixed label, so the file is not readable as plain text and an
 * edited file fails to decrypt. The key ships inside the app, so this is not a secret: it
 * protects the list from casual reading and tampering, not from a determined person.
 * The file format and the build tool are in abuse/FORMAT.txt and tools/abuse-list/build.js.
 */
object AbuseList {

    const val SOURCE_URL = "https://raw.githubusercontent.com/petchneverdieth99-dot/Omni/main/abuse/abuse-list.bin"

    private const val FILE = "abuse-list.bin"
    private const val PREFS = "omni_abuse_list"
    private const val KEY_CHECKED = "checkedAt"
    private const val CHECK_EVERY_MS = 24L * 60 * 60 * 1000
    private const val MAX_BYTES = 4 * 1024 * 1024
    private const val KEY_LABEL = "omni-abuse-list-v1"

    @Volatile
    private var domains: Set<String> = emptySet()

    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "omni-abuse-list").apply { isDaemon = true }
    }

    /** How many domains are on the list now (for the settings screen). */
    fun count(): Int = domains.size

    private fun key(): SecretKeySpec =
        SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(KEY_LABEL.toByteArray(Charsets.UTF_8)), "AES")

    /** The plain text of [blob] (12-byte IV, then ciphertext and tag), or null when it does not decrypt. */
    fun decrypt(blob: ByteArray): String? {
        if (blob.size <= 12 + 16) return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
            String(cipher.doFinal(blob, 12, blob.size - 12), Charsets.UTF_8)
        } catch (t: Throwable) {
            null
        }
    }

    /** One domain per line; blank lines and lines starting with # are skipped. */
    fun parse(text: String): Set<String> {
        val result = HashSet<String>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim().lowercase()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            if (!line.contains('.') || line.length > 253 || line.any { it.isWhitespace() }) return@forEach
            result.add(line)
        }
        return result
    }

    /** Reads the saved list from the device. Safe to call on any thread that is not the UI thread. */
    fun load(context: Context) {
        val file = File(context.applicationContext.filesDir, FILE)
        domains = try {
            if (file.exists()) decrypt(file.readBytes())?.let { parse(it) } ?: emptySet() else emptySet()
        } catch (t: Throwable) {
            emptySet()
        }
    }

    /** True when the host of [url], or one of the domains above it, is on the abusive-ads list. */
    fun matches(url: String): Boolean {
        val list = domains
        if (list.isEmpty()) return false
        var host = AdRules.hostOf(url)?.lowercase() ?: return false
        while (true) {
            if (list.contains(host)) return true
            val dot = host.indexOf('.')
            if (dot < 0) return false
            host = host.substring(dot + 1)
        }
    }

    /**
     * Loads the saved list and, when the last check is over a day old, refreshes it. All of it runs
     * on a background thread; the caller never waits.
     */
    fun startInBackground(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        worker.execute {
            load(app)
            if (System.currentTimeMillis() - prefs.getLong(KEY_CHECKED, 0L) < CHECK_EVERY_MS) return@execute
            try {
                refreshNow(app)
            } catch (t: Throwable) {
                // a failed refresh keeps the list that is already on the device
            }
            prefs.edit().putLong(KEY_CHECKED, System.currentTimeMillis()).apply()
        }
    }

    /** Downloads the list. Keeps the new file only when it decrypts; otherwise nothing changes. */
    private fun refreshNow(app: Context) {
        val blob = download(SOURCE_URL) ?: return
        val text = decrypt(blob) ?: return
        val parsed = parse(text)
        val file = File(app.filesDir, FILE)
        val temp = File(app.filesDir, "$FILE.tmp")
        temp.writeBytes(blob)
        file.delete()
        if (!temp.renameTo(file)) temp.delete()
        domains = parsed
    }

    private fun download(source: String): ByteArray? {
        val connection = URL(source).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = true
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > MAX_BYTES) return null
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } catch (t: Throwable) {
            null
        } finally {
            connection.disconnect()
        }
    }
}
