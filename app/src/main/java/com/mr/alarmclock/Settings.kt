package com.mr.alarmclock

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateFormat
import androidx.compose.runtime.compositionLocalOf
import java.io.File

/** True when the UI should show 24-hour time. */
val LocalUse24h = compositionLocalOf { false }

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("mr_settings", Context.MODE_PRIVATE)

    /** 0 = follow system, 1 = 12-hour (AM/PM), 2 = 24-hour */
    fun timeFormat(c: Context) = p(c).getInt("time_format", 0)
    fun setTimeFormat(c: Context, v: Int) = p(c).edit().putInt("time_format", v).apply()
    fun use24(c: Context) = resolve24(c, timeFormat(c))
}

fun resolve24(c: Context, format: Int): Boolean = when (format) {
    1 -> false
    2 -> true
    else -> DateFormat.is24HourFormat(c)
}

/** ("7:30", "AM") in 12-hour mode, ("07:30", "") in 24-hour mode. */
fun timeParts(hour: Int, minute: Int, use24: Boolean): Pair<String, String> {
    val mm = minute.toString().padStart(2, '0')
    return if (use24) "${hour.toString().padStart(2, '0')}:$mm" to ""
    else "${if (hour % 12 == 0) 12 else hour % 12}:$mm" to (if (hour < 12) "AM" else "PM")
}

object Sounds {
    /** Copies a song chosen with the file picker into app storage so it always plays (even after reboot). */
    fun importSong(c: Context, src: Uri): Pair<String, String>? = runCatching {
        val name = displayName(c, src) ?: "Song"
        val ext = name.substringAfterLast('.', "mp3").filter { it.isLetterOrDigit() }.take(5).ifEmpty { "mp3" }
        val dir = File(c.filesDir, "sounds").apply { mkdirs() }
        val out = File(dir, "song_${System.currentTimeMillis()}.$ext")
        c.contentResolver.openInputStream(src)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        Uri.fromFile(out).toString() to name.substringBeforeLast('.')
    }.getOrNull()

    fun displayName(c: Context, uri: Uri): String? = runCatching {
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    fun ringtoneTitle(c: Context, uri: Uri): String? =
        runCatching { RingtoneManager.getRingtone(c, uri)?.getTitle(c) }.getOrNull()

    /** Deletes a song copy we imported (only files inside our own sounds folder). */
    fun deleteImported(c: Context, uriStr: String) {
        if (!uriStr.startsWith("file:")) return
        runCatching {
            val f = File(requireNotNull(Uri.parse(uriStr).path))
            if (f.parentFile == File(c.filesDir, "sounds")) f.delete()
        }
    }
}
