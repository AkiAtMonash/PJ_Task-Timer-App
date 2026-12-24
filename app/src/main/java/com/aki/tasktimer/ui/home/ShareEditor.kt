package com.aki.tasktimer.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.TaskTimerApp
import com.aki.tasktimer.domain.PaymentItem
import com.aki.tasktimer.domain.Allocation
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareEditor(p: PaymentItem, dismiss: () -> Unit) {
    val repo = (LocalContext.current.applicationContext as TaskTimerApp).container.paymentSummaryRepository
    val scope = rememberCoroutineScope()
    var category by rememberSaveable(p.id) { mutableStateOf(p.category) }
    var special by rememberSaveable(p.id) { mutableStateOf(p.amount == 0) }
    var input by rememberSaveable(p.id) { mutableStateOf(p.own.toString()) }
    var prepared by rememberSaveable(p.id) { mutableStateOf(if (p.funds > 0) p.funds.toString() else "") }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val own = input.toIntOrNull()?.takeIf { it in 1..p.original }
    val funds = prepared.ifBlank { "0" }.toIntOrNull()?.takeIf { it in 0..(own ?: 0) }
    val valid = own != null && (!special || funds != null)
    val mint = Color(0xFFA6EED6)
    ModalBottomSheet(
        onDismissRequest = { if (!saving) dismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !saving }),
        containerColor = Color(0xFF202121), contentColor = Color.White,
    ) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.merchant, Modifier.weight(1f), fontSize = 20.sp)
                TextButton(onClick = dismiss, enabled = !saving) { Text("キャンセル", color = mint) }
            }
            Text("${p.time}　決済額　${yen(p.original)}")
            if (p.category != "送金") {
                Text("カテゴリ")
                ExpenseCategories.chunked(3).forEach { names ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        names.forEach { name ->
                            val selected = category == name
                            Row(Modifier.weight(1f).background(if (selected) Color(0xFF263933) else Color(0xFF2D2E2E), RoundedCornerShape(12.dp))
                                .selectable(selected, enabled = !saving) { category = name }.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                                Box(Modifier.size(8.dp).background(categoryColor(name), RoundedCornerShape(50)))
                                Text(name, fontSize = 13.sp)
                                if (selected) Text("✓", color = mint)
                            }
                        }
                    }
                }
            }
            MoneyField("自分の負担額", input, !saving) { input = it }
            listOf("日常の支出", "特別な支出").forEachIndexed { i, title ->
                val selected = special == (i == 1)
                Row(Modifier.fillMaxWidth().background(if (selected) Color(0xFF263933) else Color(0xFF2D2E2E), RoundedCornerShape(14.dp))
                    .selectable(selected, enabled = !saving) { special = i == 1 }.padding(15.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RadioButton(selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = mint))
                    Text(title)
                }
            }
            if (special) {
                MoneyField("用意していたお金", prepared, !saving) { prepared = it }
                if (own != null && funds != null) Text("あとで小銭で賄う額　${yen(own - funds)}", color = mint)
            }
            if (!valid) Text(if (own == null) "負担額は1円〜${yen(p.original)}で入力" else "用意した金額は負担額まで")
            if (failed) Text("保存を確認できません。通信と明細を確認してください。", color = Color(0xFFFF8A6B))
            Button({
                if (own != null && valid && !saving) {
                    saving = true
                    scope.launch {
                        failed = !repo.saveShare(p, own, if (special) funds else null, category)
                        saving = false
                        if (!failed) dismiss()
                    }
                }
            }, Modifier.fillMaxWidth().height(52.dp), enabled = own != null && valid && !saving,
                colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color.Black)) {
                Text(if (saving) "保存中…" else "保存")
            }
        }
    }
}

@Composable
private fun MoneyField(label: String, value: String, enabled: Boolean, change: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 10 && it.all(Char::isDigit)) change(it) },
        Modifier.fillMaxWidth(), enabled = enabled, singleLine = true, label = { Text(label) },
        prefix = { Text("¥") }, placeholder = { Text("0") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AllocationButton(plan: Allocation) {
    if (plan.items.isEmpty()) return
    var open by rememberSaveable(plan.month) { mutableStateOf(false) }
    TextButton(onClick = { open = true }) {
        Text(if (plan.ready) "${plan.month} の小銭を振り分ける ›" else "月末の振り分けを見る ›")
    }
    if (!open) return
    val repo = (LocalContext.current.applicationContext as TaskTimerApp).container.paymentSummaryRepository
    val scope = rememberCoroutineScope()
    var values by remember(plan) { mutableStateOf(List(plan.items.size) { 0 }) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val left = plan.cash - values.sum()
    ModalBottomSheet(onDismissRequest = { if (!saving) open = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !saving })) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${plan.month}　小銭の振り分け", fontSize = 20.sp)
            if (!plan.ready) Text("今日までの見込みです。翌月に確定できます。")
            Text("使える小銭　${yen(plan.cash)}")
            plan.items.forEachIndexed { i, item ->
                val limit = minOf(left + values[i], item.due)
                Text("${item.date}　${item.merchant}")
                Text("今回 ${yen(values[i])}　残り ${yen(item.due - values[i])}")
                Slider(values[i].toFloat(), { v ->
                    values = values.toMutableList().also { it[i] = v.toInt().coerceIn(0, limit) }
                }, enabled = !saving && limit > 0, valueRange = 0f..maxOf(1,limit).toFloat())
            }
            Text("支払いに充てる　${yen(plan.cash - left)}")
            Text("貯金に回す　${yen(left)}")
            if (failed) Text("保存を確認できません。明細を開き直してください。")
            if (plan.ready) Button(onClick = {
                saving = true
                scope.launch {
                    failed = !repo.allocate(plan, values)
                    saving = false
                    if (!failed) open = false
                }
            }, enabled = !saving) { Text("この配分で確定する") }
            TextButton(onClick = { open = false }, enabled = !saving) { Text("閉じる") }
        }
    }
}
