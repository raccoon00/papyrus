package io.github.raccoon00.papyrus.metadata

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.raccoon00.papyrus.core.db.MetadataStatus
import io.github.raccoon00.papyrus.data.PaperRepository

@HiltWorker
class MetadataWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val enricher: MetadataEnricher,
    private val repository: PaperRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val paperId = inputData.getLong(KEY_PAPER_ID, -1L)
        if (paperId <= 0) return Result.failure()
        return when (enricher.enrich(paperId)) {
            EnrichmentOutcome.Success -> Result.success()
            is EnrichmentOutcome.PermanentFailure -> Result.failure()
            EnrichmentOutcome.Retry -> {
                if (runAttemptCount >= MAX_ATTEMPTS) {
                    repository.setMetadataStatus(
                        paperId,
                        MetadataStatus.FAILED,
                        "Gave up after ${runAttemptCount + 1} attempts",
                    )
                    Result.failure()
                } else {
                    Result.retry()
                }
            }
        }
    }

    companion object {
        const val KEY_PAPER_ID = "paper_id"
        private const val MAX_ATTEMPTS = 3
    }
}
