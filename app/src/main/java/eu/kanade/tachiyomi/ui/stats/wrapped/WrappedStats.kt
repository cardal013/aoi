package eu.kanade.tachiyomi.ui.stats.wrapped

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.Month
import kotlinx.datetime.plus

data class ReadEntry(
    val mangaId: Long,
    val readAt: LocalDateTime,
    val durationMillis: Long,
)

data class WrappedMangaInfo(
    val id: Long,
    val title: String,
    val genres: List<String>,
    val isCompleted: Boolean,
)

data class GenreShare(
    val genre: String,
    val percent: Int,
)

data class WrappedStats(
    val year: Int,
    val chapterCount: Int,
    val mangaCount: Int,
    val finishedCount: Int,
    val readHours: Long,
    val chaptersPerMonth: List<Int>,
    val biggestMonth: Month,
    val topMangaId: Long,
    val topMangaChapters: Int,
    val topMangaFirstMonth: Month,
    val topGenres: List<GenreShare>,
    val chaptersPerWeekday: List<Int>,
    val bestWeekday: DayOfWeek,
    val usualHour: Int,
    val longestStreak: Int,
)

object WrappedCalculator {

    private const val TOP_GENRE_COUNT = 5
    private const val MILLIS_PER_HOUR = 3_600_000L
    private const val PERCENT = 100

    fun calculate(year: Int, entries: List<ReadEntry>, mangaInfo: Map<Long, WrappedMangaInfo>): WrappedStats? {
        val readsThisYear = entries.filter { it.readAt.year == year && it.mangaId in mangaInfo }
        if (readsThisYear.isEmpty()) return null

        val chaptersPerManga = readsThisYear.groupingBy { it.mangaId }.eachCount()
        val chaptersPerMonth = Month.entries.map { month -> readsThisYear.count { it.readAt.month == month } }
        val chaptersPerWeekday = DayOfWeek.entries.map { weekday ->
            readsThisYear.count { it.readAt.dayOfWeek == weekday }
        }
        val topMangaId = chaptersPerManga.maxBy { it.value }.key
        val readMangaInfo = chaptersPerManga.keys.mapNotNull { mangaInfo[it] }

        return WrappedStats(
            year = year,
            chapterCount = readsThisYear.size,
            mangaCount = chaptersPerManga.size,
            finishedCount = readMangaInfo.count { it.isCompleted },
            readHours = readsThisYear.sumOf { it.durationMillis } / MILLIS_PER_HOUR,
            chaptersPerMonth = chaptersPerMonth,
            biggestMonth = Month.entries[chaptersPerMonth.indexOf(chaptersPerMonth.max())],
            topMangaId = topMangaId,
            topMangaChapters = chaptersPerManga.getValue(topMangaId),
            topMangaFirstMonth = readsThisYear.filter { it.mangaId == topMangaId }.minOf { it.readAt }.month,
            topGenres = topGenres(chaptersPerManga, mangaInfo),
            chaptersPerWeekday = chaptersPerWeekday,
            bestWeekday = DayOfWeek.entries[chaptersPerWeekday.indexOf(chaptersPerWeekday.max())],
            usualHour = readsThisYear.groupingBy { it.readAt.hour }.eachCount().maxBy { it.value }.key,
            longestStreak = longestStreak(readsThisYear.map { it.readAt.date }),
        )
    }

    // Cada género conta com o número de capítulos lidos do manga
    private fun topGenres(chaptersPerManga: Map<Long, Int>, mangaInfo: Map<Long, WrappedMangaInfo>): List<GenreShare> {
        val chaptersPerGenre = mutableMapOf<String, Int>()
        chaptersPerManga.forEach { (mangaId, chapters) ->
            mangaInfo[mangaId]?.genres.orEmpty()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .forEach { genre -> chaptersPerGenre[genre] = chaptersPerGenre.getOrElse(genre) { 0 } + chapters }
        }
        val total = chaptersPerGenre.values.sum()
        if (total == 0) return emptyList()
        return chaptersPerGenre.entries
            .sortedByDescending { it.value }
            .take(TOP_GENRE_COUNT)
            .map { GenreShare(genre = it.key, percent = it.value * PERCENT / total) }
    }

    fun longestStreak(readDays: List<LocalDate>): Int {
        val days = readDays.distinct().sorted()
        if (days.isEmpty()) return 0
        var longest = 1
        var current = 1
        days.zipWithNext { previous, next ->
            current = if (previous.plus(1, DateTimeUnit.DAY) == next) current + 1 else 1
            longest = maxOf(longest, current)
        }
        return longest
    }
}
