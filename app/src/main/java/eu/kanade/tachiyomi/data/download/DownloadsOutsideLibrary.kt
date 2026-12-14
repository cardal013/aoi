package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import dev.zacsweers.metro.Inject
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StorageManager

/**
 * Pastas de downloads de mangas que já não estão na biblioteca. Só olha para pastas de fontes
 * conhecidas: uma pasta de uma fonte que ainda não carregou fica sempre de fora.
 */
@Inject
class DownloadsOutsideLibrary(
    private val provider: DownloadProvider,
    private val cache: DownloadCache,
    private val sourceManager: SourceManager,
    private val storageManager: StorageManager,
    private val getFavorites: GetFavorites,
    private val downloadManager: DownloadManager,
) {

    data class MangaFolder(val sourceName: String, val mangaName: String, val dir: UniFile)

    suspend fun find(): List<MangaFolder> = withIOContext {
        val downloadsDir = storageManager.getDownloadsDirectory() ?: return@withIOContext emptyList()
        val sources = sourceManager.getOnlineSources() + sourceManager.getStubSources()
        if (sources.isEmpty()) return@withIOContext emptyList()

        val sourceIdsByDirName = sources.groupBy({ provider.getSourceDirName(it).lowercase() }, { it.id })
        val keptDirNamesBySource = (getFavorites.await() + downloadManager.queueState.value.map { it.manga })
            .groupBy({ it.source }, { provider.getMangaDirName(it.title).lowercase() })

        downloadsDir.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.isNullOrBlank() }
            .flatMap { sourceDir ->
                val sourceIds = sourceIdsByDirName[sourceDir.name!!.lowercase()] ?: return@flatMap emptyList()
                val keptDirNames = sourceIds.flatMap { keptDirNamesBySource[it].orEmpty() }.toSet()
                sourceDir.listFiles().orEmpty()
                    .filter { it.isDirectory && !it.name.isNullOrBlank() && it.name!!.lowercase() !in keptDirNames }
                    .map { MangaFolder(sourceName = sourceDir.name!!, mangaName = it.name!!, dir = it) }
            }
            .sortedBy { it.mangaName.lowercase() }
    }

    suspend fun delete(folders: List<MangaFolder>): Int = withIOContext {
        val deleted = folders.count { it.dir.delete() }
        folders.mapNotNull { it.dir.parentFile }
            .distinctBy { it.uri }
            .filter { it.listFiles().isNullOrEmpty() }
            .forEach { it.delete() }
        cache.invalidateCache()
        deleted
    }
}
