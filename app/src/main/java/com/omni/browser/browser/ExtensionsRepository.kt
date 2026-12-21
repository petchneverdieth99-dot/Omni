package com.omni.browser.browser

import android.content.Context
import android.net.Uri
import com.omni.browser.data.Store
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

data class ContentScript(
    val matches: List<String> = emptyList(),
    val js: List<String> = emptyList(),
    val css: List<String> = emptyList(),
    val runAt: String = "document_idle"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("matches", JSONArray(matches))
        put("js", JSONArray(js))
        put("css", JSONArray(css))
        put("runAt", runAt)
    }

    companion object {
        fun fromJson(o: JSONObject): ContentScript = ContentScript(
            matches = o.optJSONArray("matches").toStringList(),
            js = o.optJSONArray("js").toStringList(),
            css = o.optJSONArray("css").toStringList(),
            runAt = o.optString("runAt", "document_idle")
        )
    }
}

data class ExtensionInfo(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val manifestVersion: Int,
    var enabled: Boolean,
    val contentScripts: List<ContentScript>,
    val permissions: List<String>,
    val unsupported: List<String>,
    val installedAt: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("version", version)
        put("description", description)
        put("manifestVersion", manifestVersion)
        put("enabled", enabled)
        val scripts = JSONArray()
        contentScripts.forEach { scripts.put(it.toJson()) }
        put("contentScripts", scripts)
        put("permissions", JSONArray(permissions))
        put("unsupported", JSONArray(unsupported))
        put("installedAt", installedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): ExtensionInfo = ExtensionInfo(
            id = o.optString("id"),
            name = o.optString("name", "Extension"),
            version = o.optString("version"),
            description = o.optString("description"),
            manifestVersion = o.optInt("manifestVersion", 3),
            enabled = o.optBoolean("enabled", true),
            contentScripts = o.optJSONArray("contentScripts").toContentScripts(),
            permissions = o.optJSONArray("permissions").toStringList(),
            unsupported = o.optJSONArray("unsupported").toStringList(),
            installedAt = o.optLong("installedAt", 0L)
        )
    }
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    val out = ArrayList<String>()
    for (i in 0 until length()) {
        val value = optString(i, "")
        if (value.isNotEmpty()) out.add(value)
    }
    return out
}

private fun JSONArray?.toContentScripts(): List<ContentScript> {
    if (this == null) return emptyList()
    val out = ArrayList<ContentScript>()
    for (i in 0 until length()) {
        optJSONObject(i)?.let { out.add(ContentScript.fromJson(it)) }
    }
    return out
}

/**
 * A deliberately small Chrome-extension compatibility layer.
 *
 * There is no Chromium extension runtime inside a WebView, so Omni supports the
 * part that can be implemented safely and predictably: manifest.json parsing,
 * content scripts (js + css, by match pattern) and a reasonabe `chrome.*`
 * shim for runtime messages and extension-local storage. Rules-based blockers
 * (uBlock / Adblock filter lists) are handled by [Blocker] instead, which gives
 * the practical ad-blocking behaviour of those extensions.
 */
object ExtensionsRepository {

    private const val DIR = "extensions"
    private const val META = "omni-meta.json"
    private const val STORAGE_DIR = "ext_storage"
    private const val MAX_SCRIPT_BYTES = 512 * 1024
    private const val MAX_STORAGE_BYTES = 1024 * 1024

