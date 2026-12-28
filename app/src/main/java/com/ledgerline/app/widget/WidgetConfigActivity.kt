package com.ledgerline.app.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.ui.theme.LedgerlineTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Launched by the widget host when a Ledgerline widget is placed. The user
 * picks exactly one account; the choice is stored in this widget instance's
 * Glance preferences state and the widget renders only that account.
 * Cancelling (back) removes the widget, per the platform contract.
 */
@AndroidEntryPoint
class WidgetConfigActivity : ComponentActivity() {

    @Inject
    lateinit var journalRepository: JournalRepository

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // If the user backs out, the widget must not be placed.
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        setContent {
            LedgerlineTheme {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    WidgetConfigScreen(
                        onAccountChosen = { accountId -> chooseAccount(accountId) },
                        onCancel = { finish() },
                    )
                }
            }
        }
    }

    @Composable
    private fun WidgetConfigScreen(
        onAccountChosen: (Long) -> Unit,
        onCancel: () -> Unit,
    ) {
        val accounts by journalRepository.observeAccounts()
            .collectAsStateWithLifecycle(initialValue = emptyList())
        var selectedId by remember { mutableStateOf<Long?>(null) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Choose account for widget",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "The widget shows only this account — amounts are never mixed across currencies.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (accounts.isEmpty()) {
                Text(
                    text = "No accounts yet. Open Ledgerline to create one, then add the widget again.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel")
                }
                return@Column
            }

            accounts.forEach { account ->
                val selected = selectedId == account.id ||
                    (selectedId == null && account.id == accounts.first().id)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedId = account.id }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { selectedId = account.id },
                    )
                    Column {
                        Text(
                            text = account.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${account.currency} · starting balance ${account.startingBalance.toPlainString()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            Button(
                onClick = { onAccountChosen(selectedId ?: accounts.first().id) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Add widget")
            }
            Button(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }

    private fun chooseAccount(accountId: Long) {
        val glanceId = GlanceAppWidgetManager(applicationContext)
            .getGlanceIdBy(appWidgetId)
        CoroutineScope(Dispatchers.IO).launch {
            updateAppWidgetState(
                applicationContext,
                PreferencesGlanceStateDefinition,
                glanceId,
            ) { prefs: Preferences ->
                prefs.toMutablePreferences().apply {
                    this[LedgerlineWidget.ACCOUNT_ID_KEY] = accountId.toInt()
                }
            }
            LedgerlineWidget().update(applicationContext, glanceId)

            val resultValue = Intent().putExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                appWidgetId,
            )
            runOnUiThread {
                setResult(RESULT_OK, resultValue)
                finish()
            }
        }
    }
}
