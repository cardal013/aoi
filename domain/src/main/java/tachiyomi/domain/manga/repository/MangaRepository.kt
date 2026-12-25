package tachiyomi.domain.manga.repository

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.model.MangaWithChapterCount

interface MangaRepository {

    suspend fun getMangaById(id: Long): Manga

    fun getMangaByIdAsFlow(id: Long): Flow<Manga>

    suspend fun getMangaByUrlAndSourceId(url: String, sourceId: Long): Manga?

    fun getMangaByUrlAndSourceIdAsFlow(url: String, sourceId: Long): Flow<Manga?>

    suspend fun getFavorites(): List<Manga>

    /** Favoritos cujo favorito ou estado de leitura mudou desde [since] (ms), para o sync incremental. */
    suspend fun getFavoritesModifiedSince(since: Long): List<Manga>

    /** Mangas retirados da biblioteca desde [since] (ms), para o sync incremental. */
    suspend fun getRemovedFromLibrarySince(since: Long): List<Manga>

    suspend fun clearCloudDirty(mangaIds: List<Long>)

    /** Marca os mangas (e os capítulos com progresso) para o próximo upload. */
    suspend fun markCloudDirty(mangaIds: List<Long>)

    /** Mangas apagados da base de dados desde [since] (ms), como (source, url). */
    suspend fun getDeletedForCloudSince(since: Long): List<Pair<Long, String>>

    /** Apaga as marcas de sync anteriores a [before] (ms), que já foram enviadas. */
    suspend fun clearCloudSyncedBefore(before: Long)

    /** Instante (ms) da última alteração local por enviar à cloud. */
    fun getLastLocalChangeAsFlow(): Flow<Long>

    suspend fun getReadMangaNotInLibrary(): List<Manga>

    suspend fun getLibraryManga(): List<LibraryManga>

    fun getLibraryMangaAsFlow(): Flow<List<LibraryManga>>

    /** Mangas da aba Hidden. Não aparecem em [getLibraryManga]. */
    suspend fun getHiddenLibraryManga(): List<LibraryManga>

    fun getHiddenLibraryMangaAsFlow(): Flow<List<LibraryManga>>

    suspend fun getHiddenMangaIds(): Set<Long>

    fun getHiddenMangaIdsAsFlow(): Flow<Set<Long>>

    suspend fun isHidden(mangaId: Long): Boolean

    suspend fun hideManga(mangaIds: List<Long>)

    /** Deixa de esconder os mangas; o progresso lido enquanto escondidos passa a ir para a cloud. */
    suspend fun showManga(mangaIds: List<Long>)

    fun getFavoritesBySourceId(sourceId: Long): Flow<List<Manga>>

    suspend fun getDuplicateLibraryManga(id: Long, title: String): List<MangaWithChapterCount>

    suspend fun getUpcomingManga(
        statuses: Set<Long>,
        excludedCategories: List<Long>,
        includedCategories: List<Long>,
    ): Flow<List<Manga>>

    suspend fun resetViewerFlags(): Boolean

    suspend fun setMangaCategories(mangaId: Long, categoryIds: List<Long>)

    suspend fun update(update: MangaUpdate): Boolean

    suspend fun updateAll(mangaUpdates: List<MangaUpdate>): Boolean

    suspend fun insertNetworkManga(manga: List<Manga>): List<Manga>
}
