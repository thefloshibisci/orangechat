package me.rerere.rikkahub.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "image_hub_items",
    indices = [
        Index(value = ["owner_scope", "created_at", "id"]),
        Index(value = ["source_ref"]),
        Index(value = ["managed_file_id"]),
        Index(value = ["producer_id"]),
        Index(value = ["idempotency_key"], unique = true),
    ],
)
data class ImageHubItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo("owner_scope") val ownerScope: String = "shared",
    @ColumnInfo("source_type") val sourceType: String,
    @ColumnInfo("producer_id") val producerId: String = "",
    @ColumnInfo("source_ref") val sourceRef: String,
    @ColumnInfo("source_revision") val sourceRevision: String,
    @ColumnInfo("storage_mode") val storageMode: String,
    @ColumnInfo("managed_file_id") val managedFileId: Long? = null,
    @ColumnInfo("display_name") val displayName: String,
    @ColumnInfo("mime_type") val mimeType: String,
    @ColumnInfo("width") val width: Int,
    @ColumnInfo("height") val height: Int,
    @ColumnInfo("byte_size") val byteSize: Long,
    @ColumnInfo("digest") val digest: String,
    @ColumnInfo("idempotency_key") val idempotencyKey: String? = null,
    @ColumnInfo("created_at") val createdAt: Long,
    @ColumnInfo("updated_at") val updatedAt: Long,
    @ColumnInfo("state") val state: String = "active",
)

@Entity(
    tableName = "image_hub_provenance",
    indices = [
        Index(value = ["producer_plugin_id"]),
        Index(value = ["created_at"]),
    ],
)
data class ImageHubProvenanceEntity(
    @PrimaryKey @ColumnInfo("file_name") val fileName: String,
    @ColumnInfo("producer_plugin_id") val producerPluginId: String,
    @ColumnInfo("tool_name") val toolName: String = "",
    @ColumnInfo("asset_key") val assetKey: String = "",
    @ColumnInfo("mime_type") val mimeType: String,
    @ColumnInfo("width") val width: Int,
    @ColumnInfo("height") val height: Int,
    @ColumnInfo("byte_size") val byteSize: Long,
    @ColumnInfo("digest") val digest: String,
    @ColumnInfo("created_at") val createdAt: Long,
)
