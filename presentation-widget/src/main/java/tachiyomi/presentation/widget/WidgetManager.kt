package tachiyomi.presentation.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.LifecycleCoroutineScope
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.updates.interactor.GetUpdates

class WidgetManager(
    private val getUpdates: GetUpdates,
    private val securityPreferences: SecurityPreferences,
) {
    // KMK -->
    private var appContext: Context? = null
    private var lifecycleScope: LifecycleCoroutineScope? = null
    private var updateJob: Job? = null
    // KMK <--

    fun Context.init(scope: LifecycleCoroutineScope) {
        // KMK -->
        appContext = applicationContext
        lifecycleScope = scope
        instance = this@WidgetManager
        refreshSubscription()
        // KMK <--
    }

    // KMK -->
    @Synchronized
    internal fun refreshSubscription() {
        val context = appContext ?: return
        val scope = lifecycleScope ?: return
        scope.launch(Dispatchers.IO) {
            val active = hasActiveWidgets(context)
            synchronized(this@WidgetManager) {
                if (active) {
                    if (updateJob?.isActive != true) {
                        updateJob = startObserving(context, scope)
                    }
                } else {
                    updateJob?.cancel()
                    updateJob = null
                }
            }
        }
    }

    private fun startObserving(context: Context, scope: LifecycleCoroutineScope): Job {
        return combine(
            getUpdates.subscribe(read = false, after = BaseUpdatesGridGlanceWidget.DateLimit.toEpochMilli()),
            securityPreferences.useAuthenticator.changes(),
            transform = { a, b -> a to b },
        )
            .distinctUntilChanged { old, new ->
                old.second == new.second &&
                    old.first.map { it.chapterId }.toSet() == new.first.map { it.chapterId }.toSet()
            }
            .onEach {
                try {
                    UpdatesGridGlanceWidget().updateAll(context)
                    UpdatesGridCoverScreenGlanceWidget().updateAll(context)
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e) { "Failed to update widget" }
                }
            }
            .flowOn(Dispatchers.Default)
            .launchIn(scope)
    }

    private fun hasActiveWidgets(context: Context): Boolean {
        return try {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            manager.getAppWidgetIds(ComponentName(context, UpdatesGridGlanceReceiver::class.java)).isNotEmpty() ||
                manager.getAppWidgetIds(
                    ComponentName(context, UpdatesGridCoverScreenGlanceReceiver::class.java),
                ).isNotEmpty()
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Failed to query active widgets" }
            false
        }
    }

    companion object {
        @Volatile
        private var instance: WidgetManager? = null

        internal fun onWidgetsChanged() {
            instance?.refreshSubscription()
        }
    }
    // KMK <--
}
