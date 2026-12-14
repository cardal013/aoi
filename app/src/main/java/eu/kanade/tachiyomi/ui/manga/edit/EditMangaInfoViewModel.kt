package eu.kanade.tachiyomi.ui.manga.edit

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.download.DownloadManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import logcat.LogPriority
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.EditedMangaField
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.source.service.SourceManager

@AssistedInject
class EditMangaInfoViewModel(
    @Assisted private val mangaId: Long,
    private val getManga: GetManga,
    private val updateManga: UpdateManga,
    private val downloadManager: DownloadManager,
    private val sourceManager: SourceManager,
    private val libraryPreferences: LibraryPreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _events = Channel<Event>(Channel.UNLIMITED)
    val events = _events.receiveAsFlow()

    private var original: Form? = null

    init {
        viewModelScope.launchIO { load() }
    }

    fun updateForm(form: Form) {
        _state.update { it.copy(form = form) }
    }

    fun save() {
        val form = _state.value.form ?: return
        val before = original ?: return
        val changed = form.changedFields(before)
        if (changed.isEmpty()) {
            _events.trySend(Event.Saved)
            return
        }
        _state.update { it.copy(busy = true) }
        viewModelScope.launchIO {
            val manga = getManga.await(mangaId) ?: return@launchIO
            apply(manga, form, changed)
            libraryPreferences.editedMangaFields.getAndSet { stored -> stored + changed.map { it.key(mangaId) } }
            _events.send(Event.Saved)
        }
    }

    fun resetToSource() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launchIO {
            val manga = getManga.await(mangaId) ?: return@launchIO
            val remote = try {
                sourceManager.getOrStub(manga.source)
                    .getMangaUpdate(manga.toSManga(), emptyList(), fetchDetails = true, fetchChapters = false)
                    .manga
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                _state.update { it.copy(busy = false) }
                _events.send(Event.ResetFailed)
                return@launchIO
            }
            libraryPreferences.editedMangaFields.getAndSet { stored ->
                stored - EditedMangaField.entries.map { it.key(mangaId) }.toSet()
            }
            val fromSource = Form(
                title = runCatching { remote.title }.getOrNull()?.takeIf { it.isNotBlank() } ?: manga.title,
                author = remote.author.orEmpty(),
                artist = remote.artist.orEmpty(),
                description = remote.description.orEmpty(),
                genres = remote.getGenres().orEmpty().joinToString(", "),
                status = remote.status.toLong(),
            )
            apply(manga, fromSource, EditedMangaField.entries.toSet())
            load()
        }
    }

    private suspend fun apply(manga: Manga, form: Form, fields: Set<EditedMangaField>) {
        val newTitle = form.title.trim().takeIf { EditedMangaField.TITLE in fields && it.isNotEmpty() }
        if (newTitle != null && newTitle != manga.title) {
            downloadManager.renameManga(manga, newTitle)
        }
        updateManga.await(
            MangaUpdate(
                id = manga.id,
                title = newTitle,
                author = form.author.trim().takeIf { EditedMangaField.AUTHOR in fields },
                artist = form.artist.trim().takeIf { EditedMangaField.ARTIST in fields },
                description = form.description.trim().takeIf { EditedMangaField.DESCRIPTION in fields },
                genre = form.genreList().takeIf { EditedMangaField.GENRE in fields },
                status = form.status.takeIf { EditedMangaField.STATUS in fields },
            ),
        )
    }

    private suspend fun load() {
        val manga = getManga.await(mangaId) ?: return
        val form = Form(
            title = manga.title,
            author = manga.author.orEmpty(),
            artist = manga.artist.orEmpty(),
            description = manga.description.orEmpty(),
            genres = manga.genre.orEmpty().joinToString(", "),
            status = manga.status,
        )
        original = form
        _state.update { State(form = form) }
    }

    @Immutable
    data class Form(
        val title: String,
        val author: String,
        val artist: String,
        val description: String,
        val genres: String,
        val status: Long,
    ) {
        fun genreList(): List<String> = genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }

        fun changedFields(before: Form): Set<EditedMangaField> = buildSet {
            if (title.trim() != before.title.trim()) add(EditedMangaField.TITLE)
            if (author.trim() != before.author.trim()) add(EditedMangaField.AUTHOR)
            if (artist.trim() != before.artist.trim()) add(EditedMangaField.ARTIST)
            if (description.trim() != before.description.trim()) add(EditedMangaField.DESCRIPTION)
            if (genreList() != before.genreList()) add(EditedMangaField.GENRE)
            if (status != before.status) add(EditedMangaField.STATUS)
        }
    }

    @Immutable
    data class State(
        val form: Form? = null,
        val busy: Boolean = false,
    )

    sealed interface Event {
        data object Saved : Event
        data object ResetFailed : Event
    }

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long): EditMangaInfoViewModel
    }
}
