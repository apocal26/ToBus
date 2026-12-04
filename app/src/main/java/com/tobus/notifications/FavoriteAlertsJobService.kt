package com.tobus.notifications

import android.app.job.JobParameters
import android.app.job.JobService
import android.util.Log
import com.tobus.data.preferences.ToBusPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Network-aware periodic backup & connectivity-recovery [JobService] for favorite-line and
 * GTT network service alerts. Runs alongside [FavoriteAlertsReceiver]'s AlarmManager chain,
 * automatically self-healing the alarm chain if Android ever cleared it, and delivering alerts
 * the instant connectivity returns after offline periods.
 */
class FavoriteAlertsJobService : JobService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val appContext = applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        val settings = prefs.currentSettings()
        val favorites = prefs.currentFavoriteLines()
        val isNetworkRetry = params?.jobId == FavoriteAlertsScheduler.RETRY_JOB_ID

        if (!settings.notifyFavoriteLineAlerts || favorites.isEmpty()) {
            FavoriteAlertsScheduler.syncSchedule(
                context = appContext,
                enabled = settings.notifyFavoriteLineAlerts,
                hasFavoriteLines = favorites.isNotEmpty(),
            )
            return false
        }

        // Self-heal the AlarmManager chain whenever JobScheduler wakes
        FavoriteAlertsScheduler.ensureAlarmScheduled(appContext)

        if (!isNetworkRetry && FavoriteAlertsScheduler.shouldSkipAsRecentlyChecked(
                lastCheckMillis = prefs.getLastFavoriteAlertCheckMillis(),
                nowMillis = System.currentTimeMillis(),
            )
        ) {
            return false
        }

        activeJob?.cancel()
        activeJob = serviceScope.launch {
            var succeeded = true
            try {
                succeeded = FavoriteAlertsBackgroundRunner.runBackgroundCheck(
                    context = appContext,
                    triggerTag = if (isNetworkRetry) "JOB-RETRY" else "JOB",
                    bypassRecentDedup = isNetworkRetry,
                    totalTimeoutMs = 14_000L,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.d(TAG, "Controllo avvisi background saltato: ${e.message}")
                succeeded = false
            } finally {
                // Retry with system backoff on one-shot recovery jobs if network failed transiently
                jobFinished(params, isNetworkRetry && !succeeded)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        activeJob = null
        return params?.jobId == FavoriteAlertsScheduler.RETRY_JOB_ID
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "FavoriteAlertsJobSvc"
    }
}
