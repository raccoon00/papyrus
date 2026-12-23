package io.github.raccoon00.papyrus.core.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PaperDao {
    @Transaction
    @Query("SELECT * FROM papers ORDER BY COALESCE(lastAccessedAt, discoveredAt) DESC")
    fun observePapers(): Flow<List<PaperWithCopies>>

    @Transaction
    @Query("SELECT * FROM papers WHERE id = :id")
    fun observePaper(id: Long): Flow<PaperWithCopies?>

    @Transaction
    @Query("SELECT * FROM papers WHERE id = :id")
    suspend fun getPaper(id: Long): PaperWithCopies?

    @Query("SELECT * FROM papers WHERE id = :id")
    suspend fun getPaperEntity(id: Long): PaperEntity?

    @Query("SELECT * FROM papers ORDER BY COALESCE(lastAccessedAt, discoveredAt) DESC")
    suspend fun getAllPapers(): List<PaperEntity>

    @Query("SELECT * FROM papers WHERE doi = :doi LIMIT 1")
    suspend fun findByDoi(doi: String): PaperEntity?

    @Query("SELECT * FROM papers WHERE arxivId = :arxivId LIMIT 1")
    suspend fun findByArxivId(arxivId: String): PaperEntity?

    @Insert
    suspend fun insert(paper: PaperEntity): Long

    @Update
    suspend fun update(paper: PaperEntity)

    @Query("UPDATE papers SET preferredCopyId = :copyId, preferredExplicit = :explicit, updatedAt = :now WHERE id = :paperId")
    suspend fun setPreferredCopy(paperId: Long, copyId: Long, explicit: Boolean = false, now: Long = System.currentTimeMillis())

    @Query("UPDATE papers SET preferredCopyId = NULL, preferredExplicit = 0, updatedAt = :now WHERE id = :paperId")
    suspend fun clearPreferredCopy(paperId: Long, now: Long)

    @Query("UPDATE papers SET lastAccessedAt = :now, updatedAt = :now WHERE id = :paperId")
    suspend fun touchAccessed(paperId: Long, now: Long)

    @Query("UPDATE papers SET metadataStatus = :status, enrichmentError = :error, updatedAt = :now WHERE id = :paperId")
    suspend fun setMetadataStatus(paperId: Long, status: String, error: String?, now: Long)

    @Query("UPDATE papers SET iconPath = :path, updatedAt = :now WHERE id = :paperId")
    suspend fun setIconPath(paperId: Long, path: String?, now: Long)

    @Query("DELETE FROM papers WHERE id = :paperId")
    suspend fun delete(paperId: Long)

    @Query("SELECT COUNT(*) FROM papers WHERE metadataStatus IN ('PENDING', 'ENRICHING')")
    fun observePendingEnrichmentCount(): Flow<Int>
}

