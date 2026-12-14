package eu.kanade.tachiyomi.data.library

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File

@Serializable
data class UpdateError(
    val mangaId: Long,
    val title: String,
    val sourceId: Long,
    val message: String?,
    val failedAt: Long,
)

/**
 * Mangas que falharam no último update em que entraram. Um manga sai da lista quando um update
 * seguinte corre bem, para um update só de uma categoria não apagar os erros das outras.
 */
@Inject
@SingleIn(AppScope::class)
class UpdateErrorStore(
    context: Context,
    private val json: Json,
) {

    private val file = File(context.filesDir, FILE_NAME)

    private val _errors = MutableStateFlow(read())
    val errors: StateFlow<List<UpdateError>> = _errors.asStateFlow()

    fun record(failed: List<UpdateError>, updatedMangaIds: Set<Long>) {
        val failedIds = failed.mapTo(HashSet()) { it.mangaId }
        save { current ->
            current.filterNot { it.mangaId in failedIds || it.mangaId in updatedMangaIds } + failed
        }
    }

    fun remove(mangaIds: Set<Long>) {
        save { current -> current.filterNot { it.mangaId in mangaIds } }
    }

    fun clear() {
        save { emptyList() }
    }

    @Synchronized
    private fun save(change: (List<UpdateError>) -> List<UpdateError>) {
        _errors.update(change)
        try {
            file.writeText(json.encodeToString(_errors.value))
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "UpdateErrorStore: não deu para gravar" }
        }
    }

    private fun read(): List<UpdateError> {
        return try {
            if (file.exists()) json.decodeFromString(file.readText()) else emptyList()
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "UpdateErrorStore: ficheiro estragado" }
            emptyList()
        }
    }

    private companion object {
        const val FILE_NAME = "update_errors.json"
    }
}
