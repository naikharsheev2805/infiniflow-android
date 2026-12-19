package app.infiniflow.dictation.insights

import app.infiniflow.dictation.data.DictationStat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Turns stored dictations into the numbers the Insights screen and share card show. Pure calculation, no Android. */
object Stats {

    /** Typing speed used for "minutes saved". 45 words per minute is the typing figure Wispr Flow cites. */
    const val TYPING_WPM = 45.0

    data class Summary(
        val dictations: Int,
        val words: Int,
        val secs: Double,
        val wpm: Double,              // average speaking speed while recording
        val minutesSaved: Double,     // time typing those words would have taken, minus time spent speaking
        val fixes: Int,               // words cleanup changed or removed
        val currentStreak: Int,       // days in a row up to today (or yesterday)
        val longestStreak: Int,
        val byStyle: Map<String, Int>,    // words per writing style
        val byEngine: Map<String, Int>,   // words per engine
        val perDay: Map<LocalDate, Int>   // words per day
    )

    fun summarise(items: List<DictationStat>, today: LocalDate = LocalDate.now(ZoneId.systemDefault())): Summary {
        val words = items.sumOf { it.words }
        val secs = items.sumOf { it.secs }
        val perDay = mutableMapOf<LocalDate, Int>()
        for (i in items) {
            val d = Instant.ofEpochMilli(i.time).atZone(ZoneId.systemDefault()).toLocalDate()
            perDay[d] = (perDay[d] ?: 0) + i.words
        }
        val days = perDay.keys.sorted()
        return Summary(
            dictations = items.size,
            words = words,
            secs = secs,
            wpm = if (secs > 0) words / (secs / 60.0) else 0.0,
            minutesSaved = maxOf(0.0, words / TYPING_WPM - secs / 60.0),
            fixes = items.sumOf { it.fixes },
            currentStreak = currentStreak(days, today),
            longestStreak = longestStreak(days),
            byStyle = items.groupingBy { it.style }.fold(0) { acc, i -> acc + i.words },
            byEngine = items.groupingBy { it.engine }.fold(0) { acc, i -> acc + i.words },
            perDay = perDay
        )
    }

    /** Streak counts from today, or from yesterday if nothing was dictated yet today. */
    fun currentStreak(sortedDays: List<LocalDate>, today: LocalDate): Int {
        if (sortedDays.isEmpty()) return 0
        val set = sortedDays.toHashSet()
        var day = if (today in set) today else today.minusDays(1)
        var n = 0
        while (day in set) {
            n++
            day = day.minusDays(1)
        }
        return n
    }

    fun longestStreak(sortedDays: List<LocalDate>): Int {
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (d in sortedDays) {
            run = if (prev != null && d == prev.plusDays(1)) run + 1 else 1
            if (run > best) best = run
            prev = d
        }
        return best
    }
}
