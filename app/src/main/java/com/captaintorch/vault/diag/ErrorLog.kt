package com.captaintorch.vault.diag

import android.content.Context
import com.captaintorch.vault.nfc.EmvException
import java.io.File

/**
 * App failures from the last [KEEP_MS], for bug reports (More → Debug logs).
 *
 * Privacy: an entry is a fixed label from the code ([record]'s `where`), the exception type and
 * code locations (class, method, line) only. Exception messages are never kept, because they can
 * echo what was typed or read (e.g. "For input string: …"). No card data, codes, PINs, names or
 * notes can end up here. Stored as plain text in the app's private folder, outside the vault, so
 * a failure while the vault is locked or broken is still logged.
 */
object ErrorLog {
    const val KEEP_MS = 24L * 60 * 60 * 1000
    private const val MAX_ENTRIES = 50
    private const val FILE = "errors.log"
    private const val MAX_FRAMES = 12
    private const val MAX_CAUSE_FRAMES = 6

    data class Entry(val at: Long, val where: String, val text: String)

    private val lock = Any()

    fun record(context: Context, where: String, e: Throwable? = null) {
        runCatching {
            val entry = Entry(System.currentTimeMillis(), where, e?.let(::describe).orEmpty())
            synchronized(lock) {
                val f = file(context)
                val kept = prune(read(f), entry.at) + entry
                f.writeText(kept.takeLast(MAX_ENTRIES).joinToString("") { encode(it) })
            }
        }
    }

    fun entries(context: Context): List<Entry> = runCatching {
        synchronized(lock) { prune(read(file(context)), System.currentTimeMillis()) }
    }.getOrDefault(emptyList())

    fun clear(context: Context) {
        synchronized(lock) { runCatching { file(context).delete() } }
    }

    /** Catches crashes on any thread, logs them, then lets Android handle them as before. */
    fun installCrashHandler(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            record(app, "Crash on ${if (t.name == "main") "main thread" else "background thread"}", e)
            previous?.uncaughtException(t, e)
        }
    }

    /** Type and code locations only, never the message. */
    internal fun describe(e: Throwable): String = buildString {
        append(e.javaClass.name)
        if (e is EmvException) e.detail?.takeIf { it.isNotBlank() }?.let { append("\n  card steps: ").append(it) }
        e.stackTrace.take(MAX_FRAMES).forEach { append("\n  at ").append(it) }
        var cause = e.cause
        var depth = 0
        while (cause != null && cause !== e && depth < 3) {
            append("\nCaused by ").append(cause.javaClass.name)
            cause.stackTrace.take(MAX_CAUSE_FRAMES).forEach { append("\n  at ").append(it) }
            cause = cause.cause
            depth++
        }
    }

    internal fun prune(list: List<Entry>, now: Long): List<Entry> = list.filter { it.at in (now - KEEP_MS)..(now + 60_000) }

    /** One line per entry: time, tab, label, tab, text with newlines escaped. */
    internal fun encode(e: Entry): String =
        "${e.at}\t${e.where.replace('\t', ' ').replace('\n', ' ')}\t${e.text.replace("\\", "\\\\").replace("\n", "\\n")}\n"

    internal fun decode(text: String): List<Entry> = text.lineSequence().mapNotNull { line ->
        val p = line.split('\t', limit = 3)
        val at = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        if (p.size < 3) return@mapNotNull null
        Entry(at, p[1], unescape(p[2]))
    }.toList()

    private fun unescape(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                sb.append(if (s[i + 1] == 'n') '\n' else s[i + 1]); i += 2
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    private fun read(f: File): List<Entry> = if (f.exists()) decode(f.readText()) else emptyList()

    private fun file(c: Context) = File(c.applicationContext.filesDir, FILE)
}
