package com.ledgerline.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TagCategory
import com.ledgerline.app.ui.components.PlaceholderScreenState
import com.ledgerline.app.ui.components.PnlValueText
import com.ledgerline.app.ui.components.SetupEditorDialog
import com.ledgerline.app.ui.components.TagCategorySection
import com.ledgerline.app.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybookScreen(
    onOpenSetup: (Long) -> Unit,
    viewModel: PlaybookViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingSetup by remember { mutableStateOf<SetupEntity?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        LargeTopAppBar(
            title = {
                Text(
                    text = "Playbook",
                    style = MaterialTheme.typography.headlineMedium,
                )
            },
            actions = {
                IconButton(onClick = { showCreateDialog = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "New setup",
                    )
                }
            },
            colors = TopAppBarDefaults.largeTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )

        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        PlaybookSectionTitle("Setups")
                    }

                    if (state.setups.isEmpty()) {
                        item {
                            PlaceholderScreenState(
                                icon = Icons.Outlined.LibraryBooks,
                                title = "No setups yet",
                                subtitle = "Tap + to define your first setup with its rules. Assign it to trades to track which play actually makes money.",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                            )
                        }
                    } else {
                        items(state.setups, key = { it.setup.id }) { summary ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenSetup(summary.setup.id) },
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = summary.setup.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = { editingSetup = summary.setup }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit ${summary.setup.name}",
                                            )
                                        }
                                    }
                                    if (summary.setup.description.isNotBlank()) {
                                        Text(
                                            text = summary.setup.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = "${summary.setup.rules.size} rule(s) · " +
                                            "${summary.closedTrades} closed / ${summary.totalTrades} total",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Win rate " + (summary.winRatePercent?.let {
                                                "${it.toPlainString()}%"
                                            } ?: "—"),
                                            style = MaterialTheme.typography.labelLarge.tabular(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "Avg R " + (summary.avgR?.let {
                                                "${it.toPlainString()}R"
                                            } ?: "—"),
                                            style = MaterialTheme.typography.labelLarge.tabular(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        PnlValueText(
                                            amount = summary.netPnl,
                                            style = MaterialTheme.typography.labelLarge,
                                            iconSize = 14.dp,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(8.dp))
                        PlaybookSectionTitle("Tag library")
                    }

                    TagCategory.entries.forEach { category ->
                        item(key = "tags-$category") {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                TagCategorySection(
                                    category = category,
                                    tags = state.tagsByCategory[category].orEmpty(),
                                    selectedTagIds = emptySet(),
                                    onToggleTag = {},
                                    onAddTag = { name -> viewModel.addTag(name, category) },
                                    onDeleteTag = { tag -> viewModel.deleteTag(tag) },
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        SetupEditorDialog(
            existing = null,
            onSave = { name, description, rules ->
                viewModel.saveSetup(null, name, description, rules)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    editingSetup?.let { setup ->
        SetupEditorDialog(
            existing = setup,
            onSave = { name, description, rules ->
                viewModel.saveSetup(setup.id, name, description, rules)
                editingSetup = null
            },
            onDismiss = { editingSetup = null },
        )
    }
}

@Composable
private fun PlaybookSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
    )
}
