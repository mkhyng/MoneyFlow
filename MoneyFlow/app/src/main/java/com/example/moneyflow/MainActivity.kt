package com.example.moneyflow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Entity(tableName = "categories")
data class Category(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val emoji: String, val income: Boolean)
@Entity(tableName = "transactions", foreignKeys = [ForeignKey(entity = Category::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.RESTRICT)], indices = [Index("categoryId")])
data class Transaction(@PrimaryKey(autoGenerate = true) val id: Long = 0, val categoryId: Long, val amountCents: Long, val date: String, val note: String = "")
@Dao interface FinanceDao {
    @Query("SELECT * FROM categories ORDER BY income, name") fun categories(): Flow<List<Category>>
    @Query("SELECT * FROM transactions ORDER BY date DESC, id DESC") fun transactions(): Flow<List<Transaction>>
    @Insert suspend fun addCategory(category: Category)
    @Insert suspend fun addTransaction(transaction: Transaction)
    @Query("DELETE FROM transactions WHERE id = :id") suspend fun deleteTransaction(id: Long)
    @Query("SELECT COUNT(*) FROM categories") suspend fun countCategories(): Int
    @Query("UPDATE categories SET name = :name, emoji = :emoji WHERE id = :id") suspend fun updateCategory(id: Long, name: String, emoji: String)
    @Query("DELETE FROM categories WHERE id = :id") suspend fun deleteCategory(id: Long)
    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :id") suspend fun categoryUsage(id: Long): Int
}
@Database(entities = [Category::class, Transaction::class], version = 1, exportSchema = false)
abstract class FinanceDb : RoomDatabase() { abstract fun dao(): FinanceDao }

