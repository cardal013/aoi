package eu.kanade.tachiyomi.ui.stats.wrapped

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.storage.cacheImageDir
import eu.kanade.tachiyomi.util.storage.getUriCompat
import eu.kanade.tachiyomi.util.system.toShareIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Month
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toJavaMonth
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import java.io.File
import java.time.format.TextStyle
import java.util.Locale

private const val PAGE_COUNT = 5
private const val SUMMARY_PAGE = PAGE_COUNT - 1
private const val PNG_QUALITY = 100
private val CardText = Color.White
private val CardTextSoft = Color.White.copy(alpha = 0.75f)
private val BarColor = Color.White.copy(alpha = 0.85f)
private val BarColorSoft = Color.White.copy(alpha = 0.3f)

private val PageGradients = listOf(
    listOf(Color(0xFF3B5BDB), Color(0xFF7048E8)),
    listOf(Color(0xFFC2255C), Color(0xFFF76707)),
    listOf(Color(0xFF0B7285), Color(0xFF2B8A3E)),
    listOf(Color(0xFF5F3DC4), Color(0xFF1864AB)),
    listOf(Color(0xFF212529), Color(0xFF364FC7)),
)

class WrappedScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<WrappedViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            when (val current = state) {
                WrappedState.Loading -> LoadingScreen()
                is WrappedState.Empty -> Text(
                    text = stringResource(MR.strings.wrapped_empty, current.year),
                    modifier = Modifier.align(Alignment.Center),
                    color = CardText,
                )
                is WrappedState.Ready -> WrappedPager(current)
            }
            IconButton(
                onClick = navigator::pop,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 12.dp),
            ) {
                Icon(MaterialSymbols.Rounded.Close, contentDescription = null, tint = CardText)
            }
        }
    }
}

