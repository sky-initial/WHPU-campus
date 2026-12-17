package com.zzupocket.app.ui.schedule

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import com.zzupocket.app.data.whpu.WhpuExam
import com.zzupocket.app.data.whpu.WhpuExamAgenda
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExamBlockDetailSheet(
    exam: WhpuExam,
    onDismiss: () -> Unit,
    onDeleteManual: ((WhpuExam) -> Unit)? = null,
) {
    var confirmDelete by remember(exam) { mutableStateOf(false) }
    val parsed = remember(exam.timeText) { WhpuExamAgenda.parseTime(exam.timeText) }
    val statusText = parsed?.status(Instant.now())

    if (confirmDelete && exam.isManual && onDeleteManual != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除手动考试？") },
            text = { Text("将移除手动添加的「${exam.courseName}」，同时取消对应的考前提醒与免打扰调度。") },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteManual(exam)
                    },
                ) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = exam.courseName,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (exam.isManual) "手动考试" else "考试",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.error.copy(alpha = 0.6f),
                            RoundedCornerShape(4.dp),
                        )
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
                if (statusText != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            exam.timeText?.takeIf { it.isNotBlank() }?.let { ExamInfoRow("考试时间", it) }
            exam.location?.takeIf { it.isNotBlank() }?.let { ExamInfoRow("考场地点", it) }
            exam.campus?.takeIf { it.isNotBlank() }?.let { ExamInfoRow("校区", it) }
            exam.examName?.takeIf { it.isNotBlank() && it != "手动添加" }?.let { ExamInfoRow("考试名称", it) }
            exam.mode?.takeIf { it.isNotBlank() }?.let { ExamInfoRow("考试方式", it) }
            exam.remark?.takeIf { it.isNotBlank() }?.let { ExamInfoRow("备注", it) }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "本场考试已自动接入「上课免打扰与提醒」：开启后会在考前自动显示倒计时/灵动岛提醒，并在考试期间自动开启免打扰。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }

            if (exam.isManual && onDeleteManual != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("删除手动考试", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamInfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(76.dp),
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}
