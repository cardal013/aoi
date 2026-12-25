package eu.kanade.tachiyomi.ui.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.base.BasePreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tachiyomi.domain.manga.model.Manga

/**
 * Aba Hidden da biblioteca: abre com vários toques seguidos em Plan to Read e fecha ao sair da app.
 */
@Inject
@SingleIn(AppScope::class)
class HiddenTab(
    private val preferences: BasePreferences,
) {

    private val _isOpen = MutableStateFlow(false)
    val isOpen: StateFlow<Boolean> = _isOpen.asStateFlow()

    private val tapCounter = TapCounter()
    private var turnedIncognitoOn = false

    fun onPlanToReadTap(now: Long) {
        if (tapCounter.tap(now)) _isOpen.value = true
    }

    fun onOtherTabTap() {
        tapCounter.reset()
    }

    fun enter() {
        if (!_isOpen.value || preferences.incognitoMode.get()) return
        turnedIncognitoOn = true
        preferences.incognitoMode.set(true)
    }

    fun close() {
        tapCounter.reset()
        _isOpen.value = false
        // O incógnito ligado à mão fica como estava
        if (turnedIncognitoOn) preferences.incognitoMode.set(false)
        turnedIncognitoOn = false
    }

    companion object {
        const val CATEGORY_ID = -105L
    }
}

class TapCounter {

    private var count = 0
    private var lastTap = 0L

    /** @return true no toque que completa a sequência */
    fun tap(now: Long): Boolean {
        count = if (now - lastTap <= MAX_GAP_MILLIS) count + 1 else 1
        lastTap = now
        if (count < TAPS_TO_OPEN) return false
        reset()
        return true
    }

    fun reset() {
        count = 0
    }

    private companion object {
        const val TAPS_TO_OPEN = 5
        const val MAX_GAP_MILLIS = 800L
    }
}

/** Fora da aba Hidden, um manga escondido parece não estar na biblioteca. */
internal fun Manga.withoutHiddenFavorite(hiddenIds: Set<Long>): Manga {
    return if (id in hiddenIds) copy(favorite = false) else this
}
