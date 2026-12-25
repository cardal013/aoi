package eu.kanade.tachiyomi.ui.more.calendar

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ReleaseRhythm {
    EXACT,
    APPROXIMATE,
}

private const val LONG_INTERVAL_DAYS = 14

data class ReleasePrediction(
    val rhythmStart: LocalDate,
    val intervalDays: Int,
    val rhythm: ReleaseRhythm,
) {

    // Um manga mensal com dois dias de atraso espera-se hoje, não daqui a um mês
    private val canBeLate = rhythm == ReleaseRhythm.APPROXIMATE || intervalDays > LONG_INTERVAL_DAYS

    fun nextReleaseFrom(today: LocalDate): LocalDate {
        var nextRelease = rhythmStart.plus(intervalDays, DateTimeUnit.DAY)
        if (canBeLate && nextRelease < today && nextRelease.daysUntil(today) * 2 <= intervalDays) return today
        while (nextRelease < today) {
            nextRelease = nextRelease.plus(intervalDays, DateTimeUnit.DAY)
        }
        return nextRelease
    }

    fun releasesBetween(firstDay: LocalDate, lastDay: LocalDate, today: LocalDate): List<LocalDate> {
        val releases = mutableListOf<LocalDate>()
        var release = nextReleaseFrom(today)
        while (release <= lastDay) {
            if (release >= firstDay) releases.add(release)
            release = release.plus(intervalDays, DateTimeUnit.DAY)
        }
        return releases
    }
}

object ReleasePredictor {

    const val MIN_RELEASE_DAYS = 3
    private const val RELEASE_DAYS_TO_LOOK_AT = 9
    private const val TOLERANCE_DAYS = 1
    private const val APPROXIMATE_TOLERANCE_RATIO = 0.35

    // Uma semana de pausa num manga semanal dá um intervalo de 14 dias, que ainda segue o ritmo
    private const val MAX_INTERVALS_IN_A_BREAK = 3
    private const val MIN_INTERVAL_WITH_BREAKS = 5
    private const val EXACT_SHARE = 0.8
    private const val APPROXIMATE_SHARE = 0.6
    private val WEEKLY_INTERVALS = listOf(7, 14)

    private const val DAYS_IN_WEEK = 7
    private const val MAX_WEEKDAY_SHIFT = 3
    private const val RELEASES_FOR_WEEKDAY = 5
    private const val MIN_RELEASES_ON_WEEKDAY = 3

    private const val INTERVALS_UNTIL_PAUSED = 4
    private const val MIN_DAYS_UNTIL_PAUSED = 21

    fun predict(releaseDates: List<LocalDate>, today: LocalDate): ReleasePrediction? {
        val releaseDays = latestReleaseDays(releaseDates, today)
        if (releaseDays.size < MIN_RELEASE_DAYS || isPaused(releaseDates, today)) return null

        val intervals = intervalsBetween(releaseDays)
        val interval = usualInterval(intervals)
        val rhythm = when {
            isExact(intervals, interval) -> ReleaseRhythm.EXACT
            isApproximate(intervals, interval) -> ReleaseRhythm.APPROXIMATE
            else -> return null
        }

        val rhythmStart = when (rhythm) {
            ReleaseRhythm.EXACT -> alignToWeekday(releaseDays, interval)
            ReleaseRhythm.APPROXIMATE -> releaseDays.first()
        }

        return ReleasePrediction(
            rhythmStart = rhythmStart,
            intervalDays = interval,
            rhythm = rhythm,
        )
    }

    fun isPaused(releaseDates: List<LocalDate>, today: LocalDate): Boolean {
        val releaseDays = latestReleaseDays(releaseDates, today)
        if (releaseDays.size < MIN_RELEASE_DAYS) return false
        val interval = usualInterval(intervalsBetween(releaseDays))
        val daysUntilPaused = maxOf(interval * INTERVALS_UNTIL_PAUSED, MIN_DAYS_UNTIL_PAUSED)
        return releaseDays.first().daysUntil(today) > daysUntilPaused
    }

    private fun latestReleaseDays(releaseDates: List<LocalDate>, today: LocalDate): List<LocalDate> {
        return releaseDates.filter { it <= today }.distinct().sortedDescending().take(RELEASE_DAYS_TO_LOOK_AT)
    }

    private fun intervalsBetween(releaseDays: List<LocalDate>): List<Int> {
        return releaseDays.zipWithNext { newer, older -> older.daysUntil(newer) }
    }

    private fun usualInterval(intervals: List<Int>): Int {
        val median = intervals.sorted()[(intervals.size - 1) / 2]
        return WEEKLY_INTERVALS.find { abs(median - it) <= TOLERANCE_DAYS } ?: median
    }

    private fun isExact(intervals: List<Int>, interval: Int): Boolean {
        if (interval < MIN_INTERVAL_WITH_BREAKS) return intervals.all { abs(it - interval) <= TOLERANCE_DAYS }
        return intervals.count { followsRhythm(it, interval) } >= intervals.size * EXACT_SHARE
    }

    // Um capítulo que saiu fora do dia habitual não muda o dia da semana dos seguintes
    private fun alignToWeekday(releaseDays: List<LocalDate>, interval: Int): LocalDate {
        val lastRelease = releaseDays.first()
        if (interval !in WEEKLY_INTERVALS) return lastRelease
        val (weekday, releases) = releaseDays.take(RELEASES_FOR_WEEKDAY)
            .groupingBy { it.dayOfWeek }
            .eachCount()
            .maxBy { it.value }
        if (releases < MIN_RELEASES_ON_WEEKDAY) return lastRelease
        val shift = (weekday.ordinal - lastRelease.dayOfWeek.ordinal + MAX_WEEKDAY_SHIFT).mod(DAYS_IN_WEEK) -
            MAX_WEEKDAY_SHIFT
        return lastRelease.plus(shift, DateTimeUnit.DAY)
    }

    private fun followsRhythm(days: Int, interval: Int): Boolean {
        val intervalsPassed = (days.toDouble() / interval).roundToInt().coerceAtLeast(1)
        return intervalsPassed <= MAX_INTERVALS_IN_A_BREAK && abs(days - intervalsPassed * interval) <= TOLERANCE_DAYS
    }

    private fun isApproximate(intervals: List<Int>, interval: Int): Boolean {
        if (interval < MIN_INTERVAL_WITH_BREAKS) return false
        val tolerance = interval * APPROXIMATE_TOLERANCE_RATIO
        return intervals.count { abs(it - interval) <= tolerance } >= intervals.size * APPROXIMATE_SHARE
    }
}
