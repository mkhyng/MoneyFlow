package com.example.moneyflow
import android.database.sqlite.SQLiteDatabase
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import androidx.room.Room
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],manifest=Config.NONE)
class DatabaseUpgradeTest {
    @Test fun versionOnePreservesHistory() = runBlocking {
        val context=RuntimeEnvironment.getApplication()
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
    @Test fun versionTwoReopensAndEditingPreservesIdentityAndOtherRecords() = runBlocking {
        val context=RuntimeEnvironment.getApplication()
        val name="update-v2.db"
        context.deleteDatabase(name)
        fun open()=Room.databaseBuilder(context,FinanceDb::class.java,name).addMigrations(MIGRATION_1_2).build()
        val original=Transaction(11,1,12345,"2026-11-02","Старый комментарий")
        val untouched=Transaction(12,2,50000,"2026-11-03","Зарплата")
        val previous=open()
        previous.dao().addCategory(Category(1,"Подарки","🎁",false))
        previous.dao().addCategory(Category(2,"Подарки","🎁",true))
        previous.dao().addTransaction(original)
        previous.dao().addTransaction(untouched)
        previous.close()
        val upgraded=open()
        try {
            assertEquals(setOf(original,untouched),upgraded.dao().transactions().first().toSet())
            val edited=original.copy(categoryId=2,amountCents=98765,date="2026-10-10",note="Изменённый комментарий")
            assertEquals(1,upgraded.dao().updateTransaction(edited))
            assertEquals(setOf(edited,untouched),upgraded.dao().transactions().first().toSet())
            assertEquals(2,upgraded.dao().countCategories())
            assertEquals(0,upgraded.dao().updateTransaction(edited.copy(id=999)))
        } finally { upgraded.close() }
        val reopened=open()
        try {
            val records=reopened.dao().transactions().first()
            assertEquals(2,records.size)
            assertEquals("Изменённый комментарий",records.single { it.id==11L }.note)
            assertEquals(untouched,records.single { it.id==12L })
        } finally { reopened.close();context.deleteDatabase(name) }
    }
}
