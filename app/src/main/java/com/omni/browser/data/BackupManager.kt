package com.omni.browser.data

import android.content.Context
import android.net.Uri
import com.omni.browser.browser.Blocker
import com.omni.browser.browser.ExtensionsRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backup and restore for every piece of local app data.
 *
 * A backup is one human readable JSON file: settings, tabs, tab groups,
 * bookmarks, saved tab groups, element rules, imported filter lists and
 * extension-local storage. It can be written to a file the user picks (USB
 * storage, Downloads, SD card, cloud folder...) or to the app's own local
 * backup folder.
 */
object BackupManager {

    const val FORMAT = "omni-backup"
    const val VERSION = 1

    private const val DIR = "backups"
    private const val MAX_LOCAL_BACKUPS = 24
    // 5.0: an automatic backup every hour instead of every twelve.
    private const val AUTO_BACKUP_INTERVAL = 60 * 60 * 1000L

    private val jsonFiles = listOf(
        "settings.json",
        "tabs.json",
        "bookmarks.json",
        "rules.json",
        "history.json",
        "closed_tabs.json",
        "notes.json",
        "downloads.json",
        "zoom.json",
        "site_apps.json",
        "uiprefs.json"
    )

    fun snapshot(): JSONObject {
        val data = JSONObject()
        jsonFiles.forEach { name ->
            val raw = Store.read(name)
            if (raw.isNotBlank()) {
                try {
                    data.put(name, JSONObject(raw))
                } catch (t: Throwable) {
                    // Skip a corrupt file instead of failing the whole backup.
                }
            }
        }
        // 7.4: the YouTube blocklist is a JSON *array*, so it travels as text
        // instead of being re-embedded as an object.
        val youtubeBlocks = Store.read("youtube_blocks.json")
        if (youtubeBlocks.isNotBlank()) {
            try {
                data.put("youtube_blocks", JSONArray(youtubeBlocks))
            } catch (t: Throwable) {
                // a corrupt blocklist is not a reason to lose the backup
            }
        }
        val lists = JSONArray()
        Store.listFiles("lists", ".txt").forEach { file ->
            try {
                lists.put(JSONObject().put("name", file.name).put("content", file.readText()))
            } catch (t: Throwable) {
                // ignore unreadable list
            }
        }
        data.put("lists", lists)
        val storage = JSONArray()
        Store.listFiles("ext_storage", ".json").forEach { file ->
            try {
                storage.put(JSONObject().put("name", file.name).put("content", file.readText()))
            } catch (t: Throwable) {
                // ignore
            }
        }
        data.put("ext_storage", storage)

        return JSONObject().apply {
            put("format", FORMAT)
            put("version", VERSION)
            put("app", "Omni Browser 7.10")
            put("createdAt", System.currentTimeMillis())
            put("data", data)
        }
    }

    fun exportToUri(context: Context, uri: Uri): String {
        val payload = snapshot()
        val text = payload.toString(2)
        context.contentResolver.openOutputStream(uri)?.use { output ->
            output.write(text.toByteArray(Charsets.UTF_8))
            output.flush()
        } ?: throw IllegalStateException("Could not create the backup file")
        markBackedUp()
        return text
    }

