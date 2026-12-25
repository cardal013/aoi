package eu.kanade.tachiyomi.ui.more

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.core.preference.PreferenceMutableState
import eu.kanade.core.preference.asState
import eu.kanade.domain.base.BasePreferences
import eu.kanade.presentation.more.MoreScreen
import eu.kanade.presentation.more.settings.screen.data.CreateBackupScreen
import eu.kanade.presentation.more.settings.screen.data.RestoreBackupScreen
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.account.AdminRepository
import eu.kanade.tachiyomi.data.account.CloudSync
import eu.kanade.tachiyomi.data.backup.restore.BackupRestoreJob
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.library.UpdateErrorStore
import eu.kanade.tachiyomi.ui.category.CategoryScreen
import eu.kanade.tachiyomi.ui.download.DownloadQueueScreen
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.more.account.AccountScreen
import eu.kanade.tachiyomi.ui.more.admin.AdminScreen
import eu.kanade.tachiyomi.ui.more.calendar.ReleaseCalendarScreen
import eu.kanade.tachiyomi.ui.more.updateerrors.UpdateErrorsScreen
import eu.kanade.tachiyomi.ui.setting.SettingsScreen
import eu.kanade.tachiyomi.ui.stats.StatsScreen
import eu.kanade.tachiyomi.ui.stats.wrapped.WrappedScreen
import eu.kanade.tachiyomi.ui.stats.wrapped.WrappedSeason
import eu.kanade.tachiyomi.ui.tutorial.TutorialAction
import eu.kanade.tachiyomi.ui.tutorial.TutorialTarget
import eu.kanade.tachiyomi.util.system.DeviceUtil
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import soup.compose.material.motion.animation.materialFadeThroughIn
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

