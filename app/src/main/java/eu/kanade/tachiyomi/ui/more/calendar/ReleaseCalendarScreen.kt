package eu.kanade.tachiyomi.ui.more.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.cheonjaeung.compose.grid.SimpleGridCells
import com.cheonjaeung.compose.grid.VerticalGrid
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minusMonth
import kotlinx.datetime.plus
import kotlinx.datetime.plusMonth
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toJavaMonth
import mihon.feature.upcoming.components.calendar.CalenderHeader
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.time.Clock

private const val DAYS_OF_WEEK = 7
private const val AGENDA_DAYS = 30
private const val COVERS_PER_DAY = 2
private val ExactColor = Color(0xFF4CAF50)
private val ApproximateColor = Color(0xFFE0B040)

class ReleaseCalendarScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<ReleaseCalendarViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()

        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshToday() }
        LaunchedEffect(state.today) {
            val nextMidnight = state.today.plus(1, DateTimeUnit.DAY).atStartOfDayIn(TimeZone.currentSystemDefault())
            delay(nextMidnight - Clock.System.now())
            viewModel.refreshToday()
        }

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.release_calendar),
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { contentPadding ->
            if (state.isLoading) {
                LoadingScreen()
                return@Scaffold
            }

            LazyColumn(contentPadding = PaddingValues(bottom = MaterialTheme.padding.large) + contentPadding) {
                item { ViewSelector(selected = state.view, onSelect = viewModel::setView) }
                item { PredictionWarning() }

                when (state.view) {
                    CalendarView.MONTH -> monthView(
                        state = state,
                        onSelectDay = viewModel::selectDay,
                        onChangeMonth = viewModel::setSelectedYearMonth,
                        onClickManga = { navigator.push(MangaScreen(it)) },
                    )
                    CalendarView.AGENDA -> agendaView(
                        state = state,
                        onClickManga = { navigator.push(MangaScreen(it)) },
                    )
                }
            }
        }
    }
}

private operator fun PaddingValues.plus(other: PaddingValues): PaddingValues {
    return PaddingValues(
        top = calculateTopPadding() + other.calculateTopPadding(),
        bottom = calculateBottomPadding() + other.calculateBottomPadding(),
    )
}

@Composable
private fun ViewSelector(selected: CalendarView, onSelect: (CalendarView) -> Unit) {
    val options = listOf(
        CalendarView.MONTH to stringResource(MR.strings.release_calendar_month),
        CalendarView.AGENDA to stringResource(MR.strings.release_calendar_agenda),
    )
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
    ) {
        options.forEachIndexed { index, (view, label) ->
            SegmentedButton(
                selected = view == selected,
                onClick = { onSelect(view) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) {
                Text(label)
            }
        }
    }
}

