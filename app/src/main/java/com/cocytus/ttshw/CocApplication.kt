package com.cocytus.ttshw

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class CocApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        val pruneWork = PeriodicWorkRequestBuilder<CachePruneWorker>(
            12L, TimeUnit.HOURS,
            12L, TimeUnit.HOURS
        ).build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "cache_prune_work",
            ExistingPeriodicWorkPolicy.KEEP,
            pruneWork
        )
    }
}
