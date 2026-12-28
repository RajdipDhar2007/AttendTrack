package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ClassType
import com.example.data.model.Subject
import com.example.ui.theme.AttendSuccess
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Bar that marks a syllabus complete, and springs into a "done" state that can be reopened. */
@Composable
fun SyllabusBar(completedOn: String?, onComplete: () -> Unit, onResume: () -> Unit, modifier: Modifier = Modifier) {
    val done = completedOn != null
    val background by animateColorAsState(
        if (done) AttendSuccess.copy(alpha = 0.18f) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.10f),
        label = "syllabus_bg"
    )
    Box(
        modifier
            .fillMaxWidth()
            .bounceClick(pressedScale = 0.96f, onClick = if (done) onResume else onComplete)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        AnimatedContent(
            targetState = completedOn,
            transitionSpec = {
                (scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy), initialScale = 0.7f) + fadeIn()) togetherWith
                    (scaleOut() + fadeOut())
            },
            label = "syllabus_state"
        ) { since ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (since != null) Icons.Default.EmojiEvents else Icons.Default.TaskAlt,
                    contentDescription = null,
                    tint = if (since != null) AttendSuccess else MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (since != null) "Syllabus complete since ${shortDate(since)}" else "Mark syllabus complete",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (since != null) AttendSuccess else MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                if (since != null) {
                    Text(
                        "Resume",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/** [classType] is set only when the subject's lectures and labs finish separately. */
@Composable
fun SyllabusCompleteDialog(subject: Subject, classType: ClassType?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val what = when (classType) {
        ClassType.LAB -> "${subject.name} labs"
        ClassType.THEORY -> "${subject.name} lectures"
        null -> subject.name
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.EmojiEvents, null, tint = AttendSuccess, modifier = Modifier.size(40.dp)) },
        title = { Text("Syllabus complete?", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "From today, $what won't appear in your daily schedule and you won't get reminders for it. " +
                    "Your attendance so far stays as it is, and you can resume classes any time from Subjects."
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Mark complete", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not yet") } }
    )
}

private fun shortDate(iso: String): String =
    runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM")) }.getOrDefault(iso)
