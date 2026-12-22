package com.omni.browser.util

import android.content.Context
import android.util.Log
import com.omni.browser.data.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash in a small text file.
 *
 * Android shows "Omni has stopped" and the stack trace only in logcat, which a
 * normal phone user cannot reach. Recording it here means the crash can be
 * opened (and copied) from Settings, so a report never has to be guessed.
 */
object CrashLog {

    const val FILE = "crash.log"
    private const val MAX_CHARS = 60_000

    fun install(context: Context) {
        val application = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                    .format(Date())
                val trace = Log.getStackTraceString(error)
                val older = Store.read(FILE).takeLast(MAX_CHARS / 2)
                val text = buildString {
                    append(stamp)
                    append("  thread=")
                    append(thread.name)
                    append("\n")
                    append(trace)
                    append("\n--- previous crashes ---\n")
                    append(older)
                }
                Store.write(FILE, text)
            } catch (t: Throwable) {
                // Never let the logger hide the real crash.
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
            Unit
        }
        // Touch the directory once so the file can always be written later.
        try {
            Store.root()
        } catch (t: Throwable) {
            Log.w("OmniCrashLog", "store not ready", t)
        }
        application.filesDir.mkdirs()
    }

    fun read(): String = try {
        Store.read(FILE)
    } catch (t: Throwable) {
        ""
    }

    fun has(): Boolean = read().isNotBlank()

    fun clear() {
        try {
            Store.delete(FILE)
        } catch (t: Throwable) {
            // ignore
        }
    }
}
