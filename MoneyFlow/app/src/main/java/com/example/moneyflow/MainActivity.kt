package com.example.moneyflow

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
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
data class Category(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val emoji: String, val income: Boolean, @ColumnInfo(defaultValue = "4286090495") val color: Long = 0xFF788CFF)
@Entity(tableName = "transactions", foreignKeys = [ForeignKey(entity = Category::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.RESTRICT)], indices = [Index("categoryId")])
data class Transaction(@PrimaryKey(autoGenerate = true) val id: Long = 0, val categoryId: Long, val amountCents: Long, val date: String, val note: String = "")
@Dao interface FinanceDao {
    @Query("SELECT * FROM categories ORDER BY income, name") fun categories(): Flow<List<Category>>
    @Query("SELECT * FROM transactions ORDER BY date DESC, id DESC") fun transactions(): Flow<List<Transaction>>
    @Insert suspend fun addCategory(category: Category)
    @Insert suspend fun addTransaction(transaction: Transaction)
    @Update suspend fun updateTransaction(transaction: Transaction): Int
    @Query("DELETE FROM transactions WHERE id = :id") suspend fun deleteTransaction(id: Long)
    @Query("SELECT COUNT(*) FROM categories") suspend fun countCategories(): Int
    @Query("UPDATE categories SET name = :name, emoji = :emoji, color = :color WHERE id = :id") suspend fun updateCategory(id: Long, name: String, emoji: String, color: Long)
    @Query("DELETE FROM categories WHERE id = :id") suspend fun deleteCategory(id: Long)
    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :id") suspend fun categoryUsage(id: Long): Int
}
@Database(entities = [Category::class, Transaction::class], version = 2, exportSchema = false)
abstract class FinanceDb : RoomDatabase() { abstract fun dao(): FinanceDao }

val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE categories ADD COLUMN color INTEGER NOT NULL DEFAULT 4286090495")
    }
}

private val ink = Color(0xFF17233A)
private val night = Color(0xFF000000)
private val nightSurface = Color(0xFF17181D)
private val blue = Color(0xFF496FB5)
private val pale = Color(0xFFF5F7FC)
private val green = Color(0xFF15976C)
private val red = Color(0xFFE45465)
private fun money(cents: Long, currency: String): String = String.format(Locale.US, "%,.2f %s", cents / 100.0, currency)

internal data class HomeTotals(val balance: Long, val earned: Long, val spent: Long)