@Composable
private fun PredictionWarning() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small)
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp))
            .padding(MaterialTheme.padding.medium),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Text(text = "ⓘ", color = MaterialTheme.colorScheme.onSecondaryContainer)
        Text(
            text = stringResource(MR.strings.release_calendar_prediction_warning),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

private fun LazyListScope.monthView(
    state: ReleaseCalendarViewModel.State,
    onSelectDay: (LocalDate) -> Unit,
    onChangeMonth: (YearMonth) -> Unit,
    onClickManga: (Long) -> Unit,
) {
    val yearMonth = state.selectedYearMonth
    val releasesInMonth = state.releasesBetween(yearMonth.firstDay, yearMonth.lastDay)
    val releasesOnSelectedDay = state.releasesBetween(state.selectedDay, state.selectedDay)[state.selectedDay]
        .orEmpty()

    item {
        CalenderHeader(
            yearMonth = yearMonth,
            onPreviousClick = { onChangeMonth(yearMonth.minusMonth()) },
            onNextClick = { onChangeMonth(yearMonth.plusMonth()) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = MaterialTheme.padding.small)
                .padding(start = MaterialTheme.padding.medium),
        )
    }
    item {
        MonthGrid(
            yearMonth = yearMonth,
            today = state.today,
            selectedDay = state.selectedDay,
            releases = releasesInMonth,
            onSelectDay = onSelectDay,
        )
    }
    item {
        DayTitle(
            day = state.selectedDay,
            today = state.today,
            expectedCount = releasesOnSelectedDay.size,
        )
    }
    if (releasesOnSelectedDay.isEmpty()) {
        item {
            Text(
                text = stringResource(MR.strings.release_calendar_nothing_expected),
                modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    items(releasesOnSelectedDay, key = { "month-${it.manga.id}" }) { manga ->
        CalendarMangaItem(manga = manga, onClick = { onClickManga(manga.manga.id) })
    }
    item { Column { MangaOutsideCalendar(state) } }
}

private fun LazyListScope.agendaView(
    state: ReleaseCalendarViewModel.State,
    onClickManga: (Long) -> Unit,
) {
    val lastDay = state.today.plus(AGENDA_DAYS, DateTimeUnit.DAY)
    val releases = state.releasesBetween(state.today, lastDay)

    if (releases.isEmpty()) {
        item {
            Text(
                text = stringResource(MR.strings.release_calendar_empty),
                modifier = Modifier.padding(MaterialTheme.padding.medium),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    releases.forEach { (day, mangaOnDay) ->
        item(key = "agenda-header-$day") {
            DayTitle(day = day, today = state.today, expectedCount = null)
        }
        items(mangaOnDay, key = { "agenda-$day-${it.manga.id}" }) { manga ->
            CalendarMangaItem(manga = manga, onClick = { onClickManga(manga.manga.id) })
        }
    }
    item { Column { MangaOutsideCalendar(state) } }
}

@Composable
private fun MonthGrid(
    yearMonth: YearMonth,
    today: LocalDate,
    selectedDay: LocalDate,
    releases: Map<LocalDate, List<CalendarManga>>,
    onSelectDay: (LocalDate) -> Unit,
) {
    val firstDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek.value
    val weekDays = remember(firstDayOfWeek) {
        (0 until DAYS_OF_WEEK).map { java.time.DayOfWeek.of((firstDayOfWeek - 1 + it) % DAYS_OF_WEEK + 1) }
    }
    val emptyCellCount = weekDays.indexOf(yearMonth.firstDay.dayOfWeek.toJavaDayOfWeek())

    VerticalGrid(
        columns = SimpleGridCells.Fixed(DAYS_OF_WEEK),
        modifier = Modifier.padding(horizontal = MaterialTheme.padding.small),
    ) {
        weekDays.forEach { weekDay ->
            Text(
                text = weekDay.getDisplayName(TextStyle.NARROW, Locale.ENGLISH),
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        repeat(emptyCellCount) { Box {} }
        repeat(yearMonth.numberOfDays) { dayIndex ->
            val day = LocalDate(yearMonth.year, yearMonth.month, dayIndex + 1)
            DayCell(
                day = day,
                isToday = day == today,
                isSelected = day == selectedDay,
                isPast = day < today,
                releases = releases[day].orEmpty(),
                onClick = { onSelectDay(day) },
            )
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    isToday: Boolean,
    isSelected: Boolean,
    isPast: Boolean,
    releases: List<CalendarManga>,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .padding(2.dp)
            .height(64.dp)
            .then(
                if (isSelected) Modifier.background(MaterialTheme.colorScheme.primaryContainer, shape) else Modifier,
            )
            .then(
                if (isToday) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape) else Modifier,
            )
            .clickable(onClick = onClick)
            .padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = day.day.toString(),
            fontSize = 13.sp,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
            color = when {
                isToday -> MaterialTheme.colorScheme.primary
                isPast -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            releases.take(COVERS_PER_DAY).forEach { manga ->
                MangaCover.Book(
                    data = manga.manga.asMangaCover(),
                    modifier = Modifier.width(16.dp),
                )
            }
        }
        if (releases.size > COVERS_PER_DAY) {
            Text(
                text = "+${releases.size - COVERS_PER_DAY}",
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DayTitle(day: LocalDate, today: LocalDate, expectedCount: Int?) {
    val weekday = day.dayOfWeek.toJavaDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val month = day.month.toJavaMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    val dayName = when (day) {
        today -> stringResource(MR.strings.release_calendar_today, weekday, day.day)
        today.plus(1, DateTimeUnit.DAY) -> stringResource(MR.strings.release_calendar_tomorrow, weekday, day.day)
        else -> "$weekday ${day.day} $month"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = MaterialTheme.padding.medium,
                end = MaterialTheme.padding.medium,
                top = MaterialTheme.padding.large,
                bottom = MaterialTheme.padding.small,
            ),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Text(
            text = dayName,
            style = MaterialTheme.typography.titleSmall,
            color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        if (expectedCount != null && expectedCount > 0) {
            Text(
                text = stringResource(MR.strings.release_calendar_expected, expectedCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CalendarMangaItem(manga: CalendarManga, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(
            data = manga.manga.asMangaCover(),
            modifier = Modifier.height(64.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = manga.manga.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            manga.nextChapterNumber?.let { number ->
                Text(
                    text = stringResource(MR.strings.release_calendar_chapter, number.toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RhythmChip(manga.prediction)
        }
    }
}

@Composable
private fun RhythmChip(prediction: ReleasePrediction) {
    val weekday = prediction.rhythmStart.dayOfWeek.toJavaDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val text = when {
        prediction.rhythm == ReleaseRhythm.APPROXIMATE ->
            stringResource(MR.strings.release_calendar_about_every_days, prediction.intervalDays)
        prediction.intervalDays == 1 -> stringResource(MR.strings.release_calendar_every_day)
        prediction.intervalDays == DAYS_OF_WEEK -> stringResource(MR.strings.release_calendar_every_weekday, weekday)
        prediction.intervalDays == DAYS_OF_WEEK * 2 ->
            stringResource(MR.strings.release_calendar_every_other_weekday, weekday)
        else -> stringResource(MR.strings.release_calendar_every_days, prediction.intervalDays)
    }
    val color = if (prediction.rhythm == ReleaseRhythm.EXACT) ExactColor else ApproximateColor
    Text(
        text = text,
        modifier = Modifier
            .background(color.copy(alpha = 0.16f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        color = color,
    )
}

@Composable
private fun MangaOutsideCalendar(state: ReleaseCalendarViewModel.State) {
    MangaNote(MR.strings.release_calendar_no_pattern, state.mangaWithoutPattern)
    MangaNote(MR.strings.release_calendar_paused, state.pausedManga)
}

@Composable
private fun MangaNote(text: StringResource, manga: List<Manga>) {
    if (manga.isEmpty()) return
    Text(
        text = stringResource(text, manga.joinToString { it.title }),
        modifier = Modifier.padding(
            start = MaterialTheme.padding.medium,
            end = MaterialTheme.padding.medium,
            top = MaterialTheme.padding.large,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
