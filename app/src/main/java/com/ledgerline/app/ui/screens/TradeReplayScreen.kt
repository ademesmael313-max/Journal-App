package com.ledgerline.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.R
import com.ledgerline.app.domain.replay.ReplayCard
import com.ledgerline.app.domain.replay.ReplayCardKind
import com.ledgerline.app.ui.components.rememberScreenshotBitmap
import com.ledgerline.app.ui.theme.tabular
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

/**
 * Trade Replay: a closed trade as a Plan → Entry → Exit → Lesson story.
 * Swipe or tap the edges to move, segmented bar jumps within the trade,
 * screenshots pinch-to-zoom, voice notes play only when tapped. The first
 * card receives the shared-element symbol/screenshot from Trade Detail.
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class,
    ExperimentalFoundationApi::class,
)
@Composable
fun TradeReplayScreen(
    tradeId: Long?,
    weekQueue: Boolean,
    onBack: () -> Unit,
    animationsEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    viewModel: TradeReplayViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(tradeId, weekQueue) {
        viewModel.loadIfNeeded(tradeId, weekQueue)
    }

    val pagerState = rememberPagerState(
        initialPage = viewModel.initialPage.coerceAtLeast(0),
        pageCount = { state.pages.size },
    )
    var pageRestored by remember { mutableStateOf(false) }
    LaunchedEffect(state.pages.size) {
        if (state.pages.isNotEmpty() && !pageRestored) {
            runCatching {
                pagerState.scrollToPage(
                    viewModel.initialPage.coerceIn(0, state.pages.lastIndex),
                )
            }
            pageRestored = true
        }
    }
    LaunchedEffect(pagerState.settledPage) {
        viewModel.savePage(pagerState.settledPage)
    }

    val currentCard = state.pages.getOrNull(pagerState.settledPage)
    val currentStoryIndex = state.stories.indexOfFirst { it.tradeId == currentCard?.tradeId }
    val currentStory = state.stories.getOrNull(currentStoryIndex)
    val currentCardIndexInStory = currentStory?.cards?.indexOfFirst { it.kind == currentCard?.kind } ?: 0

    var shareCard by remember { mutableStateOf<ReplayCard?>(null) }

    fun goToPage(target: Int) {
        if (target !in state.pages.indices) return
        scope.launch {
            if (animationsEnabled) {
                pagerState.animateScrollToPage(target)
            } else {
                pagerState.scrollToPage(target)
            }
        }
    }

    fun goNextStoryFirstPage() {
        val nextStory = state.stories.getOrNull(currentStoryIndex + 1) ?: return
        val target = state.pages.indexOfFirst { it.tradeId == nextStory.tradeId }
        if (target >= 0) goToPage(target)
    }

    // Voice recording permission flow (recording only ever starts from a tap).
    var pendingRecordTradeId by remember { mutableStateOf<Long?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            pendingRecordTradeId?.let { viewModel.startRecording(it) }
        }
        pendingRecordTradeId = null
    }
    fun onRecordTap(targetTradeId: Long) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startRecording(targetTradeId)
        } else {
            pendingRecordTradeId = targetTradeId
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Trade Replay", style = MaterialTheme.typography.titleLarge) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                    )
                }
            },
            actions = {
                if (currentCard != null) {
                    IconButton(onClick = { shareCard = currentCard }) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share card as image")
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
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
            state.pages.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (weekQueue) {
                            "All caught up — no unreviewed trades from this week."
                        } else {
                            "This trade can't be replayed. Replay is available for closed trades."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                // Segmented progress: one segment per card of the current trade.
                if (currentStory != null) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(currentStory.cards, key = { _, card -> card.kind.name }) { index, card ->
                            FilterChip(
                                selected = index == currentCardIndexInStory,
                                onClick = {
                                    val target = state.pages.indexOfFirst {
                                        it.tradeId == card.tradeId && it.kind == card.kind
                                    }
                                    if (target >= 0) goToPage(target)
                                },
                                label = { Text(card.title) },
                            )
                        }
                    }
                    if (state.stories.size > 1) {
                        Text(
                            text = "Trade ${currentStoryIndex + 1} of ${state.stories.size} · ${currentStory.symbol}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        )
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = true,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        val card = state.pages[page]
                        val isFirstPage = page == 0

                        val symbolSharedModifier = if (isFirstPage && animationsEnabled) {
                            with(sharedTransitionScope) {
                                Modifier.sharedElement(
                                    state = rememberSharedContentState(key = "replaySymbol-${card.tradeId}"),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = BoundsTransform { _, _ ->
                                        spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        )
                                    },
                                )
                            }
                        } else {
                            Modifier
                        }
                        val shotSharedModifier = if (isFirstPage &&
                            animationsEnabled &&
                            card.kind == ReplayCardKind.PLAN
                        ) {
                            with(sharedTransitionScope) {
                                Modifier.sharedElement(
                                    state = rememberSharedContentState(key = "replayShot-${card.tradeId}"),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = BoundsTransform { _, _ ->
                                        spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        )
                                    },
                                )
                            }
                        } else {
                            Modifier
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (animationsEnabled) {
                                        val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                                        val absOffset = abs(offset)
                                        translationX = offset * 36.dp.toPx()
                                        scaleX = 1f - 0.05f * absOffset
                                        scaleY = 1f - 0.05f * absOffset
                                        alpha = 1f - 0.2f * absOffset
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            ReplayCardPage(
                                card = card,
                                symbolSharedModifier = symbolSharedModifier,
                                screenshotSharedModifier = shotSharedModifier,
                                recordingTradeId = state.recordingTradeId,
                                recordingError = state.recordingError,
                                onNextTimeChange = viewModel::updateNextTimeLine,
                                onMarkReviewed = { reviewedTradeId ->
                                    viewModel.markReviewed(reviewedTradeId)
                                    goNextStoryFirstPage()
                                },
                                onRecordTap = { onRecordTap(card.tradeId) },
                                onStopRecording = viewModel::stopRecording,
                                onCancelRecording = viewModel::cancelRecording,
                                onDeleteVoiceNote = viewModel::deleteVoiceNote,
                            )
                        }
                    }

                    // Tap zones: left/right edges move between cards.
                    if (pagerState.settledPage > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(40.dp)
                                .fillMaxHeight()
                                .clickable { goToPage(pagerState.settledPage - 1) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.ChevronLeft,
                                contentDescription = "Previous card",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (pagerState.settledPage < state.pages.lastIndex) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(40.dp)
                                .fillMaxHeight()
                                .clickable { goToPage(pagerState.settledPage + 1) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = "Next card",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    shareCard?.let { card ->
        ShareCardSheet(
            card = card,
            onDismiss = { shareCard = null },
        )
    }
}

@Composable
private fun ReplayCardPage(
    card: ReplayCard,
    symbolSharedModifier: Modifier,
    screenshotSharedModifier: Modifier,
    recordingTradeId: Long?,
    recordingError: String?,
    onNextTimeChange: (Long, String) -> Unit,
    onMarkReviewed: (Long) -> Unit,
    onRecordTap: () -> Unit,
    onStopRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onDeleteVoiceNote: (Long, String) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = card.symbol,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = symbolSharedModifier,
                )
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = card.title.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            card.screenshotPath?.let { path ->
                ZoomableScreenshot(
                    path = path,
                    sharedModifier = screenshotSharedModifier,
                )
            }

            card.rows.forEachIndexed { index, row ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = row.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = row.value,
                        style = MaterialTheme.typography.bodyLarge.tabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (card.kind == ReplayCardKind.LESSON) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LessonSection(
                    card = card,
                    recordingTradeId = recordingTradeId,
                    recordingError = recordingError,
                    onNextTimeChange = onNextTimeChange,
                    onMarkReviewed = onMarkReviewed,
                    onRecordTap = onRecordTap,
                    onStopRecording = onStopRecording,
                    onCancelRecording = onCancelRecording,
                    onDeleteVoiceNote = onDeleteVoiceNote,
                )
            }
        }
    }
}

@Composable
private fun LessonSection(
    card: ReplayCard,
    recordingTradeId: Long?,
    recordingError: String?,
    onNextTimeChange: (Long, String) -> Unit,
    onMarkReviewed: (Long) -> Unit,
    onRecordTap: () -> Unit,
    onStopRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onDeleteVoiceNote: (Long, String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Editable "next time" line (debounce-saved like the daily lesson).
        var nextTimeText by remember(card.tradeId) { mutableStateOf(card.nextTimeLine) }
        var lastSaved by remember(card.tradeId) { mutableStateOf(card.nextTimeLine) }
        LaunchedEffect(nextTimeText) {
            if (nextTimeText != lastSaved) {
                delay(700)
                onNextTimeChange(card.tradeId, nextTimeText)
                lastSaved = nextTimeText
            }
        }
        OutlinedTextField(
            value = nextTimeText,
            onValueChange = { nextTimeText = it },
            label = { Text("Next time") },
            placeholder = { Text("One line for next time…") },
            modifier = Modifier.fillMaxWidth(),
        )

        // Voice note: plays only when tapped; recording only starts on tap.
        val voicePath = card.voiceNotePath
        val isRecordingThis = recordingTradeId == card.tradeId
        when {
            isRecordingThis -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = "Recording…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp),
                    )
                    OutlinedButton(onClick = onCancelRecording) { Text("Cancel") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = onStopRecording) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Stop", modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            voicePath != null -> {
                VoiceNotePlayer(
                    path = voicePath,
                    onDelete = { onDeleteVoiceNote(card.tradeId, voicePath) },
                )
            }
            else -> {
                OutlinedButton(onClick = onRecordTap, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Record voice note", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        recordingError?.let { error ->
            if (recordingTradeId == null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (card.reviewedAt != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Marked as reviewed",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        } else {
            Button(
                onClick = { onMarkReviewed(card.tradeId) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Mark as reviewed", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun VoiceNotePlayer(path: String, onDelete: () -> Unit) {
    var playing by remember(path) { mutableStateOf(false) }
    var durationMs by remember(path) { mutableIntStateOf(0) }
    val player = remember(path) {
        runCatching {
            MediaPlayer().apply {
                setDataSource(path)
                setOnPreparedListener { durationMs = it.duration }
                setOnCompletionListener {
                    playing = false
                    runCatching { seekTo(0) }
                }
                prepareAsync()
            }
        }.getOrNull()
    }
    DisposableEffect(path) {
        onDispose { runCatching { player?.release() } }
    }

    if (player == null) {
        Text(
            text = "Voice note unavailable",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = {
                runCatching {
                    if (playing) {
                        player.pause()
                        playing = false
                    } else {
                        player.start()
                        playing = true
                    }
                }
            },
        ) {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) "Pause voice note" else "Play voice note",
            )
        }
        Text(
            text = if (durationMs > 0) {
                val totalSeconds = durationMs / 1000
                "Voice note · ${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
            } else {
                "Voice note"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDelete) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete voice note")
        }
    }
}

@Composable
private fun ZoomableScreenshot(path: String, sharedModifier: Modifier) {
    val bitmap = rememberScreenshotBitmap(path, maxDimensionPx = 1200)
    var scale by rememberSaveable(path) { mutableFloatStateOf(1f) }
    var offsetX by rememberSaveable(path) { mutableFloatStateOf(0f) }
    var offsetY by rememberSaveable(path) { mutableFloatStateOf(0f) }

    if (bitmap == null) return // missing/broken files render nothing

    Box(
        modifier = sharedModifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(path) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 3f)
                    if (scale > 1f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offsetX
                translationY = offsetY
            },
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = "Trade screenshot (pinch to zoom)",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// ---------------- Share one card as an image ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareCardSheet(card: ReplayCard, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val captureLayer = remember { GraphicsLayer() }
    var captureArmed by remember { mutableStateOf(false) }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(capturedBitmap) {
        val bmp = capturedBitmap
        if (bmp != null) {
            shareCardImage(context, bmp, card)
            onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Share card image",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (card.screenshotPath != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "This image includes a screenshot, which may contain private " +
                            "details such as broker names, balances or other apps. Check the " +
                            "preview before sharing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Box(
                modifier = Modifier.captureWhenArmed(captureLayer, captureArmed) { bmp ->
                    capturedBitmap = bmp
                    captureArmed = false
                },
            ) {
                ReplayExportCard(card)
            }

            Text(
                text = "Money amounts and account name are hidden. R multiple and quantities remain.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = { captureArmed = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Share image", modifier = Modifier.padding(start = 8.dp))
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ReplayExportCard(card: ReplayCard) {
    val exportRows = card.rows.mapNotNull { row ->
        row.exportDisplayValue()?.let { value -> row.label to value }
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.width(340.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "LEDGERLINE · TRADE REPLAY",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = card.symbol,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            card.screenshotPath?.let { path ->
                val bitmap = rememberScreenshotBitmap(path, maxDimensionPx = 900)
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(MaterialTheme.shapes.medium),
                    )
                }
            }

            exportRows.forEach { (label, value) ->
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "Private trading journal · exported from Ledgerline",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun Modifier.captureWhenArmed(
    layer: GraphicsLayer,
    armed: Boolean,
    onCaptured: (Bitmap) -> Unit,
): Modifier = drawWithContent {
    drawContent()
    if (armed && size.width > 0 && size.height > 0) {
        layer.record(androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())) {
            drawContent()
        }
        onCaptured(layer.toBitmap().asAndroidBitmap())
    }
}

private fun shareCardImage(context: Context, bitmap: Bitmap, card: ReplayCard) {
    runCatching {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "ledgerline-replay-${card.tradeId}-${card.kind.name.lowercase()}.png")
        file.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share replay card"))
    }
}
