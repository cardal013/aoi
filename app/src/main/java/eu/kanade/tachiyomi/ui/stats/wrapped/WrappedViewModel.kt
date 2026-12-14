package eu.kanade.tachiyomi.ui.stats.wrapped

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.ReadingStatus
import kotlin.time.Clock
import kotlin.time.Instant

object WrappedSeason {

    // Em janeiro ainda se vê o Wrapped do ano que acabou
    fun yearFor(today: LocalDate): Int {
        return if (today.month == Month.JANUARY) today.year - 1 else today.year
    }

    fun isInSeason(today: LocalDate): Boolean {
        return today.month == Month.DECEMBER || today.month == Month.JANUARY
    }

    fun today(): LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
}

sealed interface WrappedState {
    data object Loading : WrappedState
    data class Empty(val year: Int) : WrappedState
    data class Ready(val stats: WrappedStats, val topManga: Manga) : WrappedState
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class WrappedViewModel(
    private val getLibraryManga: GetLibraryManga,
    private val getHistory: GetHistory,
) : ViewModel() {

    private val _state = MutableStateFlow<WrappedState>(WrappedState.Loading)
    val state: StateFlow<WrappedState> = _state.asStateFlow()

    init {
        viewModelScope.launchIO { load() }
    }

    private suspend fun load() {
        val year = WrappedSeason.yearFor(WrappedSeason.today())
        val timeZone = TimeZone.currentSystemDefault()
        val libraryManga = getLibraryManga.await().map { it.manga }.distinctBy { it.id }

        val entries = libraryManga.flatMap { manga ->
            getHistory.await(manga.id).mapNotNull { history ->
                val readAt = history.readAt ?: return@mapNotNull null
                ReadEntry(
                    mangaId = manga.id,
                    readAt = Instant.fromEpochMilliseconds(readAt.time).toLocalDateTime(timeZone),
                    durationMillis = history.readDuration,
                )
            }
        }
        val mangaInfo = libraryManga.associate { manga ->
            manga.id to WrappedMangaInfo(
                id = manga.id,
                title = manga.title,
                genres = manga.genre.orEmpty(),
                isCompleted = manga.readingStatus == ReadingStatus.COMPLETED,
            )
        }

        val stats = WrappedCalculator.calculate(year, entries, mangaInfo)
        _state.value = if (stats == null) {
            WrappedState.Empty(year)
        } else {
            WrappedState.Ready(stats = stats, topManga = libraryManga.first { it.id == stats.topMangaId })
        }
    }
}
