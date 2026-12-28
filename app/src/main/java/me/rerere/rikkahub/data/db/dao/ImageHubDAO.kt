package me.rerere.rikkahub.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import me.rerere.rikkahub.data.db.entity.ImageHubItemEntity
import me.rerere.rikkahub.data.db.entity.ImageHubProvenanceEntity

@Dao
interface ImageHubDAO {
    @Insert
    suspend fun insertItem(item: ImageHubItemEntity)

    @Update
    suspend fun updateItem(item: ImageHubItemEntity)

    @Query("SELECT * FROM image_hub_items WHERE id = :id")
    suspend fun getItemById(id: String): ImageHubItemEntity?

    @Query("SELECT * FROM image_hub_items WHERE idempotency_key = :idempotencyKey")
    suspend fun getItemByIdempotencyKey(idempotencyKey: String): ImageHubItemEntity?

    @Query("""SELECT * FROM image_hub_items WHERE source_ref = :sourceRef AND state = 'active'
        ORDER BY created_at DESC, id DESC LIMIT 1""")
    suspend fun findActiveBySourceRef(sourceRef: String): ImageHubItemEntity?

    @Query("""SELECT * FROM image_hub_items WHERE owner_scope = 'shared' AND state != 'removed'
        ORDER BY created_at DESC, id DESC""")
    fun observeSharedItems(): Flow<List<ImageHubItemEntity>>

    @Query("""SELECT * FROM image_hub_items WHERE owner_scope = :ownerScope AND state != 'removed'
        AND (:beforeCreatedAt IS NULL OR created_at < :beforeCreatedAt
            OR (created_at = :beforeCreatedAt AND id < :beforeId))
        AND (:sourceType IS NULL OR source_type = :sourceType)
        AND (:storageMode IS NULL OR storage_mode = :storageMode)
        AND (:producerId IS NULL OR producer_id = :producerId)
        ORDER BY created_at DESC, id DESC LIMIT :limit""")
    suspend fun listPage(
        ownerScope: String,
        limit: Int,
        beforeCreatedAt: Long? = null,
        beforeId: String? = null,
        sourceType: String? = null,
        storageMode: String? = null,
        producerId: String? = null,
    ): List<ImageHubItemEntity>

    @Query("SELECT * FROM image_hub_items WHERE producer_id = :producerId")
    suspend fun listByProducer(producerId: String): List<ImageHubItemEntity>

    @Query("""SELECT COUNT(*) FROM image_hub_items WHERE managed_file_id = :managedFileId
        AND storage_mode = 'ref' AND state = 'active'""")
    suspend fun countActiveRefsByManagedFileId(managedFileId: Long): Int

    @Query("""SELECT COUNT(*) FROM image_hub_items WHERE managed_file_id IN (:ids)
        AND storage_mode = 'ref' AND state = 'active'""")
    suspend fun countActiveRefsByManagedFileIds(ids: List<Long>): Int

    @Query("""UPDATE image_hub_items
        SET managed_file_id = :targetManagedFileId, source_ref = :targetSourceRef, updated_at = :updatedAt
        WHERE managed_file_id = :sourceManagedFileId AND storage_mode = 'ref' AND source_type = 'upload'""")
    suspend fun remapUploadRefs(
        sourceManagedFileId: Long,
        targetManagedFileId: Long,
        targetSourceRef: String,
        updatedAt: Long,
    ): Int

    @Query("DELETE FROM image_hub_items WHERE id = :id")
    suspend fun deleteItemById(id: String): Int

    @Query("""SELECT managed_file_id FROM image_hub_items WHERE storage_mode = 'copy'
        AND state != 'removed' AND managed_file_id IS NOT NULL""")
    suspend fun listCopyManagedFileIds(): List<Long>

    @Upsert
    suspend fun upsertProvenance(provenance: ImageHubProvenanceEntity)

    @Query("SELECT * FROM image_hub_provenance WHERE file_name = :fileName")
    suspend fun getProvenance(fileName: String): ImageHubProvenanceEntity?

    @Query("SELECT * FROM image_hub_provenance")
    suspend fun getAllProvenance(): List<ImageHubProvenanceEntity>

    @Query("SELECT * FROM image_hub_provenance ORDER BY created_at DESC")
    fun observeAllProvenance(): Flow<List<ImageHubProvenanceEntity>>
}
