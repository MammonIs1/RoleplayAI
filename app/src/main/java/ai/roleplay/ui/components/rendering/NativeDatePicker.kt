package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ChoiceState
import ai.roleplay.domain.rendering.DateDomain
import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.isTrueAttr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Locale

@Composable
internal fun DateField(field: Element, fieldKey: String, events: BlockEvents, revision: Long, enabled: Boolean) {
    val domain = field.original.dateDomain ?: return // 非法声明已在展开时保留整块原文
    val state = domain.current(events.scope, fieldKey)
    val value = (state as? ChoiceState.Selected)?.value as? String
    val title = staticText(field.attrs["id"]) ?: "日期"
    val required = field.original.flag("required")
    var open by remember(events, fieldKey, field, revision, enabled) { mutableStateOf<BlockEvents.DateDialog?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title + if (required) "（必选）" else "", style = MaterialTheme.typography.labelLarge)
        OutlinedButton(
            onClick = { if (open == null) open = events.openDate(fieldKey, field, revision) },
            enabled = enabled,
            shape = if (isTrueAttr(field.attrs["pill"])) RoundedCornerShape(50) else RoundedCornerShape(8.dp),
            modifier = if (isTrueAttr(field.attrs["block"])) Modifier.fillMaxWidth() else Modifier,
        ) {
            Text(value ?: staticText(field.attrs["placeholder"]) ?: "选择日期", Modifier.weight(1f, fill = false))
            Icon(Icons.Filled.DateRange, contentDescription = "日历")
        }
        if ("min" in field.attrs || "max" in field.attrs) {
            Text("可选：${domain.min} 至 ${domain.max}", style = MaterialTheme.typography.bodySmall)
        }
        if (state == ChoiceState.Invalid) {
            Text("原日期无效，请重新选择。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
    val dialog = open ?: return
    key(dialog) {
        DisposableEffect(dialog) { onDispose { events.dismissDate(dialog) } }
        CalendarDialog(domain, state, events, dialog) {
            events.dismissDate(dialog)
            if (open === dialog) open = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
internal fun DateDomain.calendarState(state: ChoiceState, today: LocalDate, locale: Locale): DatePickerState =
    DatePickerState(
        locale = locale,
        initialSelectedDateMillis = selectedUtc(state),
        initialDisplayedMonthMillis = displayAnchorUtc(state, today),
        yearRange = years,
        selectableDates = object : SelectableDates {
            override fun isSelectableYear(year: Int) = year in years
            override fun isSelectableDate(utcTimeMillis: Long) = acceptsUtc(utcTimeMillis)
        },
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarDialog(
    domain: DateDomain,
    state: ChoiceState,
    events: BlockEvents,
    dialog: BlockEvents.DateDialog,
    close: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    // 选日只改本次弹层草稿，不使用 rememberSaveable，不能将上次未确认的日期恢复到新弹层。
    val picker = remember(dialog, locale) { domain.calendarState(state, LocalDate.now(), locale) }
    DatePickerDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton(
                enabled = picker.selectedDateMillis?.let(domain::acceptsUtc) == true,
                onClick = {
                    picker.selectedDateMillis?.let { events.confirmDate(dialog, it) }
                    close()
                },
            ) { Text("确定") }
        },
        dismissButton = {
            Row {
                if (domain.canClear(state)) {
                    TextButton(onClick = { events.clearDate(dialog); close() }) { Text("清空") }
                }
                TextButton(onClick = close) { Text("取消") }
            }
        },
    ) {
        DatePicker(state = picker, showModeToggle = false)
    }
}
