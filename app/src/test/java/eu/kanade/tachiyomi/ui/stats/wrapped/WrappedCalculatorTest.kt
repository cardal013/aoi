package eu.kanade.tachiyomi.ui.stats.wrapped

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.Month
import org.junit.jupiter.api.Test

class WrappedCalculatorTest {

    private val minuteInMillis = 60_000L

    private val mangaInfo = mapOf(
        1L to WrappedMangaInfo(1L, "ORV", listOf("Action", "Fantasy"), isCompleted = true),
        2L to WrappedMangaInfo(2L, "Eleceed", listOf("Action", "Comedy"), isCompleted = false),
    )

    private fun read(mangaId: Long, month: Int, day: Int, hour: Int = 23) = ReadEntry(
        mangaId = mangaId,
        readAt = LocalDateTime(2026, month, day, hour, 0),
        durationMillis = 30 * minuteInMillis,
    )

    @Test
    fun `resumo do ano`() {
        val entries = listOf(
            read(1L, 3, 1),
            read(1L, 3, 2),
            read(1L, 3, 3),
            read(1L, 8, 10),
            read(2L, 8, 11, hour = 9),
            ReadEntry(1L, LocalDateTime(2025, 12, 31, 23, 0), minuteInMillis),
        )

        val stats = WrappedCalculator.calculate(2026, entries, mangaInfo).shouldNotBeNull()

        stats.chapterCount shouldBe 5
        stats.mangaCount shouldBe 2
        stats.finishedCount shouldBe 1
        stats.readHours shouldBe 2
        stats.biggestMonth shouldBe Month.MARCH
        stats.topMangaId shouldBe 1L
        stats.topMangaChapters shouldBe 4
        stats.topMangaFirstMonth shouldBe Month.MARCH
        stats.topGenres.first() shouldBe GenreShare("Action", 50)
        stats.usualHour shouldBe 23
        stats.longestStreak shouldBe 3
    }

    @Test
    fun `dia da semana com mais capitulos`() {
        val entries = listOf(read(1L, 12, 13), read(1L, 12, 6), read(2L, 12, 7))

        WrappedCalculator.calculate(2026, entries, mangaInfo).shouldNotBeNull().bestWeekday shouldBe DayOfWeek.SUNDAY
    }

    @Test
    fun `sem leituras no ano nao ha wrapped`() {
        WrappedCalculator.calculate(2026, listOf(ReadEntry(1L, LocalDateTime(2025, 5, 1, 10, 0), 0)), mangaInfo)
            .shouldBeNull()
    }

    @Test
    fun `sequencia de dias seguidos`() {
        val days = listOf(
            LocalDate(2026, 1, 30),
            LocalDate(2026, 1, 31),
            LocalDate(2026, 2, 1),
            LocalDate(2026, 2, 3),
            LocalDate(2026, 2, 1),
        )

        WrappedCalculator.longestStreak(days) shouldBe 3
    }
}