private val ink = Color(0xFF17233A)
private val night = Color(0xFF080A0F)
private val nightSurface = Color(0xFF171B24)
private val blue = Color(0xFF496FB5)
private val pale = Color(0xFFF5F7FC)
private val green = Color(0xFF15976C)
private val red = Color(0xFFE45465)
private fun money(cents: Long, currency: String): String = String.format(Locale.US, "%,.2f %s", cents / 100.0, currency)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = Room.databaseBuilder(applicationContext, FinanceDb::class.java, "moneyflow.db").build()
        setContent { FinanceApp(db.dao()) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun FinanceApp(dao: FinanceDao) {
    val scope = rememberCoroutineScope()
    val categories by dao.categories().collectAsState(initial = emptyList())
    val transactions by dao.transactions().collectAsState(initial = emptyList())
    var page by remember { mutableStateOf(0) }
    var dialog by remember { mutableStateOf("") }
    var income by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("moneyflow_preferences", android.content.Context.MODE_PRIVATE) }
    var currency by remember { mutableStateOf(prefs.getString("currency", "TJS") ?: "TJS") }
    var darkMode by remember { mutableStateOf(prefs.getBoolean("dark", true)) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var deleteCategoryError by remember { mutableStateOf(false) }
    var currencyMenu by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf(LocalDate.now().toString().take(7)) }
    LaunchedEffect(Unit) {
        if (dao.countCategories() == 0) {
            listOf("🛒" to "Продукты", "🚕" to "Транспорт", "🏠" to "Жильё", "🍔" to "Кафе", "💊" to "Здоровье", "🎮" to "Развлечения", "👕" to "Одежда", "📱" to "Связь", "📚" to "Образование", "🎁" to "Подарки", "📦" to "Другое").forEach { (e,n) -> dao.addCategory(Category(name=n,emoji=e,income=false)) }
            listOf("💼" to "Зарплата", "💻" to "Подработка", "📈" to "Инвестиции", "🎁" to "Подарки", "💰" to "Другое").forEach { (e,n) -> dao.addCategory(Category(name=n,emoji=e,income=true)) }
        }
    }
    val current = transactions.filter { it.date.startsWith(month) }
    val categoryMap = categories.associateBy { it.id }
    val earned = current.filter { categoryMap[it.categoryId]?.income == true }.sumOf { it.amountCents }
    val spent = current.filter { categoryMap[it.categoryId]?.income == false }.sumOf { it.amountCents }
    val surface = if (darkMode) nightSurface else Color.White
    val background = if (darkMode) night else pale
    val foreground = if (darkMode) Color(0xFFF2F4FC) else ink
    val scheme = if (darkMode) darkColorScheme(primary=Color(0xFF9AABFF), background=background, surface=surface, onSurface=foreground) else lightColorScheme(primary=blue, background=background, surface=surface, onSurface=foreground)
    MaterialTheme(colorScheme = scheme, shapes=Shapes(medium=RoundedCornerShape(18.dp), large=RoundedCornerShape(26.dp))) {
        Scaffold(containerColor=background, topBar = { TopAppBar(title={ Column { Text("MoneyFlow", fontWeight=FontWeight.ExtraBold, color=foreground); Text("Финансы под контролем",fontSize=11.sp,color=MaterialTheme.colorScheme.onSurfaceVariant) } }, actions={ IconButton(onClick={darkMode=!darkMode;prefs.edit().putBoolean("dark",darkMode).apply()}) { Icon(if(darkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,contentDescription="Сменить тему") }; Box { TextButton(onClick={currencyMenu=true}) { Text("$currency ▾") }; DropdownMenu(expanded=currencyMenu,onDismissRequest={currencyMenu=false}) { listOf("TJS","USD","RUB","EUR").forEach { c -> DropdownMenuItem(text={Text(c)},onClick={currency=c;prefs.edit().putString("currency",c).apply();currencyMenu=false}) } } } }, colors=TopAppBarDefaults.topAppBarColors(containerColor=background)) }, bottomBar = {
            NavigationBar(containerColor=surface) {
                listOf("Главная","История","Категории","Аналитика").forEachIndexed { index, label -> NavigationBarItem(selected=page==index,onClick={page=index},icon={Icon(listOf(Icons.Rounded.Home,Icons.Rounded.ReceiptLong,Icons.Rounded.Category,Icons.Rounded.BarChart)[index],contentDescription=label)},label={Text(label, fontSize=10.sp)}) }
            }
        }, floatingActionButton={ FloatingActionButton(onClick={income=false;dialog="transaction"},containerColor=if(darkMode) Color(0xFF9AABFF) else blue,contentColor=if(darkMode) night else Color.White,shape=RoundedCornerShape(20.dp)) { Icon(Icons.Rounded.Add,contentDescription="Добавить операцию") } }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal=18.dp)) {
                when(page) {
                    0 -> {
                        Spacer(Modifier.height(10.dp))
                        Card(colors=CardDefaults.cardColors(containerColor=blue),shape=RoundedCornerShape(24.dp),modifier=Modifier.fillMaxWidth()) { Column(Modifier.padding(22.dp)) { Text("Баланс за $month",color=Color.White.copy(alpha=.8f)); Spacer(Modifier.height(8.dp)); Text(money(earned-spent,currency),fontSize=29.sp,fontWeight=FontWeight.Bold,color=Color.White); Spacer(Modifier.height(20.dp)); Row(horizontalArrangement=Arrangement.SpaceBetween,modifier=Modifier.fillMaxWidth()) { Column { Text("↗ Доходы",color=Color.White.copy(alpha=.8f)); Text(money(earned,currency),color=Color.White,fontWeight=FontWeight.Bold) }; Column { Text("↘ Расходы",color=Color.White.copy(alpha=.8f)); Text(money(spent,currency),color=Color.White,fontWeight=FontWeight.Bold) } } } }
                        Spacer(Modifier.height(16.dp)); Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { Button(onClick={income=false;dialog="transaction"},modifier=Modifier.weight(1f)) {Text("− Расход")}; Button(onClick={income=true;dialog="transaction"},modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=green)) {Text("+ Доход")} }
                        Spacer(Modifier.height(22.dp)); Text("Последние операции",fontWeight=FontWeight.Bold,fontSize=19.sp,color=foreground)
                        TransactionList(transactions.take(8),categoryMap,currency,surface) { scope.launch { dao.deleteTransaction(it) } }
                    }
                    1 -> { Text("История операций",fontWeight=FontWeight.Bold,fontSize=22.sp); Spacer(Modifier.height(12.dp)); TransactionList(transactions,categoryMap,currency,surface) { scope.launch { dao.deleteTransaction(it) } } }
                    2 -> { Row(verticalAlignment=Alignment.CenterVertically) { Text("Мои категории",fontSize=22.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f)); TextButton(onClick={dialog="category"}) {Text("+ Создать")} }; LazyColumn(contentPadding=PaddingValues(bottom=96.dp)) { listOf(false,true).forEach { kind -> item { Text(if(kind) "Доходы" else "Расходы",fontWeight=FontWeight.Bold,color=foreground,modifier=Modifier.padding(top=14.dp,bottom=8.dp)) }; items(categories.filter{it.income==kind},key={"category-${it.id}"}) { cat -> Card(modifier=Modifier.fillMaxWidth().padding(vertical=4.dp).clickable { editingCategory=cat;dialog="editCategory" },colors=CardDefaults.cardColors(containerColor=surface),shape=RoundedCornerShape(18.dp)) { Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically) { CategoryAvatar(cat.emoji);Spacer(Modifier.width(14.dp));Text(cat.name,modifier=Modifier.weight(1f));Icon(Icons.Rounded.ChevronRight,contentDescription="Редактировать",tint=MaterialTheme.colorScheme.onSurfaceVariant)} } } } } }
                    3 -> { Text("Аналитика за месяц",fontSize=22.sp,fontWeight=FontWeight.Bold); Spacer(Modifier.height(10.dp)); Row(verticalAlignment=Alignment.CenterVertically) { TextButton(onClick={month=LocalDate.parse("$month-01").minusMonths(1).toString().take(7)}) {Text("◀")}; Text(month,modifier=Modifier.weight(1f),textAlign=TextAlign.Center); TextButton(onClick={month=LocalDate.parse("$month-01").plusMonths(1).toString().take(7)}) {Text("▶")} }; Text("Доходы: ${money(earned,currency)}",color=green);Text("Расходы: ${money(spent,currency)}",color=red); Spacer(Modifier.height(16.dp)); val grouped = current.groupBy { it.categoryId }.map { (id,tx) -> id to tx.sumOf{it.amountCents} }.sortedByDescending { it.second }; Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom=100.dp)) { grouped.forEach { (id,total) -> val cat=categoryMap[id]; if(cat!=null) { val max=if(cat.income) earned else spent; Column(Modifier.padding(vertical=8.dp)) {Row { Text("${cat.emoji} ${cat.name}",modifier=Modifier.weight(1f));Text(money(total,currency)) };Spacer(Modifier.height(5.dp)); LinearProgressIndicator(progress={if(max>0) total.toFloat()/max else 0f},modifier=Modifier.fillMaxWidth(),color=if(cat.income) green else blue) } } } } }
                }
            }
        }
        if(dialog=="category") CategoryDialog(onDismiss={dialog=""},onSave={name,emoji,kind -> scope.launch {dao.addCategory(Category(name=name,emoji=emoji,income=kind))};dialog=""})
        if(dialog=="editCategory" && editingCategory!=null) { val cat=editingCategory!!; EditCategoryDialog(cat,onDismiss={dialog=""},onSave={name,emoji -> scope.launch {dao.updateCategory(cat.id,name,emoji)};dialog=""},onDelete={scope.launch {if(dao.categoryUsage(cat.id)==0) dao.deleteCategory(cat.id) else deleteCategoryError=true};dialog=""}) }
        if(deleteCategoryError) AlertDialog(onDismissRequest={deleteCategoryError=false},title={Text("Категория используется")},text={Text("Сначала удалите операции этой категории. Так вы не потеряете историю финансов.")},confirmButton={TextButton(onClick={deleteCategoryError=false}) {Text("Понятно")}})
        if(dialog=="transaction") TransactionDialog(categories,income,onDismiss={dialog=""},onSave={cat,amount,date,note -> scope.launch {dao.addTransaction(Transaction(categoryId=cat,amountCents=amount,date=date,note=note))};dialog=""})
    }
}

