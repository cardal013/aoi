package eu.kanade.tachiyomi.ui.more.calendar

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.ReadingStatus
import kotlin.math.floor
import kotlin.time.Clock
import kotlin.time.Instant

@Immutable
data class CalendarManga(
    val manga: Manga,
    val nextChapterNumber: Double?,
    val prediction: ReleasePrediction,
)

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class ReleaseCalendarViewModel(
    private val getLibraryManga: GetLibraryManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
) : ViewModel() {

    private val _state = MutableStateFlow(State(today = currentDate()))
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        viewModelScope.launchIO { loadPredictions() }
    }

    // O dia de hoje vem sempre do telemóvel: volta a ser lido quando o ecrã aparece e à meia-noite
    fun refreshToday() {
        val today = currentDate()
        if (today == _state.value.today) return
        _state.update { it.copy(today = today, selectedDay = today, selectedYearMonth = today.yearMonth) }
        viewModelScope.launchIO { loadPredictions() }
    }

    fun selectDay(day: LocalDate) {
        _state.update { it.copy(selectedDay = day) }
    }

    fun setSelectedYearMonth(yearMonth: YearMonth) {
        _state.update { it.copy(selectedYearMonth = yearMonth) }
    }

    fun setView(view: CalendarView) {
        _state.update { it.copy(view = view) }
    }

    private suspend fun loadPredictions() {
        val today = _state.value.today
        val readingManga = getLibraryManga.await()
            .map { it.manga }
            .distinctBy { it.id }
            .filter { it.readingStatus == ReadingStatus.READING }

        val withPattern = mutableListOf<CalendarManga>()
        val withoutPattern = mutableListOf<Manga>()
        val paused = mutableListOf<Manga>()

        readingManga.forEach { manga ->
            val chapters = getChaptersByMangaId.await(manga.id)
            val releaseDates = releaseDatesOf(chapters)
            val prediction = ReleasePredictor.predict(releaseDates, today)
            if (manga.hasEnded() || ReleasePredictor.isPaused(releaseDates, today)) {
                paused.add(manga)
            } else if (prediction == null) {
                withoutPattern.add(manga)
            } else {
                val lastChapterNumber = chapters.filter { it.isRecognizedNumber }.maxOfOrNull { it.chapterNumber }
                withPattern.add(
                    CalendarManga(
                        manga = manga,
                        nextChapterNumber = lastChapterNumber?.let { floor(it) + 1 },
                        prediction = prediction,
                    ),
                )
            }
        }

        _state.update {
            it.copy(
                isLoading = false,
                mangaWithPattern = withPattern.sortedBy { manga -> manga.manga.title },
                mangaWithoutPattern = withoutPattern.sortedBy { manga -> manga.title },
                pausedManga = paused.sortedBy { manga -> manga.title },
            )
        }
    }

    @Immutable
    data class State(
        val today: LocalDate,
        val selectedDay: LocalDate = today,
        val selectedYearMonth: YearMonth = today.yearMonth,
        val view: CalendarView = CalendarView.MONTH,
        val isLoading: Boolean = true,
        val mangaWithPattern: List<CalendarManga> = emptyList(),
        val mangaWithoutPattern: List<Manga> = emptyList(),
        val pausedManga: List<Manga> = emptyList(),
    ) {

        fun releasesBetween(firstDay: LocalDate, lastDay: LocalDate): Map<LocalDate, List<CalendarManga>> {
            return mangaWithPattern
                .flatMap { manga ->
                    manga.prediction.releasesBetween(firstDay, lastDay, today).map { day -> day to manga }
                }
                .groupBy(keySelector = { it.first }, valueTransform = { it.second })
                .toSortedMap()
        }
    }
}

enum class CalendarView {
    MONTH,
    AGENDA,
}

// O mesmo capítulo pode vir de vários grupos: conta a primeira vez que saiu
private fun releaseDatesOf(chapters: List<Chapter>): List<LocalDate> {
    val (numbered, unnumbered) = chapters.filter { it.dateUpload > 0 }.partition { it.isRecognizedNumber }
    val firstUploads = numbered.groupBy { it.chapterNumber }.values.map { uploads -> uploads.minOf { it.dateUpload } }
    return (firstUploads + unnumbered.map { it.dateUpload }).map { it.toLocalDate() }
}

private fun Manga.hasEnded(): Boolean {
    return status == SManga.COMPLETED.toLong() || status == SManga.CANCELLED.toLong()
}

private fun currentDate(): LocalDate {
    return Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
}

private fun Long.toLocalDate(): LocalDate {
    return Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.currentSystemDefault()).date
}