internal fun homeTotals(entries: List<Transaction>, categories: Map<Long, Category>, today: LocalDate): HomeTotals {
    val cutoff = today.toString()
    val monthStart = today.withDayOfMonth(1).toString()
    var balance = 0L
    var earned = 0L
    var spent = 0L
    for (entry in entries) {
        if (entry.date > cutoff) continue
        val category = categories[entry.categoryId] ?: continue
        balance += if (category.income) entry.amountCents else -entry.amountCents
        if (entry.date >= monthStart) {
            if (category.income) earned += entry.amountCents else spent += entry.amountCents
        }
    }
    return HomeTotals(balance, earned, spent)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = Room.databaseBuilder(applicationContext, FinanceDb::class.java, "moneyflow.db").addMigrations(MIGRATION_1_2).build()
        setContent { FinanceApp(db.dao()) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun FinanceApp(dao: FinanceDao) {
    val scope = rememberCoroutineScope()
    val categories by dao.categories().collectAsState(initial = emptyList())
    val transactions by dao.transactions().collectAsState(initial = emptyList())
    var page by rememberSaveable { mutableStateOf(0) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var income by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("moneyflow_preferences", android.content.Context.MODE_PRIVATE) }
    var storedColors by remember { mutableStateOf(prefs.getString("saved_category_colors", "").orEmpty()
        .split(",").mapNotNull(::parseHex)) }
    val savedColors = (storedColors + categories.map { it.color }).distinct().filterNot { it in standardColors }
    fun retainColors(chosen: Long) {
        val updated = (listOf(chosen) + savedColors).distinct().filterNot { it in standardColors }
        storedColors = updated
        prefs.edit().putString("saved_category_colors", updated.joinToString(",") { formatHex(it) }).apply()
    }
    var currency by remember { mutableStateOf(prefs.getString("currency", "TJS") ?: "TJS") }
    val systemDark = isSystemInDarkTheme()
    var themeMode by remember { mutableStateOf(prefs.getString("theme", if(prefs.contains("dark")) { if(prefs.getBoolean("dark",true)) "dark" else "light" } else "system") ?: "system") }
    val darkMode = when(themeMode) { "dark" -> true; "light" -> false; else -> systemDark }
    var editingTransaction by rememberSaveable(stateSaver=listSaver<Transaction?,Any>(
        save={ tx -> if(tx==null) emptyList() else listOf(tx.id,tx.categoryId,tx.amountCents,tx.date,tx.note) },
        restore={ values -> if(values.isEmpty()) null else Transaction(values[0] as Long,values[1] as Long,values[2] as Long,values[3] as String,values[4] as String) }
    )) { mutableStateOf<Transaction?>(null) }
    var savingTransaction by remember { mutableStateOf(false) }
    var transactionError by remember { mutableStateOf<String?>(null) }
    val editTransaction: (Transaction) -> Unit = { editingTransaction=it; income=categories.firstOrNull { c -> c.id==it.categoryId }?.income ?: false; transactionError=null; dialog="transaction" }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var deleteCategoryError by remember { mutableStateOf(false) }
    var currencyMenu by remember { mutableStateOf(false) }
    var month by rememberSaveable { mutableStateOf(LocalDate.now().toString().take(7)) }
    LaunchedEffect(Unit) {
        if (dao.countCategories() == 0) {
            listOf("🛒" to "Продукты", "🚕" to "Транспорт", "🏠" to "Жильё", "🍔" to "Кафе", "💊" to "Здоровье", "🎮" to "Развлечения", "👕" to "Одежда", "📱" to "Связь", "📚" to "Образование", "🎁" to "Подарки", "📦" to "Другое").forEach { (e,n) -> dao.addCategory(Category(name=n,emoji=e,income=false)) }
            listOf("💼" to "Зарплата", "💻" to "Подработка", "📈" to "Инвестиции", "🎁" to "Подарки", "💰" to "Другое").forEach { (e,n) -> dao.addCategory(Category(name=n,emoji=e,income=true)) }
        }
    }
    val today = LocalDate.now()
    val categoryMap = categories.associateBy { it.id }
    val totals = homeTotals(transactions, categoryMap, today)
    val surface = if (darkMode) nightSurface else Color.White
    val background = if (darkMode) night else pale
    val foreground = if (darkMode) Color(0xFFF2F4FC) else ink
    val scheme = if (darkMode) darkColorScheme(primary=Color(0xFF9AABFF), background=background, surface=surface, onSurface=foreground) else lightColorScheme(primary=blue, background=background, surface=surface, onSurface=foreground)
    MaterialTheme(colorScheme = scheme, shapes=Shapes(medium=RoundedCornerShape(18.dp), large=RoundedCornerShape(26.dp))) {
        Scaffold(containerColor=background, topBar = { TopAppBar(title={ Row(verticalAlignment=Alignment.CenterVertically) { FlowLogo(Modifier.size(36.dp)); Spacer(Modifier.width(10.dp)); Column { Text("MoneyFlow", fontWeight=FontWeight.ExtraBold, color=foreground); Text("Финансы под контролем",fontSize=11.sp,color=MaterialTheme.colorScheme.onSurfaceVariant) } } }, actions={ IconButton(onClick={themeMode=when(themeMode){"system"->"dark";"dark"->"light";else->"system"};prefs.edit().putString("theme",themeMode).apply()}) { Icon(if(darkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,contentDescription="Тема: $themeMode. Сменить тему") }; Box { TextButton(onClick={currencyMenu=true}) { Text("$currency ▾") }; DropdownMenu(expanded=currencyMenu,onDismissRequest={currencyMenu=false}) { listOf("TJS","USD","RUB","EUR").forEach { c -> DropdownMenuItem(text={Text(c)},onClick={currency=c;prefs.edit().putString("currency",c).apply();currencyMenu=false}) } } } }, colors=TopAppBarDefaults.topAppBarColors(containerColor=background)) }, bottomBar = {
            NavigationBar(containerColor=surface) {
                listOf("Главная","История","Категории","Аналитика").forEachIndexed { index, label -> NavigationBarItem(selected=page==index,onClick={page=index},icon={Icon(listOf(Icons.Rounded.Home,Icons.Rounded.ReceiptLong,Icons.Rounded.Category,Icons.Rounded.BarChart)[index],contentDescription=label)},label={Text(label, fontSize=10.sp)}) }
            }
        }, floatingActionButton={ FloatingActionButton(onClick={editingTransaction=null;transactionError=null;income=false;dialog="transaction"},containerColor=if(darkMode) Color(0xFF9AABFF) else blue,contentColor=if(darkMode) night else Color.White,shape=RoundedCornerShape(20.dp)) { Icon(Icons.Rounded.Add,contentDescription="Добавить операцию") } }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal=18.dp)) {
                when(page) {
                    0 -> {
                        TransactionList(transactions,categoryMap,currency,surface,onEdit=editTransaction,onDelete={ id -> scope.launch { dao.deleteTransaction(id) } }, header={
                        Spacer(Modifier.height(10.dp))
                        Card(colors=CardDefaults.cardColors(containerColor=blue),shape=RoundedCornerShape(24.dp),modifier=Modifier.fillMaxWidth()) { Column(Modifier.padding(22.dp)) { Text("Общий баланс",color=Color.White.copy(alpha=.8f)); Spacer(Modifier.height(8.dp)); Text(money(totals.balance,currency),fontSize=29.sp,fontWeight=FontWeight.Bold,color=Color.White); Spacer(Modifier.height(20.dp)); Row(horizontalArrangement=Arrangement.SpaceBetween,modifier=Modifier.fillMaxWidth()) { Column { Text("Доходы за месяц",color=Color.White.copy(alpha=.8f)); Text(money(totals.earned,currency),color=Color.White,fontWeight=FontWeight.Bold) }; Column { Text("Расходы за месяц",color=Color.White.copy(alpha=.8f)); Text(money(totals.spent,currency),color=Color.White,fontWeight=FontWeight.Bold) } } } }
                        Spacer(Modifier.height(16.dp)); Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { Button(onClick={editingTransaction=null;transactionError=null;income=false;dialog="transaction"},modifier=Modifier.weight(1f)) {Text("− Расход")}; Button(onClick={editingTransaction=null;transactionError=null;income=true;dialog="transaction"},modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=green)) {Text("+ Доход")} }
                        Spacer(Modifier.height(22.dp)); Text("Журнал операций",fontWeight=FontWeight.Bold,fontSize=19.sp,color=foreground)
                        })
                    }
                    1 -> { Text("История операций",fontWeight=FontWeight.Bold,fontSize=22.sp); Spacer(Modifier.height(12.dp)); TransactionList(transactions,categoryMap,currency,surface,onEdit=editTransaction,onDelete={ id -> scope.launch { dao.deleteTransaction(id) } }) }
                    2 -> { Row(verticalAlignment=Alignment.CenterVertically) { Text("Мои категории",fontSize=22.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f)); TextButton(onClick={dialog="category"}) {Text("+ Создать")} }; LazyColumn(contentPadding=PaddingValues(bottom=96.dp)) { listOf(false,true).forEach { kind -> item { Text(if(kind) "Доходы" else "Расходы",fontWeight=FontWeight.Bold,color=foreground,modifier=Modifier.padding(top=14.dp,bottom=8.dp)) }; items(categories.filter{it.income==kind},key={"category-${it.id}"}) { cat -> Card(modifier=Modifier.fillMaxWidth().padding(vertical=4.dp).clickable { editingCategory=cat;dialog="editCategory" },colors=CardDefaults.cardColors(containerColor=surface),shape=RoundedCornerShape(18.dp)) { Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically) { CategoryAvatar(cat.emoji,cat.color);Spacer(Modifier.width(14.dp));Text(cat.name,modifier=Modifier.weight(1f));Icon(Icons.Rounded.ChevronRight,contentDescription="Редактировать",tint=MaterialTheme.colorScheme.onSurfaceVariant)} } } } } }
                    3 -> AnalyticsScreen(transactions, categories, month, currency, onMonth={month=it},onEdit=editTransaction,onDelete={ id -> scope.launch { dao.deleteTransaction(id) } })

                }
            }
        }
        if(dialog=="category") CategoryDialog(savedColors,onDismiss={dialog=""},onSave={name,emoji,kind,color -> scope.launch {dao.addCategory(Category(name=name,emoji=emoji,income=kind,color=color));retainColors(color)};dialog=""})
        if(dialog=="editCategory" && editingCategory!=null) { val cat=editingCategory!!; EditCategoryDialog(cat,savedColors,onDismiss={dialog=""},onSave={name,emoji,color -> scope.launch {dao.updateCategory(cat.id,name,emoji,color);retainColors(color)};dialog=""},onDelete={scope.launch {if(dao.categoryUsage(cat.id)==0) dao.deleteCategory(cat.id) else deleteCategoryError=true};dialog=""}) }
        if(deleteCategoryError) AlertDialog(onDismissRequest={deleteCategoryError=false},title={Text("Категория используется")},text={Text("Сначала удалите операции этой категории. Так вы не потеряете историю финансов.")},confirmButton={TextButton(onClick={deleteCategoryError=false}) {Text("Понятно")}})
        if(dialog=="transaction") TransactionDialog(categories,income,editingTransaction,savingTransaction,transactionError,
            onDismiss={if(!savingTransaction) dialog=""},onSave={cat,amount,date,note ->
                savingTransaction=true; transactionError=null
                scope.launch {
                    try {
                        val original=editingTransaction
                        val updated=Transaction(id=original?.id ?: 0,categoryId=cat,amountCents=amount,date=date,note=note)
                        if(original==null) dao.addTransaction(updated)
                        else check(dao.updateTransaction(updated)==1) { "Запись не найдена" }
                        dialog=""; editingTransaction=null
                    } catch(e: Exception) {
                        if(e is kotlinx.coroutines.CancellationException) throw e
                        transactionError="Не удалось сохранить запись. Попробуй ещё раз."
                    } finally { savingTransaction=false }
                }
            })
    }
}

