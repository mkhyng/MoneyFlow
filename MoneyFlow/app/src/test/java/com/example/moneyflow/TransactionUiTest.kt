package com.example.moneyflow

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TransactionUiTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var db: FinanceDb
    private val date=java.time.LocalDate.now().toString()
    @Before fun seed() = runBlocking {
        db=Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(),FinanceDb::class.java).build()
        db.dao().addCategory(Category(1,"Подарки","🎁",false))
        db.dao().addCategory(Category(2,"Зарплата","💼",true))
        db.dao().addTransaction(Transaction(1,1,10000,date,"Подарок маме"))
        db.dao().addTransaction(Transaction(2,2,50000,date,"Зарплата за месяц"))
    }
    @After fun close() { db.close() }
    @Test fun homeAndAnalyticsEditSameRecord() {
        compose.setContent { FinanceApp(db.dao()) }
        compose.waitForIdle()
        compose.onNodeWithTag("journal").performScrollToNode(hasText("Подарок маме"))
        compose.onNodeWithText("Подарок маме").performClick()
        compose.onNodeWithTag("transaction-amount").assertTextContains("100.00").performTextReplacement("125,50")
        compose.onNodeWithTag("transaction-note").performTextReplacement("Подарок на день рождения")
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(10000) { runBlocking { db.dao().transactions().first().single {it.id==1L}.amountCents==12550L } }
        compose.onNodeWithText("Аналитика").performClick()
        compose.onNodeWithText("Подарки").performScrollTo().performClick()
        compose.onNodeWithTag("journal").performScrollToNode(hasText("Подарок на день рождения"))
        compose.onNodeWithText("Подарок на день рождения").performClick()
        compose.onNodeWithTag("transaction-note").performTextReplacement("Изменено в аналитике")
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(10000) { runBlocking { db.dao().transactions().first().single {it.id==1L}.note=="Изменено в аналитике" } }
        val records=runBlocking { db.dao().transactions().first() }
        assertEquals(2,records.size)
        assertEquals(50000L,records.single {it.id==2L}.amountCents)
    }
    @Test fun incomeDetailsShowCommentsAndCancelDoesNotChangeRecord() {
        compose.setContent { FinanceApp(db.dao()) }
        compose.onNodeWithText("Аналитика").performClick()
        compose.onAllNodesWithText("Доходы")[0].performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Зарплата").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Зарплата").performScrollTo().performClick()
        compose.onNodeWithTag("journal").performScrollToNode(hasText("Зарплата за месяц"))
        compose.onNodeWithText("Зарплата за месяц").performClick()
        compose.onNodeWithTag("transaction-amount").performTextReplacement("900")
        compose.onNodeWithText("Отмена").performClick()
        assertEquals(50000L,runBlocking {db.dao().transactions().first().single {it.id==2L}.amountCents})
    }
}
