package com.omni.browser.browser

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * 7.6: the "Scroll jump log".
 *
 * The page-side recorder in [PageGuard] reports every upward jump that no finger
 * caused, together with the DOM changes, focus moves and viewport resizes of the
 * two seconds before it. The reports are kept here in memory only (the last
 * [MAX] of them, never written to disk) so they can be read and copied from the
 * right sidebar. Nothing is sent anywhere.
 */
object ScrollDiagnostics {

    private const val MAX = 60
    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val entries = ArrayDeque<String>()

    @Synchronized
    fun record(json: JSONObject, host: String) {
        val time = clock.format(Date())
        val builder = StringBuilder()
        builder.append(time).append("  ").append(host.ifBlank { "(no host)" }).append('\n')
        val touched = json.optBoolean("touched")
        builder.append("  moved ").append(json.optInt("from")).append(" → ")
            .append(json.optInt("to")).append("  (dy ").append(json.optInt("dy"))
            .append(if (touched) ", a finger was on the screen" else ", no finger")
            .append(", last touch ").append(json.optLong("touchAgoMs")).append(" ms ago)\n")
        builder.append("  focus: ").append(json.optString("activeEl", "-")).append('\n')
        builder.append("  page height ").append(json.optInt("docHeight"))
            .append(", viewport ").append(json.optInt("viewport")).append('\n')
        val notes = json.optJSONArray("notes")
        if (notes == null || notes.length() == 0) {
            builder.append("  (no DOM change in the 1.5 s before)\n")
        } else {
            for (index in 0 until notes.length()) {
                val note = notes.optJSONObject(index) ?: continue
                builder.append("  - ").append(note.optString("k")).append(": ")
                    .append(note.optString("d")).append('\n')
            }
        }
        entries.addLast(builder.toString().trimEnd())
        while (entries.size > MAX) entries.removeFirst()
    }

    @Synchronized
    fun count(): Int = entries.size

    @Synchronized
    fun text(): String = entries.toList().asReversed().joinToString("\n\n")

    @Synchronized
    fun clear() {
        entries.clear()
    }
}