@Dao
interface PaperCopyDao {
    @Insert
    suspend fun insert(copy: PaperCopyEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(copy: PaperCopyEntity): Long

    @Update
    suspend fun update(copy: PaperCopyEntity)

    @Query("SELECT * FROM paper_copies WHERE uri = :uri")
    suspend fun getByUri(uri: String): PaperCopyEntity?

    @Query("SELECT * FROM paper_copies WHERE fingerprint = :fingerprint AND pageCount = :pageCount LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String, pageCount: Int): PaperCopyEntity?

    @Query("SELECT * FROM paper_copies WHERE id = :id")
    suspend fun getById(id: Long): PaperCopyEntity?

    @Query("SELECT * FROM paper_copies WHERE paperId = :paperId ORDER BY discoveredAt ASC")
    suspend fun getForPaper(paperId: Long): List<PaperCopyEntity>

    @Query("SELECT * FROM paper_copies WHERE paperId = :paperId ORDER BY discoveredAt ASC")
    fun observeForPaper(paperId: Long): Flow<List<PaperCopyEntity>>

    @Query("SELECT * FROM paper_copies WHERE available = 1")
    suspend fun getAllAvailable(): List<PaperCopyEntity>

    @Query("UPDATE paper_copies SET lastSeenAt = :now, sizeBytes = :size, lastModified = :modified, available = 1 WHERE id = :id")
    suspend fun markSeen(id: Long, now: Long, size: Long, modified: Long)

    @Query("UPDATE paper_copies SET available = 0 WHERE id = :id")
    suspend fun markUnavailable(id: Long)

    @Query("DELETE FROM paper_copies WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ScannedFileDao {
    @Query("SELECT * FROM scanned_files ORDER BY scannedAt DESC")
    fun observeAll(): Flow<List<ScannedFileEntity>>

    @Query("SELECT * FROM scanned_files ORDER BY scannedAt DESC")
    suspend fun getAll(): List<ScannedFileEntity>

    @Query("SELECT * FROM scanned_files WHERE uri = :uri")
    suspend fun get(uri: String): ScannedFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: ScannedFileEntity)

    @Query("DELETE FROM scanned_files")
    suspend fun clear()
}

@Dao
interface DiscoveryLogDao {
    @Query("SELECT * FROM discovery_logs ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<DiscoveryLogEntity>>

    @Query("SELECT * FROM discovery_logs ORDER BY timestamp ASC")
    suspend fun getAll(): List<DiscoveryLogEntity>

    @Insert
    suspend fun insert(log: DiscoveryLogEntity)
}

@Dao
interface TabDao {
    @Query(
        """
        SELECT t.copyId AS copyId, t.paperId AS paperId, t.position AS position,
               p.title AS title, c.displayName AS copyName, c.available AS available,
               t.pinned AS pinned
        FROM open_tabs t
        JOIN paper_copies c ON c.id = t.copyId
        JOIN papers p ON p.id = t.paperId
        ORDER BY t.position ASC
        """
    )
    fun observeTabs(): Flow<List<TabRow>>

    @Query("SELECT * FROM open_tabs WHERE copyId = :copyId")
    suspend fun getTab(copyId: Long): OpenTabEntity?

    @Query("SELECT COALESCE(MAX(position), 0) FROM open_tabs")
    suspend fun maxPosition(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(tab: OpenTabEntity)

    @Query("DELETE FROM open_tabs WHERE copyId = :copyId")
    suspend fun delete(copyId: Long)

    @Query("UPDATE open_tabs SET pinned = :pinned WHERE copyId = :copyId")
    suspend fun setPinned(copyId: Long, pinned: Boolean)

    @Query("DELETE FROM open_tabs WHERE pinned = 0")
    suspend fun deleteUnpinned(): Int

    @Query("DELETE FROM open_tabs")
    suspend fun clear()

    @Query("SELECT * FROM open_tabs ORDER BY position ASC")
    suspend fun getAll(): List<OpenTabEntity>
}

@Dao
interface ReferenceDao {
    @Query("SELECT * FROM paper_references WHERE copyId = :copyId ORDER BY orderIndex ASC")
    suspend fun getForCopy(copyId: Long): List<PaperReferenceEntity>

    @Query("SELECT * FROM paper_references WHERE copyId = :copyId ORDER BY orderIndex ASC")
    fun observeForCopy(copyId: Long): Flow<List<PaperReferenceEntity>>

    @Query("DELETE FROM paper_references WHERE copyId = :copyId")
    suspend fun deleteForCopy(copyId: Long)

    @Insert
    suspend fun insertAll(references: List<PaperReferenceEntity>)

    @Transaction
    suspend fun replaceForCopy(copyId: Long, references: List<PaperReferenceEntity>) {
        deleteForCopy(copyId)
        if (references.isNotEmpty()) insertAll(references)
    }
}

@Dao
interface ViewStateDao {
    @Query("SELECT * FROM copy_view_states WHERE copyId = :copyId")
    suspend fun get(copyId: Long): CopyViewStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: CopyViewStateEntity)

    @Query("DELETE FROM copy_view_states WHERE copyId = :copyId")
    suspend fun delete(copyId: Long)
}
