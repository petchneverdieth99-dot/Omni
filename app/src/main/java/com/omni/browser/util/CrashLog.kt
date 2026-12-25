package com.omni.browser.util

import android.content.Context
import android.os.Handler
import android.os.Looper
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

    private var handledCount = 0

    /**
     * 15.0: keeps the UI alive. An exception that escapes one event (a callback, a tap, a page
     * event) is recorded and the message loop carries on, instead of the whole app closing.
     * This is a safety net: the record under Settings → Last crash log shows what failed, so the
     * cause can still be fixed where it starts.
     */
    fun keepMainLooperAlive(context: Context) {
        val application = context.applicationContext
        Handler(Looper.getMainLooper()).post(object : Runnable {
            override fun run() {
                while (true) {
                    try {
                        Looper.loop()
                        return
                    } catch (t: Throwable) {
                        recordHandled(application, t)
                    }
                }
            }
        })
    }

    private fun recordHandled(context: Context, error: Throwable) {
        handledCount++
        Log.w("OmniCrashLog", "handled UI exception #$handledCount", error)
        try {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val older = Store.read(FILE).takeLast(MAX_CHARS / 2)
            Store.write(
                FILE,
                stamp + "  handled, app kept running (#" + handledCount + ")\n" +
                    Log.getStackTraceString(error) + "\n--- previous crashes ---\n" + older
            )
        } catch (t: Throwable) {
            // never let the logger cause a second failure
        }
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
