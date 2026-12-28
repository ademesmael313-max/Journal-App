package com.ledgerline.app.ui.components

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

/**
 * Posts the runtime notification permission (Android 13+) with an
 * explanation first — the spec requires explaining any permission before
 * asking for it. Returns a launcher trigger to call from a button.
 */
@Composable
fun rememberNotificationPermissionRequester(): () -> Unit {
    val haptics = LocalHapticFeedback.current
    var showDialog by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* result reflected by the ViewModel tick on next recomposition */ }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Allow session alerts?") },
            text = {
                Text(
                    "Ledgerline will post a notification shortly before a market " +
                        "session opens or closes — only the alerts you switch on, " +
                        "and never during your quiet hours. You can turn this off " +
                        "any time in the Session Tracker or in system settings.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    showDialog = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }) {
                    Text("Allow notifications")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Not now") }
            },
        )
    }

    return remember {
        {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            showDialog = true
        }
    }
}

/**
 * Explains exact alarms before sending the user to the system setting —
 * the spec requires an explanation before any permission ask. (Android
 * 12+ shows no system prompt for exact alarms, so this goes straight to
 * the Settings screen; the explanation comes first.)
 */
@Composable
fun rememberExactAlarmExplainer(): () -> Unit {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var showDialog by remember { mutableStateOf(false) }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Allow exact session alerts?") },
            text = {
                Text(
                    "To fire your session alerts exactly on time, Android asks " +
                        "you to allow exact alarms for Ledgerline. Without it, " +
                        "alerts still arrive, just possibly a few minutes late. " +
                        "This only opens the system settings screen — nothing " +
                        "else changes.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    showDialog = false
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:" + context.packageName)
                    }
                    runCatching { context.startActivity(intent) }
                }) {
                    Text("Open system settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Keep inexact alerts") }
            },
        )
    }

    return remember {
        {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            showDialog = true
        }
    }
}

/** Inline permission help panel used on the Session Tracker. */
@Composable
fun SessionPermissionHelp(
    notificationsGranted: Boolean,
    exactAlarmsGranted: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Alert permissions",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (notificationsGranted) {
                    "Notifications are allowed — session alerts will appear shortly before sessions open or close."
                } else {
                    "Notifications are off. Session alerts need permission to appear; without it, scheduled alerts are silently skipped."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (exactAlarmsGranted) {
                    "Exact alarms are allowed — alerts fire on time."
                } else {
                    "Exact alarms are off — alerts still arrive, just possibly a few minutes late. Granting exact alarms makes them punctual."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row {
                if (!notificationsGranted) {
                    OutlinedButton(onClick = onRequestNotifications) {
                        Text("Allow notifications")
                    }
                }
                if (!exactAlarmsGranted) {
                    OutlinedButton(onClick = onOpenExactAlarmSettings) {
                        Text("Allow exact alarms")
                    }
                }
            }
        }
    }
}
