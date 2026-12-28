package me.rerere.rikkahub.data.db

import android.app.Application
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import me.rerere.rikkahub.data.db.migrations.Migration_43_44
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class Migration43To44Test {
    @Test
    fun roomValidatesMigratedSchemaAndPreservesManagedFiles() {
        val context = RuntimeEnvironment.getApplication()
        val name = "migration-${UUID.randomUUID()}.db"
        val path = "schemas/me.rerere.rikkahub.data.db.AppDatabase/43.json"
        val schema = listOf(File(path), File("app", path)).first { it.isFile }
        val entities = JSONObject(schema.readText()).getJSONObject("database").getJSONArray("entities")
        val callback = object : SupportSQLiteOpenHelper.Callback(43) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val table = entity.getString("tableName")
                    fun create(definition: JSONObject) {
                        db.execSQL(definition.getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                    create(entity)
                    val indices = entity.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) create(indices.getJSONObject(j))
                }
                db.execSQL("""INSERT INTO managed_files VALUES
                    (42, 'upload', 'upload/a.png', 'a.png', 'image/png', 123, 1, 2)""")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Unexpected")
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build()
        try {
            FrameworkSQLiteOpenHelperFactory().create(config).use {
                assertEquals(43, it.writableDatabase.version)
            }
            assertTrue(Migration_43_44 in APP_DATABASE_MIGRATIONS)
            val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .allowMainThreadQueries().addMigrations(Migration_43_44).build()
            try {
                val db = room.openHelper.writableDatabase
                assertEquals(44, db.version)
                db.query("SELECT relative_path, size_bytes FROM managed_files WHERE id = 42").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("upload/a.png", it.getString(0))
                    assertEquals(123L, it.getLong(1))
                }
                val indices = buildSet {
                    for (table in listOf("image_hub_items", "image_hub_provenance")) {
                        db.query("PRAGMA index_list($table)").use {
                            while (it.moveToNext()) {
                                val index = it.getString(1)
                                if (!index.startsWith("index_")) continue
                                assertEquals(if (index.endsWith("idempotency_key")) 1 else 0, it.getInt(2))
                                add(index)
                            }
                        }
                    }
                }
                assertEquals(
                    setOf(
                        "index_image_hub_items_owner_scope_created_at_id",
                        "index_image_hub_items_source_ref",
                        "index_image_hub_items_managed_file_id",
                        "index_image_hub_items_producer_id",
                        "index_image_hub_items_idempotency_key",
                        "index_image_hub_provenance_producer_plugin_id",
                        "index_image_hub_provenance_created_at",
                    ), indices,
                )
            } finally {
                room.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
