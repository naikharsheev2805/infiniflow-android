package app.infiniflow.dictation

import java.util.Calendar

/** Dashboard numbers, ported from the Windows Home screen. All values come from the saved history. */
object Stats {
    const val HOUR_LIMIT = 7200.0    // Groq free tier: seconds of audio per hour (same as the Windows app)
    const val DAY_LIMIT = 28800.0    // seconds of audio per day

    data class Summary(
        val dictationsToday: Int,
        val wordsToday: Int,
        val minutesToday: Double,
        val wordsWeek: Int,
        val avgWpm: Int,
        val savedMinutes: Double
    )

    data class Usage(
        val hourFrac: Float,
        val dayFrac: Float,
        val hourResetMin: Int,
        val dayResetMin: Int
    )

    private fun midnight(cal: Calendar): Long {
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun startOfToday(): Long = midnight(Calendar.getInstance())

    private fun startOfWeek(): Long {
        val cal = Calendar.getInstance()
        val diff = (cal.get(Calendar.DAY_OF_WEEK) - cal.firstDayOfWeek + 7) % 7
        cal.add(Calendar.DAY_OF_YEAR, -diff)
        return midnight(cal)
    }

    fun summary(hist: List<Hist>): Summary {
        val today = hist.filter { it.t >= startOfToday() }
        val week = hist.filter { it.t >= startOfWeek() }
        val totalSecs = hist.sumOf { it.secs }
        val rawWords = hist.sumOf { Pipeline.words(it.raw) }
        val wpm = if (totalSecs > 3.0) Math.round(rawWords / (totalSecs / 60.0)).toInt() else 0
        // Estimated typing time saved: 40 wpm typing minus the time spent speaking.
        val saved = maxOf(0.0, hist.sumOf { it.words / 40.0 - it.secs / 60.0 })
        return Summary(
            dictationsToday = today.size,
            wordsToday = today.sumOf { it.words },
            minutesToday = today.sumOf { it.secs } / 60.0,
            wordsWeek = week.sumOf { it.words },
            avgWpm = wpm,
            savedMinutes = saved
        )
    }

    fun usage(hist: List<Hist>, now: Long = System.currentTimeMillis()): Usage {
        val hour = hist.filter { it.t > now - 3_600_000L }
        val day = hist.filter { it.t > now - 86_400_000L }
        val hourUsed = hour.sumOf { it.secs }
        val dayUsed = day.sumOf { it.secs }
        val hourReset = if (hour.isEmpty()) 0
            else ((hour.minOf { it.t } + 3_600_000L - now) / 60_000L).toInt().coerceAtLeast(0)
        val dayReset = if (day.isEmpty()) 0
            else ((day.minOf { it.t } + 86_400_000L - now) / 60_000L).toInt().coerceAtLeast(0)
        return Usage(
            hourFrac = (hourUsed / HOUR_LIMIT).toFloat().coerceIn(0f, 1f),
            dayFrac = (dayUsed / DAY_LIMIT).toFloat().coerceIn(0f, 1f),
            hourResetMin = hourReset,
            dayResetMin = dayReset
        )
    }
}
