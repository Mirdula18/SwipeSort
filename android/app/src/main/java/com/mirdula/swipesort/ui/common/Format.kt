package com.mirdula.swipesort.ui.common

import android.content.Context
import android.text.format.Formatter
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** "12 Mar 2024" */
fun formatDate(millis: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))

/** "March 2024" */
fun formatMonth(month: YearMonth): String =
    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))

/** "3.2 MB" */
fun formatSize(context: Context, bytes: Long): String =
    Formatter.formatShortFileSize(context, bytes)

/** "1,284" */
fun formatCount(count: Int): String = NumberFormat.getIntegerInstance().format(count)

/** "1:05" */
fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
