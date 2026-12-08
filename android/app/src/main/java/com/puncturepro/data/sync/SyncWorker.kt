package com.puncturepro.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val sync: SyncManager,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        sync.syncNow()
        return if (sync.state.value.phase == SyncPhase.Error) Result.retry() else Result.success()
    }
}
