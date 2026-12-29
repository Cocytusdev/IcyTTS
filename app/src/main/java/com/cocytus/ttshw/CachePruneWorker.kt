package com.cocytus.ttshw

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class CachePruneWorker(
    ctx: Context,
    params: WorkerParameters
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        return try {
            val now = System.currentTimeMillis()
            val files = applicationContext.cacheDir.listFiles()
            files?.forEach { file ->
                val name = file.name
                val isTemporary = name.startsWith("ucrop_") ||
                    name.startsWith("last_") ||
                    name.startsWith("std_")
                if (isTemporary && now - file.lastModified() > ONE_HOUR_MS) {
                    file.delete()
                }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val ONE_HOUR_MS = 3_600_000L
    }
}
