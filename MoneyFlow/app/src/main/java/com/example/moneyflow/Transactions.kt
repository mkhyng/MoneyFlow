package com.example.moneyflow

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun transactionsByDay(transactions: List<Transaction>): Map<String, List<Transaction>> =
    transactions.sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.id }).groupBy { it.date }

internal fun categoryTransactions(transactions: List<Transaction>, categoryId: Long, month: String) =
    transactions.filter { it.categoryId == categoryId && it.date.startsWith("$month-") }

internal fun parseAmountCents(value: String): Long? = value.trim().replace(',', '.').toBigDecimalOrNull()?.let {
    if (it.signum() > 0 && it.scale() <= 2) runCatching { it.movePointRight(2).longValueExact() }.getOrNull() else null
}

internal fun dayTitle(value: String, today: LocalDate = LocalDate.now()): String {
    val date = runCatching { LocalDate.parse(value) }.getOrNull() ?: return value
    val full = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy · EEEE", Locale("ru")))
    return when(date) { today -> "Сегодня · $full"; today.minusDays(1) -> "Вчера · $full"; else -> full }
}

private fun formattedAmount(cents: Long, currency: String) =
    String.format(Locale("ru"), "%,.2f %s", BigDecimal.valueOf(cents, 2), currency)

@OptIn(ExperimentalFoundationApi::class)
@Composable fun TransactionList(
    transactions: List<Transaction>, categories: Map<Long, Category>, currency: String, surface: Color,
    onEdit: (Transaction) -> Unit, onDelete: (Long) -> Unit, header: @Composable () -> Unit = {}
) {
    val groups = remember(transactions) { transactionsByDay(transactions) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    LazyColumn(modifier=Modifier.fillMaxSize().testTag("journal"),contentPadding=PaddingValues(bottom=96.dp)) {
        item(key="intro") { Column { header() } }
        if (groups.isEmpty()) item(key="empty") {
            Text("Пока нет операций за этот период",Modifier.padding(vertical=28.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        groups.forEach { (day, entries) ->
            stickyHeader(key="date-$day") {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(top=18.dp,bottom=10.dp)) {
                    Text(dayTitle(day),style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
                    val earned=entries.filter { categories[it.categoryId]?.income==true }.sumOf {it.amountCents}
                    val spent=entries.filter { categories[it.categoryId]?.income==false }.sumOf {it.amountCents}
                    val summary=listOfNotNull(if(earned>0) "+${formattedAmount(earned,currency)}" else null,if(spent>0) "−${formattedAmount(spent,currency)}" else null).joinToString("  ·  ")
                    Text(summary,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(entries,key={ "transaction-${it.id}" }) { tx ->
                val cat=categories[tx.categoryId]
                Card(onClick={onEdit(tx)},modifier=Modifier.fillMaxWidth().padding(vertical=4.dp),colors=CardDefaults.cardColors(containerColor=surface),shape=RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(start=14.dp,top=14.dp,end=14.dp,bottom=6.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            CategoryAvatar(cat?.emoji ?: "💳",cat?.color ?: 0xFF788CFF)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(cat?.name ?: "Категория",fontWeight=FontWeight.SemiBold)
                                Text("${if(cat?.income==true) "+" else "−"}${formattedAmount(tx.amountCents,currency)}",fontWeight=FontWeight.Bold,color=if(cat?.income==true) Color(0xFF15976C) else MaterialTheme.colorScheme.error)
                            }
                            Icon(Icons.Rounded.Edit,"Редактировать операцию",tint=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(tx.note.ifBlank { "Без комментария" },Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                            IconButton(onClick={deleteId=tx.id}) {Icon(Icons.Rounded.DeleteOutline,"Удалить операцию",tint=MaterialTheme.colorScheme.onSurfaceVariant)}
                        }
                    }
                }
            }
        }
    }
    if(deleteId!=null) AlertDialog(onDismissRequest={deleteId=null},title={Text("Удалить запись?")},text={Text("Эта операция исчезнет из журнала и аналитики.")},confirmButton={TextButton(onClick={deleteId?.let(onDelete);deleteId=null}) {Text("Удалить")}},dismissButton={TextButton(onClick={deleteId=null}) {Text("Отмена")}})
}

@Composable fun TransactionDialog(
    categories: List<Category>, initialIncome: Boolean, initial: Transaction? = null,
    saving: Boolean = false, error: String? = null,
    onDismiss: () -> Unit, onSave: (Long, Long, String, String) -> Unit
) {
    var income by rememberSaveable(initial?.id) { mutableStateOf(initialIncome) }
    var amount by rememberSaveable(initial?.id) { mutableStateOf(initial?.let { BigDecimal.valueOf(it.amountCents,2).toPlainString() } ?: "") }
    var note by rememberSaveable(initial?.id) { mutableStateOf(initial?.note ?: "") }
    var date by rememberSaveable(initial?.id) { mutableStateOf(initial?.date ?: LocalDate.now().toString()) }
    var selected by rememberSaveable(initial?.id) { mutableLongStateOf(initial?.categoryId ?: -1L) }
    val options=categories.filter { it.income==income }
    val chosen=options.firstOrNull {it.id==selected} ?: if(selected==-1L) options.firstOrNull() else null
    val cents=parseAmountCents(amount)
    val validDate=runCatching { LocalDate.parse(date) }.getOrNull()?.toString()==date
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestCategories by rememberUpdatedState(categories)
    var scanning by remember { mutableStateOf(false) }
    var scanStatus by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraFile by rememberSaveable { mutableStateOf<String?>(null) }

    fun scan(uri: Uri, temporaryFile: File? = null) {
        scanning = true
        scanStatus = null
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) { readReceiptText(context, uri) }
                val receipt = parseReceipt(text, latestCategories)
                if (receipt.items.isEmpty() && receipt.total == null) {
                    scanStatus = "Не удалось найти позиции и итог. Сфотографируй чек целиком при хорошем освещении."
                    return@launch
                }
                receipt.total?.let { amount = BigDecimal.valueOf(it, 2).toPlainString() }
                if (receipt.items.isNotEmpty()) note = listOf(note, receipt.comment()).filter { it.isNotBlank() }.joinToString("\n")
                selected = receipt.categoryId ?: -2L
                scanStatus = buildList {
                    add("Распознано позиций: ${receipt.items.size}. Проверь чек перед сохранением.")
                    if (receipt.total == null) add("Введи итоговую сумму.")
                    if (receipt.categoryId == null) add("Выбери категорию.")
                }.joinToString(" ")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                scanStatus = "Не удалось обработать фото. Попробуй другой снимок."
            } finally {
                temporaryFile?.delete()
                scanning = false
            }
        }
    }

    val pickReceipt = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { scan(it) }
    }
    val captureReceipt = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val photo = cameraFile?.let(::File)
        cameraFile = null
        if (photo != null) {
            if (captured) scan(FileProvider.getUriForFile(context, "${context.packageName}.receipts", photo), photo)
            else photo.delete()
        }
    }
    fun openCamera() {
        try {
            val folder = File(context.cacheDir, "receipts")
            check(folder.isDirectory || folder.mkdirs())
            val photo = File.createTempFile("receipt-", ".jpg", folder)
            cameraFile = photo.absolutePath
            captureReceipt.launch(FileProvider.getUriForFile(context, "${context.packageName}.receipts", photo))
        } catch (_: Exception) {
            cameraFile?.let { File(it).delete() }
            cameraFile = null
            scanStatus = "Камера недоступна. Можно выбрать фото чека."
        }
    }
    AlertDialog(onDismissRequest={if(!saving) onDismiss()},title={Text(if(initial==null) "Добавить операцию" else "Редактировать операцию")},text={
        Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row {
                FilterChip(selected=!income,onClick={income=false;selected=-1},enabled=!saving && !scanning,label={Text("Расход")})
                Spacer(Modifier.width(10.dp))
                FilterChip(selected=income,onClick={income=true;selected=-1},enabled=!saving && !scanning,label={Text("Доход")})
            }
            if (!income && initial == null) {
                OutlinedButton(onClick = ::openCamera, enabled = !saving && !scanning, modifier = Modifier.fillMaxWidth()) {
                    Text("Сканировать чек камерой")
                }
                TextButton(onClick = { pickReceipt.launch("image/*") }, enabled = !saving && !scanning) {
                    Text("Выбрать фото чека")
                }
                if (scanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                scanStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            OutlinedTextField(amount,{amount=it},modifier=Modifier.testTag("transaction-amount"),label={Text("Сумма")},enabled=!saving && !scanning,singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),isError=amount.isNotBlank()&&cents==null,supportingText={if(amount.isNotBlank()&&cents==null) Text("Укажи положительную сумму, до 2 знаков после запятой")})
            OutlinedTextField(date,{date=it},modifier=Modifier.testTag("transaction-date"),label={Text("Дата (ГГГГ-ММ-ДД)")},enabled=!saving && !scanning,singleLine=true,isError=!validDate)
            OutlinedTextField(note,{note=it},modifier=Modifier.testTag("transaction-note"),label={Text("Комментарий")},enabled=!saving && !scanning,minLines=2)
            Text("Категория",fontWeight=FontWeight.Medium)
            options.forEach { cat ->
                val active = chosen?.id == cat.id
                val colors = MaterialTheme.colorScheme
                Surface(
                    modifier = Modifier.fillMaxWidth().selectable(
                        selected = active, enabled = !saving && !scanning,
                        role = Role.Button, onClick = { selected = cat.id }
                    ),
                    shape = RoundedCornerShape(18.dp),
                    color = if (active) colors.primaryContainer else colors.surfaceVariant,
                    contentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    border = BorderStroke(1.dp, if (active) colors.primary else colors.outlineVariant)
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CategoryAvatar(cat.emoji, cat.color)
                        Spacer(Modifier.width(12.dp))
                        Text(cat.name, Modifier.weight(1f), fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                        if (active) Icon(Icons.Rounded.Check, contentDescription = null)
                    }
                }
            }
            if(options.isEmpty()) Text("Сначала добавь категорию для этого типа операций")
            if(error!=null) Text(error,color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={TextButton(enabled=!saving && !scanning&&cents!=null&&chosen!=null&&validDate,onClick={onSave(chosen!!.id,cents!!,date,note.trim())}) {Text(if(saving) "Сохраняем…" else if(initial==null) "Добавить" else "Сохранить")}},dismissButton={TextButton(enabled=!saving && !scanning,onClick=onDismiss) {Text("Отмена")}})
}
