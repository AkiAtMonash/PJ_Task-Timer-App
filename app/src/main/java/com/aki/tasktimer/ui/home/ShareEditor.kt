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
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareEditor(p: PaymentItem, kozeni: Int, dismiss: () -> Unit) {
    val repo = (LocalContext.current.applicationContext as TaskTimerApp).container.paymentSummaryRepository
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable(p.id) { mutableIntStateOf(when (p.amount) { p.original -> 0; 0 -> 2; else -> 1 }) }
    var input by rememberSaveable(p.id) { mutableStateOf(if (mode == 1) p.amount.toString() else "") }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val amount = when (mode) {
        0 -> p.original
        1 -> input.toIntOrNull()?.takeIf { it in 1..p.original }
        else -> 0
    }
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
            Text("小銭への反映", fontSize = 17.sp)
            listOf("全額を反映", "自分の分だけ", "予算外にする").forEachIndexed { i, title ->
                Row(Modifier.fillMaxWidth().background(if (mode == i) Color(0xFF263933) else Color(0xFF2D2E2E), RoundedCornerShape(14.dp))
                    .selectable(mode == i, enabled = !saving) { mode = i }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RadioButton(mode == i, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = mint))
                    Text(title, Modifier.weight(1f))
                    if (i == 1 && mode == 1) {
                        OutlinedTextField(input, { value ->
                            if (value.length <= 10 && value.all(Char::isDigit)) input = value
                        }, Modifier.width(138.dp), enabled = !saving, singleLine = true,
                            prefix = { Text("¥") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    } else if (i != 1) Text(yen(if (i == 0) p.original else 0))
                }
            }
            Text(if (amount == null) "1円〜${yen(p.original)}で入力" else "変更後の小銭　${yen(kozeni + p.amount - amount)}")
            if (failed) Text("保存を確認できません。通信と明細を確認してください。", color = Color(0xFFFF8A6B))
            Button({
                if (amount != null && !saving) {
                    saving = true
                    scope.launch {
                        failed = !repo.saveShare(p, amount)
                        saving = false
                        if (!failed) dismiss()
                    }
                }
            }, Modifier.fillMaxWidth().height(52.dp), enabled = amount != null && !saving,
                colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color.Black)) {
                Text(if (saving) "保存中…" else "保存")
            }
        }
    }
}