@Composable fun TransactionList(transactions: List<Transaction>, categories: Map<Long,Category>, currency:String, surface:Color, onDelete:(Long)->Unit) {
    if(transactions.isEmpty()) { Text("Пока нет операций",color=Color.Gray,modifier=Modifier.padding(24.dp)) }
    LazyColumn(contentPadding=PaddingValues(bottom=90.dp)) { items(transactions,key={it.id}) { tx -> val cat=categories[tx.categoryId]; Card(modifier=Modifier.fillMaxWidth().padding(vertical=4.dp),colors=CardDefaults.cardColors(containerColor=surface),shape=RoundedCornerShape(18.dp)) { Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically) { CategoryAvatar(cat?.emoji ?: "💳"); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(cat?.name ?: "Категория",fontWeight=FontWeight.SemiBold);Text("${tx.date}${if(tx.note.isNotBlank()) " · ${tx.note}" else ""}",fontSize=12.sp,color=Color.Gray,maxLines=1) }; Text("${if(cat?.income==true) "+" else "−"}${money(tx.amountCents,currency)}",color=if(cat?.income==true) green else red,fontWeight=FontWeight.Bold); IconButton(onClick={onDelete(tx.id)}) {Icon(Icons.Rounded.DeleteOutline,contentDescription="Удалить операцию",tint=MaterialTheme.colorScheme.onSurfaceVariant)} } } } }
}

@Composable fun CategoryDialog(onDismiss:()->Unit,onSave:(String,String,Boolean)->Unit) {
    var name by remember {mutableStateOf("")}; var emoji by remember {mutableStateOf("✨")};var income by remember {mutableStateOf(false)}
    AlertDialog(onDismissRequest=onDismiss,title={Text("Новая категория")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) { OutlinedTextField(value=name,onValueChange={name=it},label={Text("Название")},singleLine=true); OutlinedTextField(value=emoji,onValueChange={emoji=it},label={Text("Иконка (эмодзи)")},singleLine=true); IconPicker(emoji) { emoji=it };Row(verticalAlignment=Alignment.CenterVertically) {Text("Категория дохода");Switch(checked=income,onCheckedChange={income=it})} }},confirmButton={TextButton(enabled=name.isNotBlank()&&emoji.isNotBlank(),onClick={onSave(name.trim(),emoji.trim(),income)}) {Text("Сохранить")}},dismissButton={TextButton(onClick=onDismiss){Text("Отмена")}})
}

