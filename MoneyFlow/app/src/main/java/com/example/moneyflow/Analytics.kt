package com.example.moneyflow

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable fun FlowLogo(modifier:Modifier=Modifier) {
    Canvas(modifier.semantics { contentDescription="Логотип MoneyFlow: два потока образуют букву M" }) {
        val w=size.width; val h=size.height
        drawRoundRect(Color(0xFF788CFF),cornerRadius=androidx.compose.ui.geometry.CornerRadius(w*.28f))
        val path=Path().apply {moveTo(w*.22f,h*.69f);lineTo(w*.22f,h*.34f);quadraticBezierTo(w*.22f,h*.22f,w*.33f,h*.34f);lineTo(w*.5f,h*.53f);lineTo(w*.69f,h*.3f);lineTo(w*.78f,h*.3f);lineTo(w*.78f,h*.67f)}
        drawPath(path,Color(0xFF111525),style=Stroke(w*.085f,cap=StrokeCap.Round))
        drawLine(Color(0xFFBBFFE8),Offset(w*.5f,h*.72f),Offset(w*.65f,h*.55f),w*.065f,StrokeCap.Round)
    }
}

internal data class CategoryTotal(val category:Category,val cents:Long)
internal fun categoryTotals(transactions:List<Transaction>,categories:List<Category>,month:String,income:Boolean):List<CategoryTotal> {
    val totals=transactions.filter {it.date.startsWith(month)}.groupBy {it.categoryId}.mapValues {(_,values)->values.sumOf {it.amountCents}}
    return categories.filter {it.income==income}.map {CategoryTotal(it,totals[it.id] ?: 0)}.filter {it.cents>0}.sortedByDescending {it.cents}
}
private fun amount(cents:Long,currency:String)=String.format(Locale("ru"),"%,.2f %s",cents/100.0,currency)