    fun importFromUri(context: Context, uri: Uri): String {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().toString(Charsets.UTF_8)
        } ?: throw IllegalStateException("Could not read that file")
        val message = restore(text)
        applyRestoredData(context)
        return message
    }

    /** Validates and writes the backup content. Throws on a foreign file. */
    fun restore(text: String): String {
        if (text.length > 64 * 1024 * 1024) throw IllegalArgumentException("Backup file is too large")
        val root = JSONObject(text)
        if (root.optString("format") != FORMAT) {
            throw IllegalArgumentException("This is not an Omni backup file")
        }
        val data = root.optJSONObject("data") ?: throw IllegalArgumentException("Backup contains no data")
        var restored = 0
        jsonFiles.forEach { name ->
            val section = data.optJSONObject(name) ?: return@forEach
            if (Store.write(name, section.toString(2))) restored++
        }
        data.optJSONArray("youtube_blocks")?.let { array ->
            if (Store.write("youtube_blocks.json", array.toString(2))) restored++
        }
        data.optJSONArray("lists")?.let { array ->
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val name = entry.optString("name")
                if (!name.matches(Regex("[A-Za-z0-9._-]+\\.txt"))) continue
                Store.write("lists/$name", entry.optString("content"))
            }
        }
        data.optJSONArray("ext_storage")?.let { array ->
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val name = entry.optString("name")
                if (!name.matches(Regex("[A-Za-z0-9._-]+\\.json"))) continue
                Store.write("ext_storage/$name", entry.optString("content"))
            }
        }
        if (restored == 0) throw IllegalArgumentException("Backup did not contain any usable data")
        return "Restored $restored data sections"
    }

    /** Reloads every in-memory repository after a restore. */
    fun applyRestoredData(context: Context) {
        SettingsRepository.reload()
        TabsRepository.reload()
        BookmarksRepository.reload()
        RulesRepository.reload()
        HistoryRepository.reload()
        ClosedTabsRepository.reload()
        NotesRepository.reload()
        DownloadsRepository.reload()
        ZoomRepository.reload()
        YouTubeBlocksRepository.reload()
        SiteAppsRepository.reload()
        ExtensionsRepository.reload()
        Blocker.reload(context)
        Blocker.enabled = SettingsRepository.adBlockEnabled
        Blocker.cosmeticEnabled = SettingsRepository.cosmeticFilterEnabled
        ChangeBus.rulesChanged()
        ChangeBus.filtersChanged()
        ChangeBus.bookmarksChanged()
        ChangeBus.extensionsChanged()
    }

    fun createLocalBackup(context: Context): File? = try {
        val folder = Store.dir(DIR)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val text = snapshot().toString(2)
        val file = File(folder, "omni-$stamp.json")
        file.writeText(text)
        prune()
        // 5.0: also drop a copy into the folder the user picked in Settings, so the
        // backup is visible in any file explorer (Download/Secret, SD card, ...).
        writeToPickedFolder(context, "omni-$stamp.json", text)
        markBackedUp()
        file
    } catch (t: Throwable) {
        null
    }

    /** True when a picture of the data was written to the user's own folder. */
    fun writeToPickedFolder(context: Context, fileName: String, text: String): Boolean {
        val stored = SettingsRepository.backupFolderUri
        if (stored.isBlank()) return false
        return try {
            val tree = Uri.parse(stored)
            val folder = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, tree)
                ?: return false
            if (!folder.canWrite()) return false
            val existing = folder.findFile(fileName)
            val target = existing ?: folder.createFile("application/json", fileName)
            ?: return false
            context.contentResolver.openOutputStream(target.uri)?.use { output ->
                output.write(text.toByteArray(Charsets.UTF_8))
                output.flush()
            } ?: return false
            true
        } catch (t: Throwable) {
            false
        }
    }

    /** Copies the newest local backup into the picked folder on demand. */
    fun pushNewestToPickedFolder(context: Context): Boolean {
        val newest = localBackups().firstOrNull() ?: createLocalBackup(context) ?: return false
        return try {
            writeToPickedFolder(context, "omni-manual-" + newest.name.removePrefix("omni-"), newest.readText())
        } catch (t: Throwable) {
            false
        }
    }

    fun localBackups(): List<File> {
        val folder = File(Store.root(), DIR)
        if (!folder.exists()) return emptyList()
        return (folder.listFiles()?.filter { it.isFile && it.name.endsWith(".json") } ?: emptyList())
            .sortedByDescending { it.name }
    }

    fun restoreLocal(context: Context, file: File): String {
        val message = restore(file.readText())
        applyRestoredData(context)
        return message
    }

    fun deleteLocal(file: File): Boolean = file.delete()

    fun maybeAutoBackup(context: Context) {
        if (!SettingsRepository.autoBackup) return
        val now = System.currentTimeMillis()
        if (now - SettingsRepository.lastBackupAt < AUTO_BACKUP_INTERVAL) return
        createLocalBackup(context)
    }

    private fun markBackedUp() {
        SettingsRepository.lastBackupAt = System.currentTimeMillis()
        SettingsRepository.save()
    }

    private fun prune() {
        val all = localBackups()
        if (all.size <= MAX_LOCAL_BACKUPS) return
        all.drop(MAX_LOCAL_BACKUPS).forEach { it.delete() }
    }

    fun describe(file: File): String {
        val size = file.length()
        val stamp = try {
            JSONObject(file.readText()).optLong("createdAt")
        } catch (t: Throwable) {
            0L
        }
        val whenText = if (stamp > 0) {
            SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()).format(Date(stamp))
        } else {
            file.name
        }
        return "$whenText · ${size / 1024} KB"
    }

    fun suggestedFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "omni-backup-$stamp.json"
    }
}
