package eu.kanade.tachiyomi.ui.more.updateerrors

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.webview.WebViewScreen
import kotlinx.collections.immutable.persistentListOf
import mihon.feature.migration.config.MigrationConfigScreen
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.DeleteSweep
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.SwapCalls
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen

class UpdateErrorsScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<UpdateErrorsViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val groups = state.groups

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.update_errors),
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        if (!groups.isNullOrEmpty()) {
                            AppBarActions(
                                persistentListOf(
                                    AppBar.Action(
                                        title = stringResource(MR.strings.update_errors_retry_all),
                                        icon = MaterialSymbols.Rounded.Refresh,
                                        enabled = state.retrying.isEmpty(),
                                        onClick = {
                                            viewModel.retry(groups.flatMap { group -> group.mangas.map { it.manga.id } })
                                        },
                                    ),
                                    AppBar.Action(
                                        title = stringResource(MR.strings.update_errors_clear),
                                        icon = MaterialSymbols.Rounded.DeleteSweep,
                                        onClick = viewModel::clear,
                                    ),
                                ),
                            )
                        }
                    },
                )
            },
        ) { contentPadding ->
            when {
                groups == null -> LoadingScreen(Modifier.padding(contentPadding))
                groups.isEmpty() -> EmptyScreen(
                    stringRes = MR.strings.update_errors_none,
                    modifier = Modifier.padding(contentPadding),
                )
                else -> LazyColumn(contentPadding = contentPadding) {
                    groups.forEach { group ->
                        item(key = "header-${group.message}") { GroupHeader(group) }
                        items(group.mangas, key = { "${group.message}-${it.manga.id}" }) { failed ->
                            FailedMangaRow(
                                failed = failed,
                                retrying = failed.manga.id in state.retrying,
                                onClick = { navigator.push(MangaScreen(failed.manga.id)) },
                                onRetry = { viewModel.retry(listOf(failed.manga.id)) },
                                onWebView = failed.webUrl?.let { url ->
                                    { navigator.push(WebViewScreen(url, failed.manga.title, failed.manga.source)) }
                                },
                                onMigrate = { navigator.push(MigrationConfigScreen(failed.manga.id)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(group: UpdateErrorGroup) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
    ) {
        Text(
            text = "${group.message ?: stringResource(MR.strings.update_errors_unknown)} (${group.mangas.size})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            text = stringResource(group.kind.hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val UpdateErrorKind.hint: StringResource
    get() = when (this) {
        UpdateErrorKind.SOURCE_MISSING -> MR.strings.update_errors_hint_source_missing
        UpdateErrorKind.BLOCKED -> MR.strings.update_errors_hint_blocked
        UpdateErrorKind.NOT_FOUND -> MR.strings.update_errors_hint_not_found
        UpdateErrorKind.TOO_MANY_REQUESTS -> MR.strings.update_errors_hint_too_many_requests
        UpdateErrorKind.TIMEOUT -> MR.strings.update_errors_hint_timeout
        UpdateErrorKind.OTHER -> MR.strings.update_errors_hint_other
    }

@Composable
private fun FailedMangaRow(
    failed: FailedManga,
    retrying: Boolean,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    onWebView: (() -> Unit)?,
    onMigrate: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        MangaCover.Book(
            data = failed.manga.asMangaCover(),
            modifier = Modifier.height(56.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = failed.manga.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = failed.sourceName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (retrying) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = onRetry) {
                    Icon(MaterialSymbols.Rounded.Refresh, contentDescription = stringResource(MR.strings.action_retry))
                }
            }
        }
        if (onWebView != null) {
            IconButton(onClick = onWebView) {
                Icon(MaterialSymbols.Rounded.Public, contentDescription = stringResource(MR.strings.action_web_view))
            }
        }
        IconButton(onClick = onMigrate) {
            Icon(MaterialSymbols.Rounded.SwapCalls, contentDescription = stringResource(MR.strings.action_migrate))
        }
    }
}
