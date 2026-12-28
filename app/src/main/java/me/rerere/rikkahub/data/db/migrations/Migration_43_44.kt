package me.rerere.rikkahub.data.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val Migration_43_44 = object : Migration(43, 44) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS image_hub_items (
                id TEXT NOT NULL PRIMARY KEY,
                owner_scope TEXT NOT NULL,
                source_type TEXT NOT NULL,
                producer_id TEXT NOT NULL,
                source_ref TEXT NOT NULL,
                source_revision TEXT NOT NULL,
                storage_mode TEXT NOT NULL,
                managed_file_id INTEGER,
                display_name TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                width INTEGER NOT NULL,
                height INTEGER NOT NULL,
                byte_size INTEGER NOT NULL,
                digest TEXT NOT NULL,
                idempotency_key TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                state TEXT NOT NULL
            )"""
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_image_hub_items_owner_scope_created_at_id " +
                "ON image_hub_items(owner_scope, created_at, id)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_image_hub_items_source_ref " +
                "ON image_hub_items(source_ref)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_image_hub_items_managed_file_id " +
                "ON image_hub_items(managed_file_id)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_image_hub_items_producer_id " +
                "ON image_hub_items(producer_id)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_image_hub_items_idempotency_key " +
                "ON image_hub_items(idempotency_key)"
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS image_hub_provenance (
                file_name TEXT NOT NULL PRIMARY KEY,
                producer_plugin_id TEXT NOT NULL,
                tool_name TEXT NOT NULL,
                asset_key TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                width INTEGER NOT NULL,
                height INTEGER NOT NULL,
                byte_size INTEGER NOT NULL,
                digest TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )"""
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_image_hub_provenance_producer_plugin_id " +
                "ON image_hub_provenance(producer_plugin_id)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_image_hub_provenance_created_at " +
                "ON image_hub_provenance(created_at)"
        )
    }
}
