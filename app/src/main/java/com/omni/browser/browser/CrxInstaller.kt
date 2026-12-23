package com.omni.browser.browser

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Installs a real extension from the Chrome Web Store.
 *
 * A store link is turned into the extension id, the id is turned into the official
 * CRX download endpoint, the CRX header is stripped (CRX3 is a zip with a prefix)
 * and the unpacked folder is handed to [ExtensionsRepository.installZip], which
 * reads manifest.json and stores the content scripts.
 *
 * What can run: content scripts (js + css) matched by the manifest. What cannot:
 * background service workers, the `chrome.*` APIs a service worker needs and
 * network interception — the installer reports those as unsupported instead of
 * pretending they work.
 */
object CrxInstaller {

    private const val CRX_ENDPOINT =
        "https://clients2.google.com/service/update2/crx?response=redirect" +
            "&prodversion=125.0&acceptformat=crx2,crx3&x=id%3D"

    private val ID_PATTERN = Regex("[a-p]{32}")

    /** Turns a store link, a CRX link or a bare extension id into the id. */
    fun extensionId(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (ID_PATTERN.matches(text)) return text
        ID_PATTERN.find(text)?.let { return it.value }
        return null
    }

    fun crxUrl(id: String): String = CRX_ENDPOINT + id + "%26uc"

    /**
     * Downloads and installs [id]. Blocking: call it from a worker thread.
     * Throws with a human readable message when something is wrong.
     */
    fun installFromStore(context: Context, input: String): Result<ExtensionInfo> {
        val id = extensionId(input)
            ?: return Result.failure(IllegalArgumentException("That is not a Chrome Web Store link or extension id"))
        return runCatching {
            val crx = download(id)
            val zip = stripCrx(crx, File(context.cacheDir, "omni-crx-$id.zip"))
            ExtensionsRepository.installZip(context, Uri.fromFile(zip)).getOrThrow()
        }
    }

    /**
     * Installs a file the user picked: a `.crx` straight from the store, or an
     * ordinary `.zip`. The CRX header is stripped when it is there.
     */
    fun installFile(context: Context, uri: Uri): Result<ExtensionInfo> = runCatching {
        val name = uri.lastPathSegment ?: "extension"
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read the selected file")
        if (bytes.size < 32) throw IllegalStateException("That file is empty")
        if (bytes.size > 64 * 1024 * 1024) throw IllegalStateException("That file is too large")
        val target = File(context.cacheDir, "omni-picked-" + System.currentTimeMillis() + ".zip")
        val zip = stripCrx(bytes, target)
        ExtensionsRepository.installZip(context, Uri.fromFile(zip)).getOrThrow()
    }

    private fun download(id: String): ByteArray {
        val connection = (URL(crxUrl(id)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 40_000
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"
            )
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException(
                    if (code == 404) "The store has no extension with that id"
                    else "The Chrome Web Store answered $code"
                )
            }
            val bytes = connection.inputStream.use { input -> input.readBytes() }
            if (bytes.size < 64) throw IllegalStateException("The store returned an empty file")
            // Google answers with an HTML consent page for some regions/clients
            if (bytes.size > 16 && bytes[0] == '<'.code.toByte()) {
                throw IllegalStateException(
                    "Google answered with a web page instead of a CRX — try the store screen"
                )
            }
            if (bytes.size > 32 * 1024 * 1024) throw IllegalStateException("That extension is too large")
            return bytes
        } finally {
            try {
                connection.disconnect()
            } catch (t: Throwable) {
                // ignore
            }
        }
    }

    /**
     * CRX3 layout: "Cr24", u32 version, then for CRX3 a u32 header size and that
     * many bytes of protobuf; for CRX2 three length-prefixed keys. The zip starts
     * right after the header.
     */
    private fun stripCrx(bytes: ByteArray, target: File): File {
        if (bytes.size < 16) throw IllegalStateException("That file is not a CRX package")
        val isCrx = bytes[0] == 'C'.code.toByte() && bytes[1] == 'r'.code.toByte() &&
            bytes[2] == '2'.code.toByte() && bytes[3] == '4'.code.toByte()
        var offset = 0
        if (isCrx) {
            val version = readU32(bytes, 4)
            offset = when (version) {
                3 -> 12 + readU32(bytes, 8)
                2 -> 16 + readU32(bytes, 8) + readU32(bytes, 12)
                else -> throw IllegalStateException("Unsupported CRX version $version")
            }
        } else if (bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            offset = 0 // already a plain zip
        } else {
            throw IllegalStateException("That file is not a CRX or zip package")
        }
        if (offset >= bytes.size) throw IllegalStateException("The CRX header is broken")
        target.parentFile?.mkdirs()
        target.writeBytes(bytes.copyOfRange(offset, bytes.size))
        return target
    }

    private fun readU32(bytes: ByteArray, at: Int): Int {
        if (at + 4 > bytes.size) throw IllegalStateException("The CRX header is broken")
        return (bytes[at].toInt() and 0xFF) or
            ((bytes[at + 1].toInt() and 0xFF) shl 8) or
            ((bytes[at + 2].toInt() and 0xFF) shl 16) or
            ((bytes[at + 3].toInt() and 0xFF) shl 24)
    }
}
