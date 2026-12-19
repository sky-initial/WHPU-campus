package com.zzupocket.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zzupocket.app.data.whpu.WhpuTerm

@Composable
fun WhpuTermSelector(term: WhpuTerm, enabled: Boolean, onSelect: (WhpuTerm) -> Unit) {
    var choosingYear by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { choosingYear = true },
            enabled = enabled,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "${term.year}—${term.year + 1} 学年",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "选择学年",
                modifier = Modifier.size(20.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = term.code == "3",
                onClick = { onSelect(term.copy(code = "3")) },
                label = { Text("第一学期") },
                enabled = enabled,
            )
            FilterChip(
                selected = term.code == "12",
                onClick = { onSelect(term.copy(code = "12")) },
                label = { Text("第二学期") },
                enabled = enabled,
            )
        }
    }
    if (choosingYear) {
        val years = remember { (2199 downTo 2000).toList() }
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (2199 - term.year - 1).coerceAtLeast(0))
        AlertDialog(
            onDismissRequest = { choosingYear = false },
            title = { Text("选择学年") },
            text = {
                LazyColumn(state = listState, modifier = Modifier.heightIn(max = 360.dp)) {
                    items(years, key = { it }) { year ->
                        TextButton(
                            onClick = { onSelect(term.copy(year = year)); choosingYear = false },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = enabled,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "$year—${year + 1} 学年",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (year == term.year) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (year == term.year) {
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "已选",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingYear = false }) { Text("取消") } },
        )
    }
}
