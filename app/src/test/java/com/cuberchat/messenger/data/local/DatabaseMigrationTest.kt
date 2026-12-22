package com.cuberchat.messenger.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Updating the app must keep the chats that are already on the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DatabaseMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** Builds a database exactly as an older version of the app left it. */
    private fun createVersion(version: Int, name: String) {
        val schema = Json.parseToJsonElement(File("schemas/${AppDatabase::class.java.name}/$version.json").readText())
            .jsonObject.getValue("database").jsonObject
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
                val table = entity.text("tableName")
                db.execSQL(entity.text("createSql").replace("\${TABLE_NAME}", table))
                entity["indices"]?.jsonArray?.forEach { db.execSQL(it.jsonObject.text("createSql").replace("\${TABLE_NAME}", table)) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL("INSERT INTO conversations (id, peerId, timerSeconds) VALUES ('c', 'peer', 0)")
            db.execSQL(
                "INSERT INTO messages (id, conversationId, senderId, outgoing, kind, text, sentAt, status, expiresAt, expiresInSeconds) " +
                    "VALUES ('m', 'c', 'peer', 0, 'TEXT', 'kept', 1, 'READ', NULL, 0)",
            )
            db.version = version
        }
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    @Test
    fun `chats survive an update from every earlier version`() = runTest {
        for (version in 1..2) {
            createVersion(version, "v$version.db")
            val db = Room.databaseBuilder(context, AppDatabase::class.java, "v$version.db").allowMainThreadQueries().build()
            assertEquals("kept", db.messageDao().get("m", now = 5)?.text)
            db.messageDao().insertAttachment(AttachmentEntity("m", byteArrayOf(9)))
            assertArrayEquals(byteArrayOf(9), db.messageDao().attachment("m", now = 5))
            db.close()
        }
    }
}
