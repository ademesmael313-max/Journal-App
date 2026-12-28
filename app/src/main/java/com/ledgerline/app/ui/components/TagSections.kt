package com.ledgerline.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.ledgerline.app.data.local.entity.TagCategory
import com.ledgerline.app.data.local.entity.TagEntity

fun TagCategory.displayName(): String = when (this) {
    TagCategory.EMOTION -> "Emotion"
    TagCategory.MISTAKE -> "Mistake"
    TagCategory.MARKET_CONDITION -> "Market condition"
}

/**
 * One category block of the tag library: selectable chips for trade entry plus
 * a quick-add field. When [onDeleteTag] is provided (playbook management mode),
 * each chip gets a remove affordance and chips no longer toggle selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagCategorySection(
    category: TagCategory,
    tags: List<TagEntity>,
    selectedTagIds: Set<Long>,
    onToggleTag: (TagEntity) -> Unit,
    onAddTag: (String) -> Unit,
    onDeleteTag: ((TagEntity) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var newTagText by remember { mutableStateOf("") }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = category.displayName(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (tags.isEmpty()) {
            Text(
                text = "No ${category.displayName().lowercase()} tags yet",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tags, key = { it.id }) { tag ->
                    if (onDeleteTag != null) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier,
                            ) {
                                Text(
                                    text = tag.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                                )
                                IconButton(
                                    onClick = { onDeleteTag(tag) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Delete tag ${tag.name}",
                                        modifier = Modifier.padding(2.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        FilterChip(
                            selected = tag.id in selectedTagIds,
                            onClick = { onToggleTag(tag) },
                            label = { Text(tag.name) },
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = newTagText,
                onValueChange = { newTagText = it },
                label = { Text("New ${category.displayName().lowercase()} tag") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    if (newTagText.isNotBlank()) {
                        onAddTag(newTagText)
                        newTagText = ""
                    }
                },
                enabled = newTagText.isNotBlank(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add ${category.displayName().lowercase()} tag",
                )
            }
        }
    }
}
