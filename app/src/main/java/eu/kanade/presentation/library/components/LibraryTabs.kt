package eu.kanade.presentation.library.components

import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.category.visualName
import eu.kanade.tachiyomi.ui.library.HiddenTab
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import tachiyomi.domain.category.model.Category
import tachiyomi.presentation.core.components.material.TabText
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun LibraryTabs(
    categories: List<Category>,
    pagerState: PagerState,
    getItemCountForCategory: (Category) -> Int?,
    onTabItemClick: (Int) -> Unit,
    extraPage: LibraryExtraPage? = null,
) {
    val lastIndex = categories.lastIndex + if (extraPage != null) 1 else 0
    val currentPageIndex = pagerState.currentPage.coerceAtMost(lastIndex)
    val scrollState = rememberScrollState()
    val hasHiddenTab by rememberUpdatedState(categories.lastOrNull()?.id == HiddenTab.CATEGORY_ID)

    // A aba Hidden abre fora do ecrã, à direita de Plan to Read
    LaunchedEffect(Unit) {
        snapshotFlow { hasHiddenTab }
            .drop(1)
            .filter { it }
            .collectLatest {
                val previousMax = scrollState.maxValue
                withTimeoutOrNull(500.milliseconds) {
                    snapshotFlow { scrollState.maxValue }.first { it > previousMax }
                }
                scrollState.animateScrollTo(scrollState.maxValue)
            }
    }

    PrimaryScrollableTabRow(
        selectedTabIndex = currentPageIndex,
        scrollState = scrollState,
        edgePadding = 0.dp,
    ) {
        categories.forEachIndexed { index, category ->
            Tab(
                selected = currentPageIndex == index,
                onClick = { onTabItemClick(index) },
                text = {
                    TabText(
                        text = category.visualName,
                        badgeCount = getItemCountForCategory(category),
                    )
                },
                unselectedContentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (extraPage != null) {
            val index = categories.size
            Tab(
                selected = currentPageIndex == index,
                onClick = { onTabItemClick(index) },
                text = { TabText(text = extraPage.title, badgeCount = extraPage.count) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
