package com.tobus.notifications

import com.tobus.data.preferences.getLastFavoriteAlertCheckMillis
import android.app.job.JobParameters
import android.app.job.JobService
import android.util.Log
import com.tobus.data.preferences.ToBusPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Network-aware periodic backup & connectivity-recovery [JobService] for favorite-line and
 * GTT network service alerts. Runs alongside [FavoriteAlertsReceiver]'s AlarmManager chain,
 * automatically self-healing the alarm chain if Android ever cleared it, and delivering alerts
 * the instant connectivity returns after offline periods.
 */
class FavoriteAlertsJobService : JobService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<Int, Job>()

    override fun onStartJob(params: JobParameters?): Boolean {
        val jobParams = params ?: return false
        val jobId = jobParams.jobId
        val appContext = applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        val settings = prefs.currentSettings()
        val favorites = prefs.currentFavoriteLines()
        val isNetworkRetry = jobId == FavoriteAlertsScheduler.RETRY_JOB_ID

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

        activeJobs.remove(jobId)?.cancel()
        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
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
                coroutineContext[Job]?.let { activeJobs.remove(jobId, it) }
                // Retry with system backoff on one-shot recovery jobs if network failed transiently
                jobFinished(jobParams, isNetworkRetry && !succeeded)
            }
        }
        activeJobs[jobId] = job
        job.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        val jobId = params?.jobId
        if (jobId != null) {
            activeJobs.remove(jobId)?.cancel()
        }
        return jobId == FavoriteAlertsScheduler.RETRY_JOB_ID
    }

    override fun onDestroy() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "FavoriteAlertsJobSvc"
    }
}
