package io.github.raccoon00.papyrus.core.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

@Entity(
    tableName = "papers",
    indices = [
        Index("discoveredAt"),
        Index("lastAccessedAt"),
        Index("normalizedTitle"),
    ],
)
data class PaperEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val normalizedTitle: String,
    val authors: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val abstractText: String? = null,
    val doi: String? = null,
    val arxivId: String? = null,
    val metadataSource: String? = null,
    val metadataStatus: String = MetadataStatus.LOCAL,
    val enrichmentError: String? = null,
    val discoveredAt: Long,
    val updatedAt: Long,
    val lastAccessedAt: Long? = null,
    val preferredCopyId: Long? = null,
    val preferredExplicit: Boolean = false,
    val iconPath: String? = null,
    val searchText: String,
)

@Entity(
    tableName = "paper_copies",
    foreignKeys = [
        ForeignKey(
            entity = PaperEntity::class,
            parentColumns = ["id"],
            childColumns = ["paperId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("paperId"),
        Index(value = ["uri"], unique = true),
        Index("fingerprint"),
    ],
)
data class PaperCopyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val paperId: Long,
    val uri: String,
    val displayName: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val pageCount: Int,
    val fingerprint: String,
    val metadataTitle: String? = null,
    val metadataAuthors: List<String> = emptyList(),
    val metadataKeywords: List<String> = emptyList(),
    val metadataSubject: String? = null,
    val metadataCreator: String? = null,
    val metadataProducer: String? = null,
    val pageWidths: List<Float> = emptyList(),
    val pageHeights: List<Float> = emptyList(),
    val thumbnailPath: String? = null,
    val discoveredAt: Long,
    val lastSeenAt: Long,
    val available: Boolean = true,
)

data class PaperWithCopies(
    @Embedded val paper: PaperEntity,
    @Relation(parentColumn = "id", entityColumn = "paperId")
    val copies: List<PaperCopyEntity>,
)

@Entity(tableName = "scanned_files")
data class ScannedFileEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val pageCount: Int? = null,
    val score: Double = 0.0,
    val decision: String,
    val reasons: List<String> = emptyList(),
    val detectedTitle: String? = null,
    val detectedAuthors: List<String> = emptyList(),
    val arxivId: String? = null,
    val doi: String? = null,
    val paperId: Long? = null,
    val copyId: Long? = null,
    val scannedAt: Long,
    val error: String? = null,
    val forced: Boolean = false,
)

@Entity(tableName = "discovery_logs", indices = [Index("timestamp")])
data class DiscoveryLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val uri: String?,
    val displayName: String?,
    val event: String,
    val decision: String? = null,
    val score: Double? = null,
    val reasons: List<String> = emptyList(),
    val message: String? = null,
    val paperId: Long? = null,
    val copyId: Long? = null,
)

@Entity(
    tableName = "open_tabs",
    foreignKeys = [
        ForeignKey(
            entity = PaperCopyEntity::class,
            parentColumns = ["id"],
            childColumns = ["copyId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["copyId"], unique = true), Index("position")],
)
data class OpenTabEntity(
    @PrimaryKey val copyId: Long,
    val paperId: Long,
    val position: Int,
    val openedAt: Long,
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
)

data class TabRow(
    val copyId: Long,
    val paperId: Long,
    val position: Int,
    val title: String,
    val copyName: String,
    val available: Boolean,
    val pinned: Boolean = false,
)

@Entity(tableName = "copy_view_states")
data class CopyViewStateEntity(
    @PrimaryKey val copyId: Long,
    val pageIndex: Int,
    val pageOffset: Int,
    val zoom: Float,
    val panX: Int,
    val updatedAt: Long,
)

@Serializable
data class ReferenceRect(
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
)

object ReferenceRects {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val serializer = kotlinx.serialization.builtins.ListSerializer(ReferenceRect.serializer())

    fun encode(rects: List<ReferenceRect>): String = json.encodeToString(serializer, rects)

    fun decode(value: String?): List<ReferenceRect> =
        if (value.isNullOrBlank()) emptyList()
        else runCatching { json.decodeFromString(serializer, value) }.getOrDefault(emptyList())
}

@Entity(
    tableName = "paper_references",
    foreignKeys = [
        ForeignKey(
            entity = PaperCopyEntity::class,
            parentColumns = ["id"],
            childColumns = ["copyId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("copyId"), Index("paperId"), Index("pageIndex")],
)
data class PaperReferenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val paperId: Long,
    val copyId: Long,
    val orderIndex: Int,
    val citationNumber: Int? = null,
    val rawText: String,
    val pageIndex: Int,
    val rectsJson: String = "[]",
    val doi: String? = null,
    val arxivId: String? = null,
    val url: String? = null,
    val title: String? = null,
    val year: Int? = null,
    val matchedPaperId: Long? = null,
)

object MetadataStatus {
    const val LOCAL = "LOCAL"
    const val PENDING = "PENDING"
    const val ENRICHING = "ENRICHING"
    const val ENRICHED = "ENRICHED"
    const val FAILED = "FAILED"
}

object Decision {
    const val PAPER = "PAPER"
    const val UNCERTAIN = "UNCERTAIN"
    const val NOT_PAPER = "NOT_PAPER"
    const val FORCED = "FORCED"
    const val ERROR = "ERROR"
    const val SKIPPED = "SKIPPED"
}
