package eu.kanade.tachiyomi.data.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.util.system.workManager
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.manga.model.ReadingStatus
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.source.local.isLocal
import java.util.concurrent.TimeUnit

/**
 * Com Wi-Fi, deixa transferidos os próximos capítulos por ler de cada manga em Reading.
 * Os capítulos lidos são apagados pela regra "apagar depois de ler" que já existe.
 */
class NextChaptersDownloadJob(context: Context, workerParams: WorkerParameters) :
    CoroutineWorker(context, workerParams) {

    private val graph: AppGraph = context.metroGraph()

    @Inject lateinit var getFavorites: GetFavorites

    @Inject lateinit var mangaRepository: MangaRepository

    @Inject lateinit var getNextChapters: GetNextChapters

    @Inject lateinit var downloadManager: DownloadManager

    @Inject lateinit var downloadPreferences: DownloadPreferences

    override suspend fun doWork(): Result {
        graph.inject(this)
        if (!downloadPreferences.keepNextChaptersReady.get()) return Result.success()

        val chaptersPerManga = downloadPreferences.keepNextChaptersReadyCount.get()
        withIOContext {
            val hiddenIds = mangaRepository.getHiddenMangaIds()
            getFavorites.await()
                .filter { it.readingStatus == ReadingStatus.READING && !it.isLocal() && it.id !in hiddenIds }
                .forEach { manga ->
                    val missingChapters = getNextChapters.await(manga.id)
                        .take(chaptersPerManga)
                        .filter { chapter ->
                            downloadManager.getQueuedDownloadOrNull(chapter.id) == null &&
                                !downloadManager.isChapterDownloaded(
                                    chapter.name,
                                    chapter.scanlator,
                                    chapter.url,
                                    manga.title,
                                    manga.source,
                                )
                        }
                    if (missingChapters.isNotEmpty()) {
                        downloadManager.downloadChapters(manga, missingChapters)
                    }
                }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "NextChaptersDownload"
        private const val INTERVAL_HOURS = 6L

        fun setupTask(context: Context, enabled: Boolean) {
            if (!enabled) {
                context.workManager.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<NextChaptersDownloadJob>(INTERVAL_HOURS, TimeUnit.HOURS)
                .setConstraints(constraints)
                .addTag(WORK_NAME)
                .build()
            context.workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
