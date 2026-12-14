package eu.kanade.tachiyomi.ui.more.calendar

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test

class ReleasePredictorTest {

    private val today = LocalDate(2026, 12, 14)

    @Test
    fun `manga semanal sai sempre no mesmo dia da semana`() {
        val releases = listOf(
            LocalDate(2026, 12, 7),
            LocalDate(2026, 11, 30),
            LocalDate(2026, 11, 23),
            LocalDate(2026, 11, 16),
        )

        val prediction = ReleasePredictor.predict(releases, today).shouldNotBeNull()

        prediction.intervalDays shouldBe 7
        prediction.rhythm shouldBe ReleaseRhythm.EXACT
        prediction.nextReleaseFrom(today) shouldBe today
        prediction.nextReleaseFrom(today).dayOfWeek shouldBe DayOfWeek.MONDAY
    }

    @Test
    fun `um dia de atraso ainda conta como certo`() {
        val releases = listOf(
            LocalDate(2026, 12, 8),
            LocalDate(2026, 11, 30),
            LocalDate(2026, 11, 23),
        )

        val prediction = ReleasePredictor.predict(releases, today).shouldNotBeNull()

        prediction.rhythm shouldBe ReleaseRhythm.EXACT
        prediction.nextReleaseFrom(today) shouldBe LocalDate(2026, 12, 15)
    }

    @Test
    fun `intervalos que variam um pouco ficam aproximados`() {
        val releases = listOf(
            LocalDate(2026, 12, 1),
            LocalDate(2026, 11, 15),
            LocalDate(2026, 11, 3),
            LocalDate(2026, 10, 20),
        )

        val prediction = ReleasePredictor.predict(releases, today).shouldNotBeNull()

        prediction.intervalDays shouldBe 14
        prediction.rhythm shouldBe ReleaseRhythm.APPROXIMATE
    }

    @Test
    fun `varios capitulos no mesmo dia contam como um lancamento`() {
        val releases = listOf(
            LocalDate(2026, 12, 7),
            LocalDate(2026, 12, 7),
            LocalDate(2026, 11, 30),
            LocalDate(2026, 11, 30),
        )

        ReleasePredictor.predict(releases, today).shouldBeNull()
    }

    @Test
    fun `manga parado ha muito tempo nao tem previsao`() {
        val releases = listOf(
            LocalDate(2026, 9, 7),
            LocalDate(2026, 8, 31),
            LocalDate(2026, 8, 24),
        )

        ReleasePredictor.predict(releases, today).shouldBeNull()
    }

    @Test
    fun `lancamentos sem padrao nao tem previsao`() {
        val releases = listOf(
            LocalDate(2026, 12, 10),
            LocalDate(2026, 12, 8),
            LocalDate(2026, 11, 10),
            LocalDate(2026, 11, 9),
        )

        ReleasePredictor.predict(releases, today).shouldBeNull()
    }

    @Test
    fun `lista de lancamentos de um mes`() {
        val prediction = ReleasePrediction(
            lastRelease = LocalDate(2026, 12, 7),
            intervalDays = 7,
            rhythm = ReleaseRhythm.EXACT,
        )

        prediction.releasesBetween(LocalDate(2026, 12, 1), LocalDate(2026, 12, 31), today) shouldBe listOf(
            LocalDate(2026, 12, 14),
            LocalDate(2026, 12, 21),
            LocalDate(2026, 12, 28),
        )
    }
}
