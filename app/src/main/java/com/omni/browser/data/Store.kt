package com.omni.browser.data

import android.content.Context
import java.io.File

/**
 * Very small, dependency free persistence layer.
 *
 * Everything Omni stores lives in the app private files directory, so no other
 * application (and no web page) can read it. Files are written through a
 * temporary file and then renamed, which keeps the JSON files valid even if
 * the process is killed in the middle of a write.
 */
object Store {

    private var base: File? = null
    private val lock = Any()

    fun init(context: Context) {
        synchronized(lock) {
            if (base == null) {
                base = context.applicationContext.filesDir
                base?.mkdirs()
            }
        }
    }

    fun root(): File = base ?: throw IllegalStateException("Store.init() was not called")

    fun dir(name: String): File {
        val f = File(root(), name)
        if (!f.exists()) f.mkdirs()
        return f
    }

    fun file(name: String): File {
        val f = File(root(), name)
        f.parentFile?.mkdirs()
        return f
    }

    fun exists(name: String): Boolean = file(name).exists()

    fun read(name: String, fallback: String = ""): String = synchronized(lock) {
        val f = file(name)
        if (!f.exists()) return fallback
        try {
            f.readText()
        } catch (t: Throwable) {
            fallback
        }
    }

    fun write(name: String, text: String): Boolean = synchronized(lock) {
        val f = file(name)
        val tmp = File(f.parentFile, f.name + ".tmp")
        try {
            tmp.writeText(text)
            if (f.exists() && !f.delete()) {
                // Fall through to the direct write below, the rename will fail
                // anyway but the data is still saved.
            }
            if (!tmp.renameTo(f)) {
                f.writeText(text)
                tmp.delete()
            }
            true
        } catch (t: Throwable) {
            tmp.delete()
            false
        }
    }

    fun delete(name: String): Boolean = synchronized(lock) { file(name).delete() }

    fun deleteDir(name: String): Boolean = synchronized(lock) {
        val d = File(root(), name)
        d.deleteRecursively()
    }

    fun listFiles(relativeDir: String, suffix: String? = null): List<File> {
        val d = File(root(), relativeDir)
        if (!d.exists()) return emptyList()
        val files = d.listFiles()?.filter { it.isFile } ?: return emptyList()
        return files.filter { suffix == null || it.name.endsWith(suffix) }.sortedBy { it.name }
    }

    fun totalSizeBytes(): Long = try {
        root().walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } catch (t: Throwable) {
        0L
    }
}