    val extensions = mutableListOf<ExtensionInfo>()

    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        extensions.clear()
        val dir = Store.dir(DIR)
        val children = dir.listFiles() ?: return
        children.filter { it.isDirectory && File(it, META).exists() }.forEach { folder ->
            try {
                val meta = JSONObject(File(folder, META).readText())
                val info = ExtensionInfo.fromJson(meta)
                if (info.id.isNotEmpty()) extensions.add(info)
            } catch (t: Throwable) {
                // Ignore broken extension folders instead of crashing.
            }
        }
        extensions.sortBy { it.name.lowercase() }
    }

    fun reload() {
        loaded = false
        load()
    }

    private fun saveMeta(info: ExtensionInfo) {
        Store.write("$DIR/${info.id}/$META", info.toJson().toString(2))
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val info = extensions.firstOrNull { it.id == id } ?: return
        info.enabled = enabled
        saveMeta(info)
    }

    fun uninstall(id: String) {
        val info = extensions.firstOrNull { it.id == id } ?: return
        extensions.remove(info)
        Store.deleteDir("$DIR/${info.id}")
        Store.delete("$STORAGE_DIR/$id.json")
    }

    fun enabledCount(): Int = extensions.count { it.enabled }

    // ------------------------------------------------------------- install

    fun installZip(context: Context, uri: Uri): Result<ExtensionInfo> = runCatching {
        load()
        val id = "ext" + UUID.randomUUID().toString().replace("-", "").substring(0, 10)
        val staging = Store.dir("$DIR/.staging-$id")
        var fileCount = 0

        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open the selected file")
        input.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    try {
                        if (!entry.isDirectory) {
                            val safe = sanitizeEntry(entry.name)
                            if (safe != null && !entry.name.startsWith("__MACOSX/")) {
                                val target = File(staging, safe)
                                target.parentFile?.mkdirs()
                                target.outputStream().use { out -> zip.copyTo(out) }
                                fileCount++
                            }
                        }
                    } finally {
                        try {
                            zip.closeEntry()
                        } catch (t: Throwable) {
                            // ignore
                        }
                    }
                }
            }
        }
        if (fileCount == 0) {
            staging.deleteRecursively()
            throw IllegalStateException("The selected zip file is empty")
        }

        val root = findManifestRoot(staging)
            ?: run {
                staging.deleteRecursively()
                throw IllegalStateException("No manifest.json found — this is not a Chrome extension zip")
            }
        val manifestFile = File(root, "manifest.json")
        if (manifestFile.length() > MAX_SCRIPT_BYTES) {
            staging.deleteRecursively()
            throw IllegalStateException("manifest.json is unexpectedly large")
        }
        val manifest = JSONObject(manifestFile.readText())

        val scripts = ArrayList<ContentScript>()
        val scriptArray = manifest.optJSONArray("content_scripts")
        if (scriptArray != null) {
            for (i in 0 until scriptArray.length()) {
                val item = scriptArray.optJSONObject(i) ?: continue
                scripts.add(
                    ContentScript(
                        matches = item.optJSONArray("matches").toStringList(),
                        js = item.optJSONArray("js").toStringList(),
                        css = item.optJSONArray("css").toStringList(),
                        runAt = item.optString("run_at", "document_idle")
                    )
                )
            }
        }

        val permissions = ArrayList<String>()
        manifest.optJSONArray("permissions").toStringList().forEach { permissions.add(it) }
        manifest.optJSONArray("host_permissions").toStringList().forEach { permissions.add(it) }

        val unsupported = ArrayList<String>()
        if (manifest.has("background")) unsupported.add("Background page / service worker")
        if (manifest.has("devtools_page")) unsupported.add("DevTools page")
        if (manifest.has("chrome_url_overrides")) unsupported.add("New tab / bookmark overrides")
        permissions.forEach { permission ->
            when (permission) {
                "webRequest", "webRequestBlocking", "declarativeNetRequest", "declarativeNetRequestWithHostAccess" ->
                    unsupported.add("Network interception permission: $permission")
                "nativeMessaging", "debugger", "proxy", "management", "downloads", "history" ->
                    unsupported.add("Chrome API not available: $permission")
            }
        }
        if (scripts.isEmpty()) unsupported.add("No content scripts — nothing would run")

        val info = ExtensionInfo(
            id = id,
            name = manifest.optString("name", "Unnamed extension").take(80),
            version = manifest.optString("version", "0").take(24),
            description = manifest.optString("description", "").take(300),
            manifestVersion = manifest.optInt("manifest_version", 2),
            enabled = true,
            contentScripts = scripts,
            permissions = permissions.distinct(),
            unsupported = unsupported.distinct(),
            installedAt = System.currentTimeMillis()
        )
        saveMeta(info)

        val finalDir = Store.dir("$DIR/$id")
        if (root.absolutePath == staging.absolutePath) {
            if (!staging.renameTo(finalDir)) {
                copyDir(staging, finalDir)
            }
        } else {
            copyDir(root, finalDir)
        }
        staging.deleteRecursively()
        Store.write("$DIR/$id/$META", info.toJson().toString(2))
        extensions.add(info)
        extensions.sortBy { it.name.lowercase() }
        info
    }

    private fun findManifestRoot(staging: File): File? {
        if (File(staging, "manifest.json").exists()) return staging
        val children = staging.listFiles()?.filter { it.isDirectory } ?: return null
        val withManifest = children.filter { File(it, "manifest.json").exists() }
        return withManifest.firstOrNull()
    }

    private fun copyDir(source: File, target: File) {
        target.mkdirs()
        source.listFiles()?.forEach { child ->
            val destination = File(target, child.name)
            if (child.isDirectory) copyDir(child, destination)
            else if (!destination.exists()) child.copyTo(destination)
        }
    }

    private fun sanitizeEntry(name: String): String? {
        val normalized = name.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.contains(":")) return null
        val parts = normalized.split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
        if (parts.isEmpty()) return null
        return parts.joinToString("/")
    }

    // ------------------------------------------------------------- matching

    fun contentScriptsFor(url: String): List<Pair<ExtensionInfo, ContentScript>> {
        load()
        if (!url.startsWith("http")) return emptyList()
        val out = ArrayList<Pair<ExtensionInfo, ContentScript>>()
        extensions.filter { it.enabled }.forEach { extension ->
            extension.contentScripts.forEach { script ->
                if (script.matches.any { matchPattern(it, url) }) {
                    out.add(extension to script)
                }
            }
        }
        return out
    }

    fun matchPattern(pattern: String, url: String): Boolean {
        if (pattern == "<all_urls>") {
            return url.startsWith("http://") || url.startsWith("https://")
        }
        val uri = try {
            Uri.parse(url)
        } catch (t: Throwable) {
            return false
        }
        val scheme = uri.scheme ?: return false
        val host = uri.host ?: return false
        val path = uri.path ?: "/"
        val marker = pattern.indexOf("://")
        if (marker <= 0) return false
        val patternScheme = pattern.substring(0, marker)
        val rest = pattern.substring(marker + 3)
        val slash = rest.indexOf('/')
        val patternHost = if (slash >= 0) rest.substring(0, slash) else rest
        val patternPath = if (slash >= 0) rest.substring(slash) else "/*"
        if (patternScheme != "*" && !patternScheme.equals(scheme, true)) {
            if (!(patternScheme == "http" && scheme.equals("https", true))) return false
        }
        val hostMatches = when {
            patternHost == "*" -> true
            patternHost.startsWith("*.") -> {
                val base = patternHost.substring(2).lowercase()
                host.lowercase() == base || host.lowercase().endsWith(".$base")
            }
            else -> host.equals(patternHost, true)
        }
        if (!hostMatches) return false
        return wildcard(patternPath, path)
    }

    private fun wildcard(pattern: String, value: String): Boolean {
        val regex = StringBuilder("^")
        pattern.forEach { character ->
            when (character) {
                '*' -> regex.append(".*")
                '?' -> regex.append('.')
                '.' -> regex.append("\\.")
                else -> {
                    if (character.isLetterOrDigit() || character == '/' || character == '-' ||
                        character == '_' || character == '~' || character == '%'
                    ) {
                        regex.append(character)
                    } else {
                        regex.append('\\').append(character)
                    }
                }
            }
        }
        regex.append('$')
        return try {
            Regex(regex.toString()).matches(value)
        } catch (t: Throwable) {
            false
        }
    }

    // ------------------------------------------------------------ injection

    /** Returns one standalone script per matching extension script. */
    fun injectionScripts(url: String, runAt: String): List<String> {
        val scripts = contentScriptsFor(url)
        if (scripts.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        scripts.forEach { (extension, script) ->
            if (!belongs(script.runAt, runAt)) return@forEach
            script.css.forEach { cssPath ->
                val css = readText(extension.id, cssPath)
                if (css.isNotEmpty()) out.add(cssInjection(css))
            }
            script.js.forEach { jsPath ->
                val source = readText(extension.id, jsPath)
                if (source.isNotEmpty()) out.add(wrapScript(extension, source))
            }
        }
        return out
    }

    private fun belongs(scriptRunAt: String, injectionAt: String): Boolean = when (injectionAt) {
        "start" -> scriptRunAt == "document_start"
        "end" -> scriptRunAt != "document_start"
        else -> true
    }

    private fun cssInjection(css: String): String = buildString {
        append("(function(){try{var s=document.createElement('style');s.textContent=")
        append(JSONObject.quote(css))
        append(";(document.head||document.documentElement).appendChild(s);}catch(e){}})();")
    }

    private fun wrapScript(extension: ExtensionInfo, source: String): String = buildString {
        append("(function(){try{\n")
        append(shim.replace("__EXT_ID__", JSONObject.quote(extension.id))
            .replace("__EXT_NAME__", JSONObject.quote(extension.name)))
        append("\n").append(source).append("\n}catch(e){if(window.console&&console.warn){console.warn('Omni extension error: '+e);}}})();")
    }

    private fun readText(extensionId: String, relativePath: String): String {
        val safe = sanitizeEntry(relativePath) ?: return ""
        val file = File(Store.root(), "$DIR/$extensionId/$safe")
        if (!file.exists() || !file.isFile) return ""
        if (file.length() > MAX_SCRIPT_BYTES) return ""
        return try {
            file.readText()
        } catch (t: Throwable) {
            ""
        }
    }

    // ---------------------------------------------------------------- bridge

    /**
     * Handles chrome.storage / chrome.runtime messages coming from an extension
     * content script. Only the extension's own storage bucket is reachable, and
     * the bucket is capped in size.
     */
    fun handleBridgeMessage(extId: String, type: String, payload: JSONObject?): JSONObject {
        load()
        val extension = extensions.firstOrNull { it.id == extId }
            ?: return JSONObject().put("error", "unknown extension")
        if (!extension.enabled) return JSONObject().put("error", "extension disabled")
        val cluster = readStorage(extId)
        when (type) {
            "ext-storage-get" -> {
                val keys = payload?.opt("keys")
                if (keys == null || keys.toString() == "null") {
                    return cluster
                }
                val result = JSONObject()
                if (keys is JSONArray) {
                    for (i in 0 until keys.length()) {
                        val key = keys.optString(i)
                        if (cluster.has(key)) result.put(key, cluster.opt(key))
                    }
                } else if (keys is JSONObject) {
                    val iterator = keys.keys()
                    while (iterator.hasNext()) {
                        val key = iterator.next()
                        result.put(key, if (cluster.has(key)) cluster.opt(key) else keys.opt(key))
                    }
                } else {
                    val key = keys.toString()
                    if (cluster.has(key)) result.put(key, cluster.opt(key))
                }
                return result
            }
            "ext-storage-set" -> {
                val items = payload?.optJSONObject("items") ?: return JSONObject()
                val iterator = items.keys()
                while (iterator.hasNext()) {
                    val key = iterator.next()
                    cluster.put(key, items.opt(key))
                }
                writeStorage(extId, cluster)
                return JSONObject()
            }
            "ext-storage-remove" -> {
                val keys = payload?.opt("keys")
                if (keys is JSONArray) {
                    for (i in 0 until keys.length()) cluster.remove(keys.optString(i))
                } else if (keys != null) {
                    cluster.remove(keys.toString())
                }
                writeStorage(extId, cluster)
                return JSONObject()
            }
            "ext-runtime-message" -> {
                // Messages have no receiver: content scripts cannot talk to each
                // other or to app internals. Answering keeps extensions that
                // only use sendMessage for logging/feature checks working.
                return JSONObject().put("ok", true).put("note", "no background receiver in Omni")
            }
        }
        return JSONObject().put("error", "unsupported request")
    }

    private fun readStorage(extId: String): JSONObject {
        val raw = Store.read("$STORAGE_DIR/$extId.json")
        if (raw.isBlank()) return JSONObject()
        return try {
            JSONObject(raw)
        } catch (t: Throwable) {
            JSONObject()
        }
    }

    private fun writeStorage(extId: String, data: JSONObject) {
        val text = data.toString()
        if (text.length > MAX_STORAGE_BYTES) return
        Store.write("$STORAGE_DIR/$extId.json", text)
    }

    private val shim = """
  var EXT_ID = __EXT_ID__;
  var EXT_NAME = __EXT_NAME__;
  window.__omniPending = window.__omniPending || {};
  if (!window.__omniBridgeReady && window.OmniBridge) {
    window.__omniBridgeReady = true;
    window.OmniBridge.onmessage = function (event) {
      try {
        var message = JSON.parse(event.data);
        if (message && message.id && window.__omniPending[message.id]) {
          var callback = window.__omniPending[message.id];
          delete window.__omniPending[message.id];
          callback(message.data);
        }
      } catch (e) {}
    };
  }
  var __omniSeq = 0;
  function __omniRequest(type, payload, callback) {
    var id = 'r' + (++__omniSeq) + '-' + Math.floor(Math.random() * 1000000);
    if (typeof callback === 'function') { window.__omniPending[id] = callback; }
    try {
      window.OmniBridge.postMessage(JSON.stringify({ type: type, id: id, ext: EXT_ID, payload: payload }));
    } catch (e) {}
  }
  var chrome = window.chrome = window.chrome || {};
  chrome.runtime = chrome.runtime || {};
  chrome.runtime.id = EXT_ID;
  chrome.runtime.getURL = function (p) { return 'omni-extension://' + EXT_ID + '/' + p; };
  chrome.runtime.sendMessage = function (message, callback) { __omniRequest('ext-runtime-message', { message: message }, callback); };
  chrome.runtime.onMessage = chrome.runtime.onMessage || { addListener: function () {} };
  chrome.runtime.onConnect = chrome.runtime.onConnect || { addListener: function () {} };
  chrome.storage = chrome.storage || {};
  chrome.storage.local = {
    get: function (keys, callback) { __omniRequest('ext-storage-get', { keys: keys }, callback); },
    set: function (items, callback) { __omniRequest('ext-storage-set', { items: items }, callback); },
    remove: function (keys, callback) { __omniRequest('ext-storage-remove', { keys: keys }, callback); }
  };
  chrome.storage.sync = chrome.storage.local;
  chrome.storage.onChanged = chrome.storage.onChanged || { addListener: function () {} };
  chrome.i18n = { getMessage: function (key) { return key; }, getUILanguage: function () { return navigator.language || 'en'; } };
  chrome.extension = { getURL: chrome.runtime.getURL };
    """.trimIndent()
}