@Composable fun AnalyticsScreen(transactions:List<Transaction>,categories:List<Category>,month:String,currency:String,onMonth:(String)->Unit,onEdit:(Transaction)->Unit,onDelete:(Long)->Unit) {
    var income by rememberSaveable {mutableStateOf(false)}
    var detailId by rememberSaveable(month,income) {mutableStateOf<Long?>(null)}
    val detail=categories.firstOrNull {it.id==detailId}
    if(detail!=null) {
        BackHandler {detailId=null}
        val entries=categoryTransactions(transactions,detail.id,month)
        TransactionList(entries,categories.associateBy {it.id},currency,MaterialTheme.colorScheme.surface,
            onEdit=onEdit,onDelete=onDelete,header={
                Row(verticalAlignment=Alignment.CenterVertically) {
                    IconButton(onClick={detailId=null}) {Icon(Icons.AutoMirrored.Rounded.ArrowBack,"Назад к аналитике")}
                    Text("${detail.emoji} ${detail.name}",style=MaterialTheme.typography.headlineSmall)
                }
                Card(Modifier.fillMaxWidth().padding(vertical=12.dp),shape=RoundedCornerShape(26.dp)) {
                    Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text(YearMonth.parse(month).format(DateTimeFormatter.ofPattern("LLLL yyyy",Locale("ru"))))
                        Text(if(detail.income) "Доходы по категории" else "Расходы по категории")
                        Text(amount(entries.sumOf {it.amountCents},currency),style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                        Text("Операций: ${entries.size}")
                        Text("Нажми на запись, чтобы изменить её",style=MaterialTheme.typography.bodySmall)
                    }
                }
            })
        return
    }
    val selected=YearMonth.parse(month)
    val totals=remember(transactions,categories,month,income) {categoryTotals(transactions,categories,month,income)}
    val total=totals.sumOf {it.cents}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom=104.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Text("Твои финансы\nв деталях",fontSize=32.sp,lineHeight=38.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=24.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            TextButton({onMonth(selected.minusMonths(1).toString())}){Text("‹",fontSize=28.sp)}
            Text(selected.format(DateTimeFormatter.ofPattern("LLLL yyyy",Locale("ru"))),Modifier.weight(1f),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            TextButton({onMonth(selected.plusMonths(1).toString())}){Text("›",fontSize=28.sp)}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {FilterChip(!income,{income=false},label={Text("Расходы")});FilterChip(income,{income=true},label={Text("Доходы")})}
        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(28.dp)) {
            Column(Modifier.padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Box(Modifier.fillMaxWidth().height(230.dp),contentAlignment=Alignment.Center) {
                    val emptyColor=MaterialTheme.colorScheme.surfaceVariant
                    Canvas(Modifier.size(220.dp).semantics {contentDescription=if(total==0L) "Нет операций за выбранный месяц" else "Диаграмма по категориям. Всего ${amount(total,currency)}"}) {
                        val inset=18.dp.toPx(); val diameter=size.width-2*inset
                        if(total==0L) drawArc(emptyColor,0f,360f,false,Offset(inset,inset),Size(diameter,diameter),style=Stroke(24.dp.toPx()))
                        var start=-90f
                        totals.forEach {item -> val sweep=item.cents.toFloat()/total*360f
                            drawArc(Color(item.category.color),start,sweep,false,Offset(inset,inset),Size(diameter,diameter),style=Stroke(24.dp.toPx()))
                            start+=sweep
                        }
                    }
                    Column(horizontalAlignment=Alignment.CenterHorizontally) {Text(if(income) "Доходы" else "Расходы",style=MaterialTheme.typography.labelLarge);Text(amount(total,currency),fontSize=20.sp,fontWeight=FontWeight.Bold)}
                }
                if(totals.isEmpty()) Text("Добавь первую операцию — здесь появится диаграмма.")
                totals.forEach {item -> Row(Modifier.fillMaxWidth().clickable(onClickLabel="Открыть операции категории ${item.category.name}") {detailId=item.category.id}.padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(item.category.emoji,Modifier.background(Color(item.category.color).copy(alpha=.18f),RoundedCornerShape(12.dp)).padding(10.dp))
                    Spacer(Modifier.width(12.dp));Column(Modifier.weight(1f)) {Text(item.category.name);Text("${String.format(Locale("ru"),"%.1f",item.cents.toDouble()/total*100)}%",style=MaterialTheme.typography.labelMedium)}
                    Text(amount(item.cents,currency),fontWeight=FontWeight.SemiBold)
                    Icon(Icons.Rounded.ChevronRight,null)
                }}
            }
        }
        Text("Динамика за 6 месяцев",fontSize=21.sp,fontWeight=FontWeight.Bold)
        val map=categories.associateBy {it.id}
        val activeMonths = transactions.mapTo(mutableSetOf()) { it.date.take(7) }
        val months = (0..5).map { selected.minusMonths(it.toLong()) }.filter { it.toString() in activeMonths }
        val pairs=months.map {m -> val tx=transactions.filter {it.date.startsWith(m.toString())};
            tx.filter {map[it.categoryId]?.income==true}.sumOf {it.amountCents} to tx.filter {map[it.categoryId]?.income==false}.sumOf {it.amountCents}}
        val maximum=(pairs.maxOfOrNull { maxOf(it.first,it.second) } ?: 0L).coerceAtLeast(1)
        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(28.dp)) {Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if (months.isEmpty()) Text("За эти шесть месяцев операций нет")
            else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text("● Доходы",color=Color(0xFF47C5AE));Text("● Расходы",color=Color(0xFFF07E98)) }
            months.forEachIndexed {i,m -> val (earned,spent)=pairs[i]
                Column(verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text(m.format(DateTimeFormatter.ofPattern("LLL yyyy",Locale("ru"))))
                    Text("Доходы: ${amount(earned,currency)}",style=MaterialTheme.typography.labelMedium)
                    LinearProgressIndicator(progress={earned.toFloat()/maximum},modifier=Modifier.fillMaxWidth().height(8.dp),color=Color(0xFF47C5AE))
                    Text("Расходы: ${amount(spent,currency)}",style=MaterialTheme.typography.labelMedium)
                    LinearProgressIndicator(progress={spent.toFloat()/maximum},modifier=Modifier.fillMaxWidth().height(8.dp),color=Color(0xFFF07E98))
                }
            }
        }}
    }
}