@Composable fun TransactionDialog(categories:List<Category>,initialIncome:Boolean,onDismiss:()->Unit,onSave:(Long,Long,String,String)->Unit) {
    var income by remember {mutableStateOf(initialIncome)};var amount by remember {mutableStateOf("")};var note by remember {mutableStateOf("")};var date by remember {mutableStateOf(LocalDate.now().toString())};var selected by remember {mutableLongStateOf(-1L)}
    val options=categories.filter{it.income==income};val chosen=options.firstOrNull{it.id==selected} ?: options.firstOrNull();val cents=amount.replace(',','.').toBigDecimalOrNull()?.let { if(it.signum()>0 && it.scale()<=2) runCatching{it.movePointRight(2).longValueExact()}.getOrNull() else null }
    AlertDialog(onDismissRequest=onDismiss,title={Text("Добавить операцию")},text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row { FilterChip(selected=!income,onClick={income=false;selected=-1},label={Text("Расход")});Spacer(Modifier.width(10.dp));FilterChip(selected=income,onClick={income=true;selected=-1},label={Text("Доход")}) }
        OutlinedTextField(value=amount,onValueChange={amount=it},label={Text("Сумма")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
        Text("Категория",fontWeight=FontWeight.Medium)
        options.forEach { cat -> Row(Modifier.fillMaxWidth().clickable {selected=cat.id}.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {RadioButton(selected=chosen?.id==cat.id,onClick={selected=cat.id});Text("${cat.emoji} ${cat.name}")} }
        OutlinedTextField(value=date,onValueChange={date=it},label={Text("Дата (ГГГГ-ММ-ДД)")},singleLine=true)
        OutlinedTextField(value=note,onValueChange={note=it},label={Text("Комментарий")})
    }},confirmButton={TextButton(enabled=cents!=null && chosen!=null && runCatching{LocalDate.parse(date)}.isSuccess,onClick={onSave(chosen!!.id,cents!!,date,note.trim())}){Text("Добавить")}},dismissButton={TextButton(onClick=onDismiss){Text("Отмена")}})
}

@Composable private fun CategoryAvatar(emoji: String) {
    Box(Modifier.size(46.dp).background(MaterialTheme.colorScheme.primary.copy(alpha=0.10f),RoundedCornerShape(15.dp)),contentAlignment=Alignment.Center) {Text(emoji,fontSize=25.sp)}
}

@Composable private fun EditCategoryDialog(category:Category,onDismiss:()->Unit,onSave:(String,String)->Unit,onDelete:()->Unit) {
    var name by remember(category.id) {mutableStateOf(category.name)}
    var emoji by remember(category.id) {mutableStateOf(category.emoji)}
    var confirmDelete by remember(category.id) {mutableStateOf(false)}
    AlertDialog(onDismissRequest=onDismiss,title={Text(if(confirmDelete) "Удалить категорию?" else "Редактировать категорию")},text={
        if(confirmDelete) Text("Удаление возможно только если в категории нет операций.") else Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(value=name,onValueChange={name=it},label={Text("Название")},singleLine=true)
            OutlinedTextField(value=emoji,onValueChange={emoji=it},label={Text("Иконка")},singleLine=true)
            IconPicker(emoji) { emoji=it }
            TextButton(onClick={confirmDelete=true}) {Icon(Icons.Rounded.DeleteOutline,null);Text("Удалить категорию")}
        }
    },confirmButton={TextButton(enabled=confirmDelete || (name.isNotBlank()&&emoji.isNotBlank()),onClick={if(confirmDelete) onDelete() else onSave(name.trim(),emoji.trim())}) {Text(if(confirmDelete) "Удалить" else "Сохранить")}},dismissButton={TextButton(onClick={if(confirmDelete) {confirmDelete=false} else onDismiss()}) {Text("Отмена")}})
}

@Composable private fun IconPicker(selected:String,onSelect:(String)->Unit) {
    val icons=listOf("🛒","🍔","☕","🚕","🚗","🏠","💡","💊","🎮","🎬","👕","📱","📚","🎁","💼","💻","📈","💰","✈️","🐾","💳","✨")
    Column { Text("Выберите значок",style=MaterialTheme.typography.labelMedium);
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            items(icons) { e -> FilterChip(selected=e==selected,onClick={onSelect(e)},label={Text(e,fontSize=20.sp)}) }
        }
    }
}