@Composable fun CategoryDialog(savedColors:List<Long>,onDismiss:()->Unit,onSave:(String,String,Boolean,Long)->Unit) {
    CategoryEditor(null,savedColors,onDismiss,onSave)
}

@Composable internal fun CategoryAvatar(emoji: String, color:Long = 0xFF788CFF) {
    Box(Modifier.size(46.dp).background(Color(color).copy(alpha=0.18f),RoundedCornerShape(15.dp)),contentAlignment=Alignment.Center) {Text(emoji,fontSize=25.sp)}
}

@Composable private fun EditCategoryDialog(category:Category,savedColors:List<Long>,onDismiss:()->Unit,onSave:(String,String,Long)->Unit,onDelete:()->Unit) {
    CategoryEditor(category,savedColors,onDismiss,{n,e,_,c -> onSave(n,e,c)})
}

@Composable private fun CategoryEditor(category:Category?,savedColors:List<Long>,onDismiss:()->Unit,onSave:(String,String,Boolean,Long)->Unit) {
    var name by remember { mutableStateOf(category?.name ?: "") }
    var emoji by remember { mutableStateOf(category?.emoji ?: "💳") }
    var income by rememberSaveable { mutableStateOf(category?.income ?: false) }
    var color by rememberSaveable { mutableLongStateOf(category?.color ?: 0xFF788CFF) }
    var hex by rememberSaveable { mutableStateOf(formatHex(color)) }
    val parsed = parseHex(hex)
    fun selectColor(value: Long) {
        color = value
        hex = formatHex(value)
    }
    AlertDialog(onDismissRequest=onDismiss,title={Text(if(category==null) "Новая категория" else "Редактировать категорию")},text={
        Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            CategoryAvatar(emoji,color)
            if(category==null) Row { FilterChip(!income,{income=false},label={Text("Расход")}); Spacer(Modifier.width(8.dp)); FilterChip(income,{income=true},label={Text("Доход")}) }
            else Text(if(income) "Категория доходов" else "Категория расходов")
            OutlinedTextField(name,{name=it.take(60)},label={Text("Название")},placeholder={Text("Погашение долга")},singleLine=true)
            IconPicker(emoji) {emoji=it}
            Text("Цвет",style=MaterialTheme.typography.labelMedium)
            ColorSwatches(standardColors, color, ::selectColor)
            if (savedColors.isNotEmpty()) {
                Text("Мои цвета", style = MaterialTheme.typography.titleSmall)
                ColorSwatches(savedColors, color, ::selectColor)
            }
            CustomColorPicker(color, hex, parsed != null, onHexChange = { draft ->
                hex = draft
                parseHex(draft)?.let { color = it }
            }, onChange = ::selectColor)
        }
    },confirmButton={TextButton(enabled=name.isNotBlank() && parsed != null,onClick={onSave(name.trim(),emoji,income,requireNotNull(parsed))}){Text("Сохранить")}},dismissButton={TextButton(onClick=onDismiss){Text("Отмена")}})
}

