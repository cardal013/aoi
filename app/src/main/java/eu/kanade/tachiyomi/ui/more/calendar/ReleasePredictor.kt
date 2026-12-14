package eu.kanade.tachiyomi.ui.more.calendar

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.abs

enum class ReleaseRhythm {
    EXACT,
    APPROXIMATE,
}

data class ReleasePrediction(
    val lastRelease: LocalDate,
    val intervalDays: Int,
    val rhythm: ReleaseRhythm,
) {

    fun nextReleaseFrom(today: LocalDate): LocalDate {
        var nextRelease = lastRelease.plus(intervalDays, DateTimeUnit.DAY)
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
    private const val RELEASE_DAYS_TO_LOOK_AT = 6
    private const val EXACT_TOLERANCE_DAYS = 1
    private const val APPROXIMATE_TOLERANCE_RATIO = 0.5

    // Sem capítulos há mais do que 4 intervalos seguidos conta como pausa
    private const val INTERVALS_UNTIL_HIATUS = 4

    fun predict(releaseDates: List<LocalDate>, today: LocalDate): ReleasePrediction? {
        val releaseDays = releaseDates.distinct().sortedDescending().take(RELEASE_DAYS_TO_LOOK_AT)
        if (releaseDays.size < MIN_RELEASE_DAYS) return null

        val intervals = releaseDays.zipWithNext { newer, older -> older.daysUntil(newer) }
        val interval = median(intervals)
        if (interval < 1) return null

        val lastRelease = releaseDays.first()
        if (lastRelease.daysUntil(today) > interval * INTERVALS_UNTIL_HIATUS) return null

        val biggestDeviation = intervals.maxOf { abs(it - interval) }
        val rhythm = when {
            biggestDeviation <= EXACT_TOLERANCE_DAYS -> ReleaseRhythm.EXACT
            biggestDeviation <= interval * APPROXIMATE_TOLERANCE_RATIO -> ReleaseRhythm.APPROXIMATE
            else -> return null
        }

        return ReleasePrediction(
            lastRelease = lastRelease,
            intervalDays = interval,
            rhythm = rhythm,
        )
    }

    private fun median(values: List<Int>): Int {
        val sorted = values.sorted()
        return sorted[(sorted.size - 1) / 2]
    }
}
