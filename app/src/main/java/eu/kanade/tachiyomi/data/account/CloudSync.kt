package eu.kanade.tachiyomi.data.account

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.anime.MalAnimeApi
import eu.kanade.tachiyomi.data.anime.MalAnimeSync
import eu.kanade.tachiyomi.util.system.toast
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import tachiyomi.core.common.i18n.pluralStringResource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.lang.withUIContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.i18n.MR
import kotlin.time.Duration.Companion.seconds

/**
 * Sync automático da biblioteca com a cloud, para a app toda:
 * - ao entrar na conta e ao abrir a app: import do que mudou na cloud e depois upload do que mudou localmente
 * - poucos segundos depois de cada alteração local (favoritos, estados, progresso): upload incremental
 * - quando volta a haver internet: import e upload, para enviar o que falhou sem rede
 * O primeiro sync de um utilizador num aparelho junta as duas bibliotecas e nunca apaga nada.
 */
@Inject
@SingleIn(AppScope::class)
class CloudSync(
    private val context: Context,
    private val repo: LibrarySupabaseRepository,
    private val mangaRepository: MangaRepository,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val updateChapter: UpdateChapter,
    private val libraryPreferences: LibraryPreferences,
    private val malAnimeSync: MalAnimeSync,
    private val libraryRequests: LibraryRequests,
    private val mangaMalSync: MangaMalSync,
) {

    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    private var scope: CoroutineScope? = null
    private var lastAutoSync = 0L
    private var malMangaSyncOff = false

    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope) {
        if (BuildConfig.SUPABASE_URL.isBlank()) {
            logcat(LogPriority.WARN) { "Sync: sem SUPABASE_URL (falta ignorance/local.properties), sync desligado" }
            return
        }
        this.scope = scope
        malAnimeSync.start(scope)

        supabase.auth.sessionStatus
            .map { (it as? SessionStatus.Authenticated)?.session?.user?.id }
            .distinctUntilChanged()
            .onEach { userId ->
                mutableState.value = State(lastSyncAt = userId?.let(::lastSyncAt) ?: 0L)
                if (userId != null) sync(Mode.AUTO)
            }
            .launchIn(scope)

        mangaRepository.getLastLocalChangeAsFlow()
            .distinctUntilChanged()
            .drop(1)
            .debounce(UPLOAD_DEBOUNCE)
            .onEach { sync(Mode.UPLOAD) }
            .launchIn(scope)

        context.getSystemService(ConnectivityManager::class.java)
            ?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        // Também é chamado ao registar se já houver rede; o intervalo evita repetir o sync do arranque
                        if (System.currentTimeMillis() - lastAutoSync >= NETWORK_MIN_INTERVAL_MS) sync(Mode.AUTO)
                    }
                },
            )
    }

    /** Botão Retry do Account, depois de um sync falhado. */
    fun retry() = sync(Mode.AUTO)

    fun onAppForeground() {
        if (System.currentTimeMillis() - lastAutoSync < FOREGROUND_MIN_INTERVAL_MS) return
        sync(Mode.AUTO)
    }

    /** Os mangas que já não estão na cloud saem também da biblioteca local. */
    fun removeLocalOnly() {
        val mangas = state.value.localOnly
        mutableState.update { it.copy(localOnly = emptyList()) }
        scope?.launchIO {
            mutex.withLock {
                mangaRepository.updateAll(mangas.map { MangaUpdate(id = it.id, favorite = false) })
                // Já não estão na cloud: não há remoção para enviar
                mangaRepository.clearCloudDirty(mangas.map { it.id })
            }
        }
    }

    /** Os mangas que já não estão na cloud ficam e voltam a ser enviados no próximo upload. */
    fun keepLocalOnly() {
        val mangas = state.value.localOnly
        mutableState.update { it.copy(localOnly = emptyList()) }
        scope?.launchIO { mangaRepository.markCloudDirty(mangas.map { it.id }) }
    }

    private fun sync(mode: Mode) {
        val scope = scope ?: return
        val userId = supabase.auth.currentUserOrNull()?.id ?: return
        if (mode == Mode.AUTO) {
            lastAutoSync = System.currentTimeMillis()
            // Os animes do MAL têm sync próprio: ao abrir a app, ao entrar e quando volta a rede
            malAnimeSync.requestSync()
        }

        scope.launchIO {
            mutex.withLock {
                // Pode ter havido logout enquanto esperava pela vez
                if (supabase.auth.currentUserOrNull()?.id != userId) return@withLock
                try {
                    run(userId, mode)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e) { "Sync: falhou ($mode)" }
                    mutableState.update { it.copy(running = false, progress = null, error = failureReason()) }
                }
            }
        }
    }

    private suspend fun run(userId: String, mode: Mode) {
        val start = System.currentTimeMillis()
        val uploadMarker = libraryPreferences.lastCloudUploadSync(userId)
        val downloadMarker = libraryPreferences.lastCloudDownloadSync(userId)
        val firstSync = uploadMarker.get() == 0L || downloadMarker.get() == 0L

        // O upload a seguir a uma alteração só precisa do import se for o primeiro sync
        val doImport = mode == Mode.AUTO || firstSync

        mutableState.update { it.copy(running = true, progress = null) }
        val onProgress = { current: Int, total: Int -> mutableState.update { it.copy(progress = current to total) } }

        var ok = true
        if (doImport) {
            // O import pode trazer as primeiras alterações do MAL nos mangas: antes, um backup
            backupBeforeMalMangaSync(userId)
            val since = if (firstSync) 0L else downloadMarker.get()
            // Uma vez por utilizador: volta a ler todo o progresso, que as versões antigas perdiam
            val progressRecovered = libraryPreferences.cloudProgressRecovered(userId)
            // Uma vez por utilizador (0.46.0): volta a ler a biblioteca toda, para saber o que está escondido
            val hiddenRead = libraryPreferences.cloudHiddenRead(userId)
            val result = repo.reconcileCloudToLocal(
                userId = userId,
                since = since,
                pendingSince = uploadMarker.get(),
                updateChapter = updateChapter,
                fullProgress = !firstSync && !progressRecovered.get(),
                fullLibrary = !hiddenRead.get(),
                onProgress = onProgress,
            )
            if (result.ok) progressRecovered.set(true)
            if (result.ok) hiddenRead.set(true)
            if (result.ok) downloadMarker.set(start) else ok = false
            showLocalOnly(result.localOnly)
        }

        // Pedidos do site para acrescentar mangas: entram antes do upload, para irem já para a cloud
        val requested = if (mode == Mode.AUTO) processLibraryRequests(userId) else emptyList()

        // Uma vez por utilizador (0.34.0): reenvia tudo para a cloud ficar com os links e todos os capítulos
        val webUrlsSent = libraryPreferences.cloudWebUrlsSent(userId)
        val wholeUpload = firstSync || (ok && !webUrlsSent.get())

        // No primeiro sync, enviar sem ter juntado o progresso da cloud podia fazer recuar capítulos lidos
        if (ok || !firstSync) {
            val favorites = if (wholeUpload) mangaRepository.getFavorites() else emptyList()
            val result = if (wholeUpload) {
                repo.uploadWholeLibrary(
                    userId = userId,
                    localMangaList = favorites,
                    getChapters = getChaptersByMangaId,
                    onProgress = onProgress,
                )
            } else {
                repo.syncLocalChangesToCloud(
                    userId = userId,
                    since = uploadMarker.get(),
                    onProgress = onProgress,
                )
            }
            if (result.ok) {
                // Só avança o marco se tudo correu bem; o que falhou volta a ir no próximo
                // Com extensões por instalar faltam links: volta a enviar tudo depois de as instalar
                if (wholeUpload && repo.missingSources(favorites) == 0) webUrlsSent.set(true)
                uploadMarker.set(start)
                mangaRepository.clearCloudSyncedBefore(start)
            } else {
                ok = false
            }
        }

        if (requested.isNotEmpty()) {
            libraryRequests.finish(userId, requested, uploaded = ok)
            val titles = requested.filterNot { it.alreadyInLibrary }.map { it.title }
            if (titles.isNotEmpty()) {
                withUIContext { context.toast(context.stringResource(MR.strings.library_request_added, titles.joinToString())) }
            }
        }

        // Mangas com o MAL: depois do upload, para o servidor já ter o que mudou neste telemóvel
        if (ok) syncMangaWithMal(userId, mode)

        mutableState.update {
            it.copy(
                running = false,
                progress = null,
                lastSyncAt = if (ok) start else it.lastSyncAt,
                error = if (ok) null else failureReason(),
            )
        }
    }

    private suspend fun backupBeforeMalMangaSync(userId: String) {
        try {
            mangaMalSync.backupBeforeFirstSync(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Sync: falhou o backup antes do sync dos mangas com o MAL" }
        }
    }

    /**
     * Fontes instaladas e ligações do tracker (no sync automático) e o sync dos mangas com o MAL no servidor.
     * Com o sync dos mangas desligado, o upload a seguir a cada alteração não volta a perguntar ao servidor.
     */
    private suspend fun syncMangaWithMal(userId: String, mode: Mode) {
        if (mode == Mode.UPLOAD && malMangaSyncOff) return
        try {
            if (mode == Mode.AUTO) {
                mangaMalSync.uploadDevice(userId)
                if (!malMangaSyncOff) mangaMalSync.uploadTrackerLinks(userId)
            }
            malMangaSyncOff = !mangaMalSync.syncWithMal()
        } catch (e: CancellationException) {
            throw e
        } catch (e: MalAnimeApi.FunctionException) {
            // Sem MAL ligado não há sync dos mangas
            malMangaSyncOff = true
            logcat(LogPriority.WARN) { "Sync: mangas com o MAL parados (${e.errorCode})" }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Sync: falhou o sync dos mangas com o MAL" }
        }
    }

    private suspend fun processLibraryRequests(userId: String): List<LibraryRequests.Added> =
        try {
            libraryRequests.process(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Sync: falhou a leitura dos pedidos do site" }
            emptyList()
        }

    private suspend fun showLocalOnly(mangas: List<Manga>) {
        val before = state.value.localOnly.map { it.id }.toSet()
        mutableState.update { it.copy(localOnly = mangas) }
        if (mangas.isNotEmpty() && mangas.map { it.id }.toSet() != before) {
            withUIContext {
                context.toast(
                    context.pluralStringResource(MR.plurals.cloud_sync_local_only_toast, mangas.size, mangas.size),
                )
            }
        }
    }

    // O repositório apanha as exceções e só devolve ok = false: o motivo deduz-se do estado da rede e da sessão
    private fun failureReason(): SyncError {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val online = connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val expiresAt = supabase.auth.currentSessionOrNull()?.expiresAt?.toEpochMilliseconds() ?: 0L
        return when {
            !online -> SyncError.OFFLINE
            expiresAt < System.currentTimeMillis() -> SyncError.SESSION_EXPIRED
            else -> SyncError.SERVER
        }
    }

    private fun lastSyncAt(userId: String): Long =
        maxOf(
            libraryPreferences.lastCloudUploadSync(userId).get(),
            libraryPreferences.lastCloudDownloadSync(userId).get(),
        )

    data class State(
        val running: Boolean = false,
        val progress: Pair<Int, Int>? = null,
        val lastSyncAt: Long = 0L,
        // Favoritos locais que já não estão na cloud, à espera de o utilizador decidir
        val localOnly: List<Manga> = emptyList(),
        // Motivo do último sync falhado; volta a null quando um sync corre bem
        val error: SyncError? = null,
    )

    enum class SyncError { OFFLINE, SESSION_EXPIRED, SERVER }

    private enum class Mode { AUTO, UPLOAD }

    private companion object {
        val UPLOAD_DEBOUNCE = 5.seconds
        const val FOREGROUND_MIN_INTERVAL_MS = 60_000L
        const val NETWORK_MIN_INTERVAL_MS = 10_000L
    }
}
