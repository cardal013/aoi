package eu.kanade.presentation.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.more.settings.widget.SwitchPreferenceWidget
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.more.DownloadQueueState
import eu.kanade.tachiyomi.ui.tutorial.TutorialTarget
import eu.kanade.tachiyomi.ui.tutorial.tutorialTarget
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Help
import mihon.icons.materialsymbols.automirroredrounded.Label
import mihon.icons.materialsymbols.rounded.CalendarMonth
import mihon.icons.materialsymbols.rounded.CloudOff
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.Error
import mihon.icons.materialsymbols.rounded.Info
import mihon.icons.materialsymbols.rounded.NewReleases
import mihon.icons.materialsymbols.rounded.Person
import mihon.icons.materialsymbols.rounded.QueryStats
import mihon.icons.materialsymbols.rounded.Security
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.Storage
import mihon.icons.materialsymbols.rounded.VolunteerActivism
import tachiyomi.core.common.Constants
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun MoreScreen(
    downloadQueueStateProvider: () -> DownloadQueueState,
    downloadedOnly: Boolean,
    onDownloadedOnlyChange: (Boolean) -> Unit,
    incognitoMode: Boolean,
    onIncognitoModeChange: (Boolean) -> Unit,
    onClickDownloadQueue: () -> Unit,
    updateErrorCount: Int,
    onClickUpdateErrors: () -> Unit,
    onClickHistory: () -> Unit,
    onClickCategories: () -> Unit,
    onClickStats: () -> Unit,
    onClickDataAndStorage: () -> Unit,
    onClickBackup: () -> Unit,
    onClickSettings: () -> Unit,
    onClickAccount: () -> Unit,
    syncFailed: Boolean,
    isAdmin: Boolean,
    onClickAdmin: () -> Unit,
    onClickReleaseCalendar: () -> Unit,
    wrappedYear: Int?,
    onClickWrapped: () -> Unit,
    onClickAbout: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current

    Scaffold { contentPadding ->
        ScrollbarLazyColumn(contentPadding = contentPadding) {
            item {
                LogoHeader(
                    iconPadding = PaddingValues(vertical = 32.dp),
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(MR.strings.label_downloaded_only),
                    subtitle = stringResource(MR.strings.downloaded_only_summary),
                    icon = MaterialSymbols.Rounded.CloudOff,
                    checked = downloadedOnly,
                    onCheckedChanged = onDownloadedOnlyChange,
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(MR.strings.pref_incognito_mode),
                    subtitle = stringResource(MR.strings.pref_incognito_mode_summary),
                    icon = ImageVector.vectorResource(R.drawable.ic_glasses_24dp),
                    checked = incognitoMode,
                    onCheckedChanged = onIncognitoModeChange,
                )
            }
            item {
                TextPreferenceWidget(
                    modifier = Modifier.tutorialTarget(TutorialTarget.Account),
                    title = stringResource(MR.strings.account_title),
                    icon = MaterialSymbols.Rounded.Person,
                    widget = if (syncFailed) {
                        {
                            Box(
                                modifier = Modifier
                                    .padding(end = 16.dp)
                                    .size(10.dp)
                                    .background(MaterialTheme.colorScheme.error, CircleShape),
                            )
                        }
                    } else {
                        null
                    },
                    onPreferenceClick = onClickAccount,
                )
            }
            if (isAdmin) {
                item {
                    TextPreferenceWidget(
                        title = stringResource(MR.strings.more_admin),
                        icon = MaterialSymbols.Rounded.Security,
                        onPreferenceClick = onClickAdmin,
                    )
                }
            }

            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.release_calendar),
                    icon = MaterialSymbols.Rounded.CalendarMonth,
                    onPreferenceClick = onClickReleaseCalendar,
                )
            }

            item {
                TextPreferenceWidget(
                    modifier = Modifier.tutorialTarget(TutorialTarget.Backup),
                    title = stringResource(MR.strings.more_backup),
                    icon = MaterialSymbols.Rounded.Storage,
                    onPreferenceClick = onClickBackup,
                )
            }

            if (wrappedYear != null) {
                item {
                    TextPreferenceWidget(
                        title = stringResource(MR.strings.wrapped_title, wrappedYear),
                        icon = MaterialSymbols.Rounded.NewReleases,
                        onPreferenceClick = onClickWrapped,
                    )
                }
            }

            item { HorizontalDivider() }

            item {
                val downloadQueueState = downloadQueueStateProvider()
                TextPreferenceWidget(
                    title = stringResource(MR.strings.label_download_queue),
                    subtitle = when (downloadQueueState) {
                        DownloadQueueState.Stopped -> null
                        is DownloadQueueState.Paused -> {
                            val pending = downloadQueueState.pending
                            if (pending == 0) {
                                stringResource(MR.strings.paused)
                            } else {
                                "${stringResource(MR.strings.paused)} • ${
                                    pluralStringResource(
                                        MR.plurals.download_queue_summary,
                                        count = pending,
                                        pending,
                                    )
                                }"
                            }
                        }
                        is DownloadQueueState.Downloading -> {
                            val pending = downloadQueueState.pending
                            pluralStringResource(MR.plurals.download_queue_summary, count = pending, pending)
                        }
                    },
                    icon = MaterialSymbols.Rounded.Download,
                    onPreferenceClick = onClickDownloadQueue,
                )
            }
            if (updateErrorCount > 0) {
                item {
                    TextPreferenceWidget(
                        title = stringResource(MR.strings.update_errors),
                        subtitle = stringResource(MR.strings.update_errors_summary, updateErrorCount),
                        icon = MaterialSymbols.Rounded.Error,
                        onPreferenceClick = onClickUpdateErrors,
                    )
                }
            }
            // Aoi: o History saiu da barra de baixo (o Watch ficou no lugar dele)
            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.history),
                    icon = ImageVector.vectorResource(R.drawable.ic_history_24dp),
                    onPreferenceClick = onClickHistory,
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.categories),
                    icon = MaterialSymbols.AutoMirroredRounded.Label,
                    onPreferenceClick = onClickCategories,
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.label_stats),
                    icon = MaterialSymbols.Rounded.QueryStats,
                    onPreferenceClick = onClickStats,
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.label_data_storage),
                    icon = MaterialSymbols.Rounded.Storage,
                    onPreferenceClick = onClickDataAndStorage,
                )
            }

            item { HorizontalDivider() }

            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.label_settings),
                    icon = MaterialSymbols.Rounded.Settings,
                    onPreferenceClick = onClickSettings,
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.pref_category_about),
                    icon = MaterialSymbols.Rounded.Info,
                    onPreferenceClick = onClickAbout,
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.label_help),
                    icon = MaterialSymbols.AutoMirroredRounded.Help,
                    onPreferenceClick = { uriHandler.openUri(Constants.URL_HELP) },
                )
            }
        }
    }
}
