package tachiyomi.domain.chapter.service

object VolumeRecognition {

    // "Vol.3", "Vol 3", "Volume 03", "vol.3 ch.12"; um "v2" solto não conta porque costuma ser a versão
    private val volumePattern = Regex("""(?i)(?<![a-z])vol(?:ume)?\.?\s*(\d+)""")

    fun parseVolume(chapterName: String): Int? {
        return volumePattern.find(chapterName)?.groupValues?.get(1)?.toIntOrNull()
    }
}
