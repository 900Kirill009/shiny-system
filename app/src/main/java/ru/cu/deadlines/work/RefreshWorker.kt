package ru.cu.deadlines.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.cu.deadlines.data.RefreshOutcome
import ru.cu.deadlines.data.SnapshotRepository
import ru.cu.deadlines.notify.Notifications
import ru.cu.deadlines.storage.CacheStore
import ru.cu.deadlines.storage.SessionStore
import ru.cu.deadlines.widget.WidgetRenderer
import java.util.concurrent.TimeUnit

class RefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val repository = SnapshotRepository(SessionStore(context), CacheStore(context))

        val outcome = withContext(Dispatchers.IO) { repository.refresh() }

        when (outcome) {
            is RefreshOutcome.Success -> Notifications.fire(context, outcome.snapshot)
            is RefreshOutcome.Cached -> Notifications.fire(context, outcome.snapshot)
            RefreshOutcome.SessionExpired -> Unit
            is RefreshOutcome.Failed -> Unit
        }

        WidgetRenderer.renderAll(context)

        return when (outcome) {
            is RefreshOutcome.Failed -> Result.retry()
            else -> Result.success()
        }
    }
}

object RefreshScheduler {

    private const val PERIODIC_NAME = "cu-refresh-periodic"
    private const val ONCE_NAME = "cu-refresh-once"

    fun ensurePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun requestImmediate(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            ONCE_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
