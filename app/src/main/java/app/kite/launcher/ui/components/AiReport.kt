package app.kite.launcher.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import app.kite.launcher.ui.fluid.FluidAlertDialog as AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kite.launcher.BuildConfig
import app.kite.launcher.system.SystemActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private val reasons = listOf("Offensive or harmful", "Wrong or misleading", "Something else")

/**
 * Report something Fluid AI wrote, without leaving the app (Google Play's AI-generated content policy).
 * Sends the reason, your note and — for an answer — the question and answer to the developer's report
 * endpoint ([BuildConfig.AI_REPORT_URL]). Builds without an endpoint fall back to the issue tracker.
 */
@Composable
fun AiReportDialog(question: String?, answer: String?, onDismiss: () -> Unit, onReported: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf(reasons.first()) }
    var note by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        title = { Text("Report AI response") },
        text = {
            Column {
                if (answer != null) {
                    Text(
                        answer,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 4,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                reasons.forEach { r ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .selectable(selected = r == reason, role = Role.RadioButton) { reason = r },
                    ) {
                        RadioButton(selected = r == reason, onClick = null)
                        Text(r, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(500) },
                    label = { Text(if (answer == null) "What did Fluid AI say?" else "Anything to add? (optional)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Text(
                    "Only what's shown here is sent with your report.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !sending && (answer != null || note.isNotBlank()),
                onClick = {
                    sending = true
                    scope.launch {
                        val sent = sendAiReport(context, reason, note, question, answer)
                        sending = false
                        if (sent) {
                            SystemActions.toast(context, "Thanks — your report was sent")
                            onReported()
                            onDismiss()
                        } else if (BuildConfig.AI_REPORT_URL.isBlank()) {
                            onDismiss()
                            SystemActions.reportAiContent(context, question.orEmpty(), (answer ?: note))
                        } else {
                            SystemActions.toast(context, "Couldn't send — check your connection and try again")
                        }
                    }
                },
            ) { Text(if (sending) "Sending…" else "Send report") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !sending) { Text("Cancel") } },
    )
}

private suspend fun sendAiReport(context: Context, reason: String, note: String, question: String?, answer: String?): Boolean {
    val endpoint = BuildConfig.AI_REPORT_URL
    if (endpoint.isBlank()) return false
    return withContext(Dispatchers.IO) {
        runCatching {
            fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
            // A Google Form only accepts its own field IDs (entry.123...); AI_REPORT_FIELDS maps ours onto them,
            // e.g. "reason=entry.111,note=entry.222". Fields without a mapping keep their plain name.
            val fieldNames = BuildConfig.AI_REPORT_FIELDS.split(',').mapNotNull { pair ->
                pair.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() }
            }.toMap()
            val body = listOf(
                "reason" to reason,
                "note" to note,
                "question" to question.orEmpty(),
                "answer" to answer.orEmpty(),
                "version" to BuildConfig.VERSION_NAME,
            ).joinToString("&") { (k, v) -> "${enc(fieldNames[k] ?: k)}=${enc(v)}" }
            val conn = URL(endpoint).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.toByteArray()) }
            val ok = conn.responseCode in 200..399
            conn.disconnect()
            ok
        }.getOrDefault(false)
    }
}
