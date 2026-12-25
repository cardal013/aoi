package eu.kanade.tachiyomi.ui.more.updateerrors

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.library.UpdateError
import eu.kanade.tachiyomi.data.library.UpdateErrorStore
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.service.SourceManager

@Immutable
data class FailedManga(
    val manga: Manga,
    val sourceName: String,
    val webUrl: String?,
)

@Immutable
data class UpdateErrorGroup(
    val message: String?,
    val kind: UpdateErrorKind,
    val mangas: List<FailedManga>,
)

enum class UpdateErrorKind { SOURCE_MISSING, BLOCKED, NOT_FOUND, TOO_MANY_REQUESTS, TIMEOUT, OTHER }

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class UpdateErrorsViewModel(
    private val updateErrorStore: UpdateErrorStore,
    private val getManga: GetManga,
    private val mangaRepository: MangaRepository,
    private val sourceManager: SourceManager,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
) : ViewModel() {

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        viewModelScope.launchIO {
            updateErrorStore.errors.collectLatest { errors -> _state.update { it.copy(groups = group(errors)) } }
        }
    }

    fun retry(mangaIds: List<Long>) {
        if (_state.value.retrying.isNotEmpty()) return
        _state.update { it.copy(retrying = mangaIds.toSet()) }
        viewModelScope.launchIO {
            mangaIds.forEach { mangaId ->
                val manga = getManga.await(mangaId)
                if (manga != null) {
                    updateMangaFromRemote(manga = manga, fetchChapters = true, manualFetch = true)
                        .onSuccess { updateErrorStore.remove(setOf(mangaId)) }
                }
                _state.update { it.copy(retrying = it.retrying - mangaId) }
            }
        }
    }

    fun clear() {
        updateErrorStore.clear()
    }

    private suspend fun group(errors: List<UpdateError>): List<UpdateErrorGroup> {
        val outsideLibrary = mutableSetOf<Long>()
        val hiddenIds = mangaRepository.getHiddenMangaIds()
        val failed = errors.mapNotNull { error ->
            val manga = getManga.await(error.mangaId)?.takeIf { it.favorite && it.id !in hiddenIds }
            if (manga == null) {
                outsideLibrary += error.mangaId
                return@mapNotNull null
            }
            val source = sourceManager.getOrStub(manga.source)
            val webUrl = (source as? HttpSource)?.let { runCatching { it.getMangaUrl(manga.toSManga()) }.getOrNull() }
            error to FailedManga(manga = manga, sourceName = source.toString(), webUrl = webUrl)
        }
        if (outsideLibrary.isNotEmpty()) updateErrorStore.remove(outsideLibrary)

        return failed
            .groupBy({ it.first.message }, { it.second })
            .map { (message, mangas) ->
                UpdateErrorGroup(
                    message = message,
                    kind = kindOf(message, mangas),
                    mangas = mangas.sortedBy { it.manga.title.lowercase() },
                )
            }
            .sortedByDescending { it.mangas.size }
    }

    private suspend fun kindOf(message: String?, mangas: List<FailedManga>): UpdateErrorKind {
        val text = message.orEmpty().lowercase()
        return when {
            mangas.all { sourceManager.get(it.manga.source) == null } -> UpdateErrorKind.SOURCE_MISSING
            "cloudflare" in text || "403" in text -> UpdateErrorKind.BLOCKED
            "404" in text -> UpdateErrorKind.NOT_FOUND
            "429" in text -> UpdateErrorKind.TOO_MANY_REQUESTS
            "timeout" in text || "timed out" in text -> UpdateErrorKind.TIMEOUT
            else -> UpdateErrorKind.OTHER
        }
    }

    @Immutable
    data class State(
        val groups: List<UpdateErrorGroup>? = null,
        val retrying: Set<Long> = emptySet(),
    )
}
