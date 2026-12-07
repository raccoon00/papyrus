package io.github.raccoon00.papyrus.data

import android.util.Log
import io.github.raccoon00.papyrus.core.db.Decision
import io.github.raccoon00.papyrus.core.db.DiscoveryLogDao
import io.github.raccoon00.papyrus.core.db.DiscoveryLogEntity
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DiscoveryLogger @Inject constructor(
    private val logDao: DiscoveryLogDao,
) {
    suspend fun log(
        event: String,
        file: File? = null,
        decision: String? = null,
        score: Double? = null,
        reasons: List<String> = emptyList(),
        message: String? = null,
        paperId: Long? = null,
        copyId: Long? = null,
    ) {
        val detail = buildString {
            append("event=").append(event)
            file?.let { append(" file=").append(it.name).append(" size=").append(it.length()) }
            decision?.let { append(" decision=").append(it) }
            score?.let { append(" score=").append("%,.1f".format(it)) }
            if (reasons.isNotEmpty()) append(" reasons=").append(reasons.joinToString(","))
            message?.let { append(" message=").append(it) }
            paperId?.let { append(" paper=").append(it) }
            copyId?.let { append(" copy=").append(it) }
        }
        Log.d(TAG, detail)
        logDao.insert(
            DiscoveryLogEntity(
                timestamp = System.currentTimeMillis(),
                uri = file?.absolutePath,
                displayName = file?.name,
                event = event,
                decision = decision,
                score = score,
                reasons = reasons,
                message = message,
                paperId = paperId,
                copyId = copyId,
            ),
        )
    }

    suspend fun logResult(
        event: String,
        file: File,
        decision: String,
        score: Double,
        reasons: List<String>,
        message: String? = null,
        paperId: Long? = null,
        copyId: Long? = null,
    ) = log(event, file, decision, score, reasons, message, paperId, copyId)

    companion object {
        const val TAG = "PapyrusDiscovery"
        const val EVENT_SCAN = "scan"
        const val EVENT_FORCED = "forced_by_user"
        const val EVENT_METADATA = "metadata"
        const val EVENT_ERROR = "error"
        const val DECISION_FORCED = Decision.FORCED
    }
}
