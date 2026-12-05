package dev.geminilimit.widget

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
import java.util.concurrent.TimeUnit

class UsageWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        for (p in UsageStore.enabledProviders(ctx)) {
            when (val r = UsageFetcher.fetch(ctx, p)) {
                is FetchResult.Ok -> {
                    UsageStore.save(ctx, p, r.usage)
                    Alerts.check(ctx, p, r.usage)
                }
                FetchResult.NeedsLogin -> UsageStore.saveError(ctx, p, ctx.getString(R.string.err_login))
                is FetchResult.Failed -> UsageStore.saveError(ctx, p, r.message)
            }
            UsageWidget.refreshAll(ctx)
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "usage_periodic"
        private const val NOW = "usage_now"

        private val network = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        /** 15 minutes is the shortest interval Android allows for background work. */
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<UsageWorker>(15, TimeUnit.MINUTES)
                .setConstraints(network)
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun refreshNow(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<UsageWorker>().setConstraints(network).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
        }

        fun cancel(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork(PERIODIC)
        }
    }
}
