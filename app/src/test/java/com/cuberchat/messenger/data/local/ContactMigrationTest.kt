package com.cuberchat.messenger.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Updating the app must keep existing contacts (version 1 -> 2 adds about and photo). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ContactMigrationTest {

    @Test
    fun `version 1 data survives the update`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.openOrCreateDatabase(NAME, Context.MODE_PRIVATE, null).use { old ->
            versionOneSchema().forEach(old::execSQL)
            old.execSQL("INSERT INTO contacts (uid, email, displayName, publicKey, verified) VALUES ('u1', 'a@b.co', 'Rina', 'key', 1)")
            old.version = 1
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, NAME).allowMainThreadQueries().build()
        try {
            val contact = checkNotNull(db.contactDao().get("u1"))
            assertEquals(ContactEntity("u1", "a@b.co", "Rina", "key", verified = true), contact)
            assertNull(contact.photo)
            db.contactDao().updateProfile("u1", "a@b.co", "Rina K", "Hello", "photo")
            assertEquals("Hello", db.contactDao().get("u1")?.about)
        } finally {
            db.close()
        }
    }

    private fun versionOneSchema(): List<String> {
        val schema = File("schemas/com.cuberchat.messenger.data.local.AppDatabase/1.json").readText()
        return Json.parseToJsonElement(schema).jsonObject.getValue("database").jsonObject.getValue("entities").jsonArray
            .flatMap { element ->
                val entity = element.jsonObject
                val table = entity.getValue("tableName").jsonPrimitive.content
                val indices = entity["indices"]?.jsonArray.orEmpty()
                (listOf(entity) + indices.map { it.jsonObject })
                    .map { it.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table) }
            }
    }

    private companion object {
        const val NAME = "migration-test.db"
    }
}
