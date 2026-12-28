package com.ledgerline.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ledgerline.app.data.local.entity.ScreenshotEntity
import com.ledgerline.app.data.local.entity.ScreenshotStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads and downsamples a screenshot file off the main thread so thumbnails
 * never jank scrolling. Returnsupdated state holding the bitmap (null while loading).
 */
@Composable
fun rememberScreenshotBitmap(filePath: String, maxDimensionPx: Int = 512): ImageBitmap? {
    val state = produceState<ImageBitmap?>(initialValue = null, filePath, maxDimensionPx) {
        value = withContext(Dispatchers.IO) {
            decodeSampledBitmap(filePath, maxDimensionPx)
        }
    }
    return state.value
}

/**
 * Power-of-two downsample factor keeping the LONGEST edge near
 * [maxDimensionPx]. Bounding only the longest edge matters for wide-but-short
 * captures (e.g. 4000×800): requiring both edges to halve would decode them
 * at full size. Resulting bitmaps have their longest edge < 2× the target.
 */
internal fun sampleSizeFor(widthPx: Int, heightPx: Int, maxDimensionPx: Int): Int {
    if (widthPx <= 0 || heightPx <= 0 || maxDimensionPx <= 0) return 1
    var sampleSize = 1
    var w = widthPx
    var h = heightPx
    while (maxOf(w, h) / 2 >= maxDimensionPx && sampleSize < 64) {
        w /= 2
        h /= 2
        sampleSize *= 2
    }
    return sampleSize
}

private fun decodeSampledBitmap(filePath: String, maxDimensionPx: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(filePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val sampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxDimensionPx)
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val bitmap = BitmapFactory.decodeFile(filePath, options) ?: return null
    return bitmap.asImageBitmap()
}

/**
 * Thumbnail grid (3 per row) of attached screenshots with an "add" tile and a
 * tap-to-view full-screen viewer. Host screens own the photo picker launch —
 * here we only render and report [onAddClick].
 */
@Composable
fun ScreenshotGallery(
    screenshots: List<ScreenshotEntity>,
    onAddClick: () -> Unit,
    onDelete: (ScreenshotEntity) -> Unit,
    modifier: Modifier = Modifier,
    thumbnailSharedModifier: (ScreenshotEntity) -> Modifier = { Modifier },
) {
    var viewed by remember { mutableStateOf<ScreenshotEntity?>(null) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (screenshots.isEmpty()) {
            Text(
                text = "No screenshots attached yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        (screenshots + null).chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { shot ->
                    if (shot != null) {
                        ScreenshotThumbnail(
                            screenshot = shot,
                            onClick = { viewed = shot },
                            modifier = Modifier.weight(1f),
                            sharedModifier = thumbnailSharedModifier(shot),
                        )
                    } else {
                        AddScreenshotTile(
                            onClick = onAddClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                repeat(3 - rowItems.size) {
                    Box(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    viewed?.let { shot ->
        ScreenshotViewerDialog(
            screenshot = shot,
            onDismiss = { viewed = null },
            onDelete = {
                onDelete(shot)
                viewed = null
            },
        )
    }
}

@Composable
private fun ScreenshotThumbnail(
    screenshot: ScreenshotEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sharedModifier: Modifier = Modifier,
) {
    val bitmap = rememberScreenshotBitmap(screenshot.filePath)
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        modifier = sharedModifier
            .then(modifier)
            .aspectRatio(1f)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                bitmap != null -> Image(
                    bitmap = bitmap,
                    contentDescription = screenshot.caption.ifBlank { "Trade screenshot (${screenshot.stage.name})" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun AddScreenshotTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .aspectRatio(1f)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Add screenshot",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = "Add",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ScreenshotViewerDialog(
    screenshot: ScreenshotEntity,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val bitmap = rememberScreenshotBitmap(screenshot.filePath, maxDimensionPx = 1600)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete screenshot",
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = screenshot.caption.ifBlank { "Screenshot (${screenshot.stage.name})" },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = screenshot.stage.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (screenshot.caption.isNotBlank()) {
                        Text(
                            text = screenshot.caption,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete screenshot?") },
            text = { Text("This removes the attached image from the journal. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = onDelete) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}

/**
 * Dialog shown after the user picks an image: choose a stage (e.g. BEFORE /
 * DURING / AFTER for a trade, EXAMPLE for a setup) and an optional caption.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachScreenshotDialog(
    availableStages: List<ScreenshotStage>,
    initialStage: ScreenshotStage,
    onConfirm: (stage: ScreenshotStage, caption: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var stage by remember { mutableStateOf(initialStage) }
    var caption by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Attach screenshot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (availableStages.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(availableStages) { option ->
                            FilterChip(
                                selected = stage == option,
                                onClick = { stage = option },
                                label = { Text(option.name) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text("Caption (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(stage, caption.trim()) }) { Text("Attach") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