data object MoreTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            return TabOptions(
                index = 4u,
                title = stringResource(MR.strings.label_more),
                icon = painterResource(R.drawable.ic_more_horiz_24dp),
            )
        }

    override suspend fun onReselect(navigator: Navigator) {
        navigator.push(SettingsScreen())
    }

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val viewModel = metroViewModel<MoreViewModel>()
        val downloadQueueState by viewModel.downloadQueueState.collectAsState()
        val isAdmin by viewModel.isAdmin.collectAsState()
        val syncFailed by viewModel.syncFailed.collectAsState()
        val updateErrorCount by viewModel.updateErrorCount.collectAsState()

        val chooseBackup = rememberLauncherForActivityResult(
            object : ActivityResultContracts.GetContent() {
                override fun createIntent(context: android.content.Context, input: String): android.content.Intent {
                    val intent = super.createIntent(context, input)
                    return android.content.Intent.createChooser(
                        intent,
                        context.stringResource(MR.strings.file_select_backup),
                    )
                }
            },
        ) {
            if (it == null) {
                context.toast(MR.strings.file_null_uri_error)
                return@rememberLauncherForActivityResult
            }

            navigator.push(RestoreBackupScreen(it.toString()))
        }

        val importBackup: () -> Unit = {
            if (!BackupRestoreJob.isRunning(context.workManager)) {
                if (DeviceUtil.isMiui && DeviceUtil.isMiuiOptimizationDisabled()) {
                    context.toast(MR.strings.restore_miui_warning)
                }
                chooseBackup.launch("*/*")
            } else {
                context.toast(MR.strings.restore_in_progress)
            }
        }
        TutorialAction(TutorialTarget.Backup, importBackup)
        TutorialAction(TutorialTarget.Account) { navigator.push(AccountScreen()) }

        var showBackupDialog by remember { mutableStateOf(false) }
        if (showBackupDialog) {
            BackupDialog(
                onDismissRequest = { showBackupDialog = false },
                onImport = {
                    showBackupDialog = false
                    importBackup()
                },
                onExport = {
                    showBackupDialog = false
                    navigator.push(CreateBackupScreen())
                },
            )
        }

        MoreScreen(
            downloadQueueStateProvider = { downloadQueueState },
            downloadedOnly = viewModel.downloadedOnly,
            onDownloadedOnlyChange = { viewModel.downloadedOnly = it },
            incognitoMode = viewModel.incognitoMode,
            onIncognitoModeChange = { viewModel.incognitoMode = it },
            onClickDownloadQueue = { navigator.push(DownloadQueueScreen) },
            updateErrorCount = updateErrorCount,
            onClickUpdateErrors = { navigator.push(UpdateErrorsScreen()) },
            onClickHistory = { navigator.push(HistoryTab) },
            onClickCategories = { navigator.push(CategoryScreen()) },
            onClickStats = { navigator.push(StatsScreen()) },
            onClickDataAndStorage = { navigator.push(SettingsScreen(SettingsScreen.Destination.DataAndStorage)) },
            onClickBackup = { showBackupDialog = true },
            onClickAccount = { navigator.push(AccountScreen()) },
            syncFailed = syncFailed,
            isAdmin = isAdmin,
            onClickAdmin = { navigator.push(AdminScreen()) },
            onClickReleaseCalendar = { navigator.push(ReleaseCalendarScreen()) },
            wrappedYear = remember {
                val today = WrappedSeason.today()
                WrappedSeason.yearFor(today).takeIf { WrappedSeason.isInSeason(today) }
            },
            onClickWrapped = { navigator.push(WrappedScreen()) },
            onClickSettings = { navigator.push(SettingsScreen()) },
            onClickAbout = { navigator.push(SettingsScreen(SettingsScreen.Destination.About)) },
        )
    }
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class MoreViewModel(
    private val downloadManager: DownloadManager,
    adminRepository: AdminRepository,
    cloudSync: CloudSync,
    updateErrorStore: UpdateErrorStore,
    mangaRepository: MangaRepository,
    preferences: BasePreferences,
) : ViewModel() {

    var downloadedOnly by preferences.downloadedOnly.asState(viewModelScope)
    var incognitoMode by preferences.incognitoMode.asState(viewModelScope)

    private var _downloadQueueState: MutableStateFlow<DownloadQueueState> = MutableStateFlow(DownloadQueueState.Stopped)
    val downloadQueueState: StateFlow<DownloadQueueState> = _downloadQueueState.asStateFlow()

    val updateErrorCount: StateFlow<Int> = combine(
        updateErrorStore.errors,
        mangaRepository.getHiddenMangaIdsAsFlow(),
    ) { errors, hiddenIds -> errors.count { it.mangaId !in hiddenIds } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val isAdmin: StateFlow<Boolean> = adminRepository.isAdmin
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    // Sem rede não conta: o sync volta a correr sozinho quando a rede volta
    val syncFailed: StateFlow<Boolean> = cloudSync.state
        .map { it.error != null && it.error != CloudSync.SyncError.OFFLINE }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    init {
        // Handle running/paused status change and queue progress updating
        viewModelScope.launchIO {
            combine(
                downloadManager.isDownloaderRunning,
                downloadManager.queueState,
                mangaRepository.getHiddenMangaIdsAsFlow(),
            ) { isRunning, downloadQueue, hiddenIds ->
                Pair(isRunning, downloadQueue.count { it.manga.id !in hiddenIds })
            }
                .collectLatest { (isDownloading, downloadQueueSize) ->
                    val pendingDownloadExists = downloadQueueSize != 0
                    _downloadQueueState.value = when {
                        !pendingDownloadExists -> DownloadQueueState.Stopped
                        !isDownloading -> DownloadQueueState.Paused(downloadQueueSize)
                        else -> DownloadQueueState.Downloading(downloadQueueSize)
                    }
                }
        }
    }
}

sealed interface DownloadQueueState {
    data object Stopped : DownloadQueueState
    data class Paused(val pending: Int) : DownloadQueueState
    data class Downloading(val pending: Int) : DownloadQueueState
}

@Composable
private fun BackupDialog(
    onDismissRequest: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.more_backup)) },
        text = { Text(stringResource(MR.strings.more_backup_summary)) },
        confirmButton = {
            TextButton(onClick = onExport) {
                Text(stringResource(MR.strings.more_backup_export))
            }
        },
        dismissButton = {
            TextButton(onClick = onImport) {
                Text(stringResource(MR.strings.more_backup_import))
            }
        },
    )
}
