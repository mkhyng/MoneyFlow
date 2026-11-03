package com.example.moneyflow
import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @Test fun versionOnePreservesHistory() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="migration-test.db"
        context.deleteDatabase(name)
        val file=context.getDatabasePath(name); file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file,null).use { db ->
            db.execSQL("CREATE TABLE categories (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, emoji TEXT NOT NULL, income INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE transactions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, categoryId INTEGER NOT NULL, amountCents INTEGER NOT NULL, date TEXT NOT NULL, note TEXT NOT NULL, FOREIGN KEY(categoryId) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            db.execSQL("CREATE INDEX index_transactions_categoryId ON transactions(categoryId)")
            db.execSQL("INSERT INTO categories VALUES(1,'Продукты','🛒',0)")
            db.execSQL("INSERT INTO transactions VALUES(1,1,12500,'2026-11-01','Сохранить')")
            db.version=1
        }
        val room=Room.databaseBuilder(context,FinanceDb::class.java,name).addMigrations(MIGRATION_1_2).build()
        try {
            assertEquals("Продукты",room.dao().categories().first().single().name)
            assertEquals(0xFF788CFF,room.dao().categories().first().single().color)
            assertEquals(12500L,room.dao().transactions().first().single().amountCents)
            room.dao().updateCategory(1,"Погашение долга","💳",0xFF47C5AE)
            assertEquals(1L,room.dao().transactions().first().single().categoryId)
        } finally {room.close();context.deleteDatabase(name)}
    }
}
