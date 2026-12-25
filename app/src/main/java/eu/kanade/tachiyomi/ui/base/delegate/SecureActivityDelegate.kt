package eu.kanade.tachiyomi.ui.base.delegate

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.view.inspector.WindowInspector
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.zacsweers.metro.Inject
import eu.kanade.domain.base.BasePreferences
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.ui.library.HiddenTab
import eu.kanade.tachiyomi.ui.security.UnlockActivity
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil.isAuthenticationSupported
import eu.kanade.tachiyomi.util.view.setSecureScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

interface SecureActivityDelegate {
    fun registerSecureActivity(activity: AppCompatActivity)

    /** Tapa a miniatura das apps recentes enquanto esta activity existir, mesmo com a aba Hidden fechada. */
    fun hideFromRecents()

    fun coverHiddenOnFocusLoss(hasFocus: Boolean)

    companion object {
        /**
         * Set to true if we need the first activity to authenticate.
         *
         * Always require unlock if app is killed.
         */
        var requireUnlock = true

        fun onApplicationStopped(context: Context) {
            val preferences = context.appGraph.securityPreferences
            if (!preferences.useAuthenticator.get()) return

            if (!AuthenticatorUtil.isAuthenticating) {
                // Return if app is closed in locked state
                if (requireUnlock) return
                // Save app close time if lock is delayed
                if (preferences.lockAppAfter.get() > 0) {
                    preferences.lastAppClosed.set(System.currentTimeMillis())
                }
            }
        }

        /**
         * Checks if unlock is needed when app comes foreground.
         */
        fun onApplicationStart(context: Context) {
            val preferences = context.appGraph.securityPreferences
            if (!preferences.useAuthenticator.get()) return

            val lastClosedPref = preferences.lastAppClosed

            // `requireUnlock` can be true on process start or if app was closed in locked state
            if (!AuthenticatorUtil.isAuthenticating && !requireUnlock) {
                requireUnlock = when (val lockDelay = preferences.lockAppAfter.get()) {
                    -1 -> false // Never
                    0 -> true // Always
                    else -> lastClosedPref.get() + lockDelay * 60_000 <= System.currentTimeMillis()
                }
            }

            lastClosedPref.delete()
        }

        fun unlock() {
            requireUnlock = false
        }
    }
}

class SecureActivityDelegateImpl : SecureActivityDelegate, DefaultLifecycleObserver {

    private lateinit var activity: AppCompatActivity

    @Inject private lateinit var preferences: BasePreferences

    @Inject private lateinit var securityPreferences: SecurityPreferences

    @Inject private lateinit var hiddenTab: HiddenTab

    private val alwaysHiddenFromRecents = MutableStateFlow(false)

    override fun hideFromRecents() {
        alwaysHiddenFromRecents.value = true
    }

    private var isHiddenFromRecents = false
    private var coverJob: Job? = null

    /**
     * Nas apps recentes a activity continua RESUMED e o Android mostra a janela ao vivo em vez da miniatura: tapa-se a
     * janela quando a app perde o foco. Um diálogo ou menu da app também o tira à janela, mas o foco fica na app.
     */
    override fun coverHiddenOnFocusLoss(hasFocus: Boolean) {
        coverJob?.cancel()
        if (hasFocus) {
            activity.window.decorView.foreground = null
            return
        }
        if (!isHiddenFromRecents || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        coverJob = activity.lifecycleScope.launch {
            delay(FOCUS_CHECK_MILLIS)
            while (activity.lifecycle.currentState == Lifecycle.State.RESUMED) {
                val appHasFocus = WindowInspector.getGlobalWindowViews().any { it.hasWindowFocus() }
                activity.window.decorView.foreground = if (appHasFocus) null else Color.BLACK.toDrawable()
                delay(FOCUS_CHECK_MILLIS)
            }
        }
    }

    override fun registerSecureActivity(activity: AppCompatActivity) {
        this.activity = activity
        Injekt.get<Context>().appGraph.inject(this)
        activity.lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        setSecureScreen()
    }

    override fun onResume(owner: LifecycleOwner) {
        setAppLock()
    }

    private fun setSecureScreen() {
        // A aba fecha ao sair da app: só volta a mostrar a miniatura quando a activity regressa
        val hiddenFromRecentsFlow = combine(hiddenTab.isOpen, alwaysHiddenFromRecents) { isOpen, always ->
            isOpen || always
        }
            .flowWithLifecycle(activity.lifecycle, Lifecycle.State.RESUMED)
            .onStart { emit(hiddenTab.isOpen.value) }
            .onEach { isHiddenFromRecents = it }

        val canHideOnlyRecents = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (canHideOnlyRecents) {
            hiddenFromRecentsFlow
                .onEach { isHidden ->
                    activity.setRecentsScreenshotEnabled(!isHidden)
                    if (isHidden) {
                        activity.setTaskDescription(
                            ActivityManager.TaskDescription.Builder().setBackgroundColor(Color.BLACK).build(),
                        )
                    }
                }
                .launchIn(activity.lifecycleScope)
        }

        val secureScreenFlow = securityPreferences.secureScreen.changes()
        val incognitoModeFlow = preferences.incognitoMode.changes()
        val needsSecureScreenFlow = if (canHideOnlyRecents) flowOf(false) else hiddenFromRecentsFlow
        combine(
            secureScreenFlow,
            incognitoModeFlow,
            needsSecureScreenFlow,
        ) { secureScreen, incognitoMode, needsSecureScreen ->
            needsSecureScreen ||
                secureScreen == SecurityPreferences.SecureScreenMode.ALWAYS ||
                (secureScreen == SecurityPreferences.SecureScreenMode.INCOGNITO && incognitoMode)
        }
            .onEach(activity.window::setSecureScreen)
            .launchIn(activity.lifecycleScope)
    }

    private fun setAppLock() {
        if (!securityPreferences.useAuthenticator.get()) return
        if (activity.isAuthenticationSupported()) {
            if (!SecureActivityDelegate.requireUnlock) return
            activity.startActivity(Intent(activity, UnlockActivity::class.java))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(0, 0)
            }
        } else {
            securityPreferences.useAuthenticator.set(false)
        }
    }

    private companion object {
        const val FOCUS_CHECK_MILLIS = 150L
    }
}
