package eu.kanade.tachiyomi.ui.library

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class TapCounterTest {

    @Test
    fun `abre ao quinto toque seguido`() {
        val counter = TapCounter()

        (1..5).map { counter.tap(now = 10_000L + it * 200) } shouldBe listOf(false, false, false, false, true)
    }

    @Test
    fun `uma pausa entre toques recomeça a contagem`() {
        val counter = TapCounter()
        repeat(4) { counter.tap(now = 10_000L + it * 200) }

        counter.tap(now = 20_000L) shouldBe false
        counter.tap(now = 20_200L) shouldBe false
    }

    @Test
    fun `tocar noutra aba recomeça a contagem`() {
        val counter = TapCounter()
        repeat(4) { counter.tap(now = 10_000L + it * 100) }
        counter.reset()

        counter.tap(now = 10_500L) shouldBe false
    }
}
