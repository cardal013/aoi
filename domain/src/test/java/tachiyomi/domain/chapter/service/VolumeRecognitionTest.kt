package tachiyomi.domain.chapter.service

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class VolumeRecognitionTest {

    @Test
    fun `Formatos com volume`() {
        VolumeRecognition.parseVolume("Mokushiroku Alice Vol.1 Ch.4: Misrepresentation") shouldBe 1
        VolumeRecognition.parseVolume("Vol. 12 Chapter 98") shouldBe 12
        VolumeRecognition.parseVolume("Volume 03 - Chapter 20") shouldBe 3
        VolumeRecognition.parseVolume("vol.7 ch.50") shouldBe 7
    }

    @Test
    fun `Sem volume`() {
        VolumeRecognition.parseVolume("Chapter 5") shouldBe null
        VolumeRecognition.parseVolume("Chapter 5 v2") shouldBe null
        VolumeRecognition.parseVolume("Revolution Ch. 3") shouldBe null
    }
}