private val standardColors = listOf(0xFF788CFF,0xFF47C5AE,0xFFFFB45E,0xFFF07E98,0xFFB68AEB,0xFF65B6EE,0xFFD2B967,0xFF92B870)

@Composable private fun ColorSwatches(values: List<Long>, selected: Long, onSelect: (Long) -> Unit) {
    values.chunked(4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { value ->
                Surface(onClick = { onSelect(value) }, color = Color(value), shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(48.dp).semantics { contentDescription = formatHex(value) }) {
                    Box(contentAlignment = Alignment.Center) {
                        if (selected == value) Icon(Icons.Rounded.Check, "Выбранный цвет")
                    }
                }
            }
        }
    }
}

private fun formatHex(color: Long) = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)
private val hexPattern = Regex("#?[0-9A-Fa-f]{6}")
internal fun parseHex(input: String): Long? {
    val code = input.trim()
    if (!hexPattern.matches(code)) return null
    return 0xFF000000L or code.removePrefix("#").toLong(16)
}

@Composable private fun CustomColorPicker(color: Long, hex: String, valid: Boolean, onHexChange: (String) -> Unit, onChange: (Long) -> Unit) {
    Text("Свой цвет", style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = Color(color), shape = RoundedCornerShape(12.dp), modifier = Modifier.size(44.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {}
        Spacer(Modifier.width(12.dp))
        OutlinedTextField(value = hex, onValueChange = onHexChange, singleLine = true,
            label = { Text("HEX-код") }, placeholder = { Text("#33AACC") },
            isError = !valid, supportingText = { if (!valid) Text("Введи 6 символов: 0–9 или A–F") })
    }
    listOf("Красный" to 16, "Зелёный" to 8, "Синий" to 0).forEach { (label, shift) ->
        val channel = (color shr shift) and 255L
        Column {
            Text("$label · $channel", style = MaterialTheme.typography.labelMedium)
            Slider(value = channel.toFloat(), valueRange = 0f..255f,
                modifier = Modifier.semantics { contentDescription = label },
                onValueChange = { value ->
                    val component = Math.round(value).toLong() shl shift
                    onChange((color and (255L shl shift).inv()) or component)
                })
        }
    }
}

@Composable private fun IconPicker(selected:String,onSelect:(String)->Unit) {
    val icons=listOf("🛒","🍔","☕","🚕","🚗","🏠","💡","💊","🎮","🎬","👕","📱","📚","🎁","💼","💻","📈","💰","✈️","🐾","💳","✨")
    Column { Text("Выберите значок",style=MaterialTheme.typography.labelMedium);
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            items(icons) { e -> FilterChip(selected=e==selected,onClick={onSelect(e)},label={Text(e,fontSize=20.sp)}) }
        }
    }
}