@Composable
private fun WrappedPager(state: WrappedState.Ready) {
    val pagerState = rememberPagerState { PAGE_COUNT }
    val summaryLayer = rememberGraphicsLayer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(PageGradients[page])),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 16.dp),
            ) {
                PageProgress(current = page)
                Spacer(Modifier.height(48.dp))
                when (page) {
                    0 -> ChaptersPage(state.stats)
                    1 -> MangaOfTheYearPage(state)
                    2 -> GenresPage(state.stats)
                    3 -> BestDayPage(state.stats)
                    else -> SummaryPage(
                        state = state,
                        layer = summaryLayer,
                        onShare = {
                            scope.launch {
                                val bitmap = summaryLayer.toImageBitmap().asAndroidBitmap()
                                shareImage(context, bitmap, state.stats.year)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PageProgress(current: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(PAGE_COUNT) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .background(if (index <= current) BarColor else BarColorSoft, RoundedCornerShape(2.dp)),
            )
        }
    }
}

@Composable
private fun ChaptersPage(stats: WrappedStats) {
    SmallLabel(stringResource(MR.strings.wrapped_you_read, stats.year))
    BigNumber(stats.chapterCount.toString())
    MediumText(stringResource(MR.strings.wrapped_chapters))
    Spacer(Modifier.height(12.dp))
    SmallLabel(stringResource(MR.strings.wrapped_from_manga, stats.mangaCount, stats.readHours))
    Spacer(Modifier.height(40.dp))
    Bars(
        values = stats.chaptersPerMonth,
        labels = Month.entries.map { it.toJavaMonth().getDisplayName(TextStyle.NARROW, Locale.ENGLISH) },
        highlightIndex = stats.biggestMonth.ordinal,
    )
    Spacer(Modifier.height(16.dp))
    SmallLabel(stringResource(MR.strings.wrapped_biggest_month, stats.biggestMonth.englishName()))
}

@Composable
private fun ColumnScope.MangaOfTheYearPage(state: WrappedState.Ready) {
    SmallLabel(stringResource(MR.strings.wrapped_manga_of_year))
    Spacer(Modifier.height(24.dp))
    MangaCover.Book(
        data = state.topManga.asMangaCover(),
        modifier = Modifier
            .height(260.dp)
            .align(Alignment.CenterHorizontally),
        shape = RoundedCornerShape(12.dp),
    )
    Spacer(Modifier.height(24.dp))
    Text(
        text = state.topManga.title,
        color = CardText,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(8.dp))
    SmallLabel(
        stringResource(
            MR.strings.wrapped_manga_of_year_detail,
            state.stats.topMangaChapters,
            state.stats.topMangaFirstMonth.englishName(),
        ),
    )
}

@Composable
private fun GenresPage(stats: WrappedStats) {
    SmallLabel(stringResource(MR.strings.wrapped_top_genres))
    Spacer(Modifier.height(32.dp))
    if (stats.topGenres.isEmpty()) {
        MediumText(stringResource(MR.strings.wrapped_no_genres))
        return
    }
    val biggestPercent = stats.topGenres.first().percent.coerceAtLeast(1)
    stats.topGenres.forEachIndexed { index, genre ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${index + 1}", color = CardTextSoft, fontSize = 18.sp, modifier = Modifier.width(28.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(genre.genre, color = CardText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth(genre.percent.toFloat() / biggestPercent)
                        .height(8.dp)
                        .background(BarColor, RoundedCornerShape(4.dp)),
                )
            }
            Text("${genre.percent}%", color = CardText, fontSize = 18.sp, modifier = Modifier.padding(start = 12.dp))
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun BestDayPage(stats: WrappedStats) {
    SmallLabel(stringResource(MR.strings.wrapped_best_day))
    Text(
        text = stats.bestWeekday.englishName() + "s",
        color = CardText,
        fontSize = 52.sp,
        lineHeight = 60.sp,
        fontWeight = FontWeight.Black,
    )
    SmallLabel(stringResource(MR.strings.wrapped_usual_hour, stats.usualHour))
    Spacer(Modifier.height(40.dp))
    Bars(
        values = stats.chaptersPerWeekday,
        labels = DayOfWeek.entries.map { it.toJavaDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.ENGLISH) },
        highlightIndex = stats.bestWeekday.ordinal,
    )
    Spacer(Modifier.height(16.dp))
    SmallLabel(stringResource(MR.strings.wrapped_streak, stats.longestStreak))
}

@Composable
private fun ColumnScope.SummaryPage(state: WrappedState.Ready, layer: GraphicsLayer, onShare: () -> Unit) {
    val stats = state.stats
    Column(
        modifier = Modifier
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
            .background(Brush.verticalGradient(PageGradients[SUMMARY_PAGE]), RoundedCornerShape(16.dp))
            .padding(24.dp),
    ) {
        Text(
            text = stringResource(MR.strings.wrapped_title, stats.year),
            color = CardText,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.Black,
        )
        Spacer(Modifier.height(20.dp))
        SummaryRow(stringResource(MR.strings.wrapped_summary_chapters), stats.chapterCount.toString())
        SummaryRow(stringResource(MR.strings.wrapped_summary_manga), stats.mangaCount.toString())
        SummaryRow(stringResource(MR.strings.wrapped_summary_finished), stats.finishedCount.toString())
        SummaryRow(stringResource(MR.strings.wrapped_summary_hours), "~${stats.readHours}")
        SummaryRow(stringResource(MR.strings.wrapped_summary_top_manga), state.topManga.title)
        stats.topGenres.firstOrNull()?.let {
            SummaryRow(stringResource(MR.strings.wrapped_summary_top_genre), it.genre)
        }
        SummaryRow(stringResource(MR.strings.wrapped_summary_best_day), stats.bestWeekday.englishName())
    }
    Spacer(Modifier.weight(1f))
    Button(
        onClick = onShare,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = CardText, contentColor = Color.Black),
    ) {
        Text(stringResource(MR.strings.wrapped_share), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = CardTextSoft, fontSize = 15.sp)
        Text(
            text = value,
            color = CardText,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

@Composable
private fun Bars(values: List<Int>, labels: List<String>, highlightIndex: Int) {
    val biggest = values.maxOrNull()?.coerceAtLeast(1) ?: 1
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEachIndexed { index, value ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight((value.toFloat() / biggest).coerceAtLeast(0.03f))
                    .background(
                        if (index == highlightIndex) CardText else BarColorSoft,
                        RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                    ),
            )
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEach { label ->
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                color = CardTextSoft,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SmallLabel(text: String) {
    Text(text = text, color = CardTextSoft, fontSize = 17.sp)
}

@Composable
private fun MediumText(text: String) {
    Text(text = text, color = CardText, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun BigNumber(text: String) {
    Text(text = text, color = CardText, fontSize = 72.sp, lineHeight = 80.sp, fontWeight = FontWeight.Black)
}

private fun Month.englishName(): String = toJavaMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH)

private fun DayOfWeek.englishName(): String = toJavaDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH)

private suspend fun shareImage(context: Context, bitmap: Bitmap, year: Int) {
    val file = withContext(Dispatchers.IO) {
        val directory = context.cacheImageDir.apply { mkdirs() }
        File(directory, "aoi-wrapped-$year.png").apply {
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
        }
    }
    context.startActivity(file.getUriCompat(context).toShareIntent(context, type = "image/png"))
}
