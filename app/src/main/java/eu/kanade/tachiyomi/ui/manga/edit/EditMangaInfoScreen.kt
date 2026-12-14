package eu.kanade.tachiyomi.ui.manga.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.collections.immutable.persistentListOf
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen

private val STATUS_OPTIONS: List<Pair<Long, StringResource>> = listOf(
    SManga.UNKNOWN.toLong() to MR.strings.unknown,
    SManga.ONGOING.toLong() to MR.strings.ongoing,
    SManga.COMPLETED.toLong() to MR.strings.completed,
    SManga.LICENSED.toLong() to MR.strings.licensed,
    SManga.PUBLISHING_FINISHED.toLong() to MR.strings.publishing_finished,
    SManga.CANCELLED.toLong() to MR.strings.cancelled,
    SManga.ON_HIATUS.toLong() to MR.strings.on_hiatus,
)

class EditMangaInfoScreen(private val mangaId: Long) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val viewModel = assistedMetroViewModel<EditMangaInfoViewModel, EditMangaInfoViewModel.Factory> {
            create(mangaId = mangaId)
        }
        val state by viewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) {
            viewModel.events.collect { event ->
                when (event) {
                    EditMangaInfoViewModel.Event.Saved -> navigator.pop()
                    EditMangaInfoViewModel.Event.ResetFailed -> context.toast(MR.strings.edit_info_reset_failed)
                }
            }
        }

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.edit_info),
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        AppBarActions(
                            persistentListOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_save),
                                    icon = MaterialSymbols.Rounded.Check,
                                    enabled = state.form != null && !state.busy,
                                    onClick = viewModel::save,
                                ),
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.edit_info_reset),
                                    onClick = viewModel::resetToSource,
                                ),
                            ),
                        )
                    },
                )
            },
        ) { contentPadding ->
            val form = state.form
            if (form == null) {
                LoadingScreen(Modifier.padding(contentPadding))
                return@Scaffold
            }
            EditMangaInfoForm(
                form = form,
                onChange = viewModel::updateForm,
                modifier = Modifier.padding(contentPadding),
            )
        }
    }
}

@Composable
private fun EditMangaInfoForm(
    form: EditMangaInfoViewModel.Form,
    onChange: (EditMangaInfoViewModel.Form) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        OutlinedTextField(
            value = form.title,
            onValueChange = { onChange(form.copy(title = it)) },
            label = { Text(stringResource(MR.strings.title)) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.author,
            onValueChange = { onChange(form.copy(author = it)) },
            label = { Text(stringResource(MR.strings.author)) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.artist,
            onValueChange = { onChange(form.copy(artist = it)) },
            label = { Text(stringResource(MR.strings.artist)) },
            modifier = Modifier.fillMaxWidth(),
        )
        StatusField(status = form.status, onSelect = { onChange(form.copy(status = it)) })
        OutlinedTextField(
            value = form.genres,
            onValueChange = { onChange(form.copy(genres = it)) },
            label = { Text(stringResource(MR.strings.edit_info_genres)) },
            supportingText = { Text(stringResource(MR.strings.edit_info_genres_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.description,
            onValueChange = { onChange(form.copy(description = it)) },
            label = { Text(stringResource(MR.strings.edit_info_description)) },
            minLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(MR.strings.edit_info_explanation),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusField(status: Long, onSelect: (Long) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selected = STATUS_OPTIONS.firstOrNull { it.first == status } ?: STATUS_OPTIONS.first()

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = stringResource(selected.second),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(MR.strings.status)) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            STATUS_OPTIONS.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    },
                )
            }
        }
    }
}
