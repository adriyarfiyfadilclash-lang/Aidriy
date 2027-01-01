@file:OptIn(ExperimentalMaterial3Api::class)

package com.aidriy.app.ui.speech

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aidriy.app.R
import com.aidriy.app.data.speech.SpeechRepository
import com.aidriy.app.data.speech.VoiceModelStore
import com.aidriy.app.domain.speech.SpeechItem
import com.aidriy.app.domain.speech.SpeechJob
import com.aidriy.app.domain.speech.SpeechVoice
import com.aidriy.app.ui.common.formatBytes
import com.aidriy.app.ui.common.formatTimestamp
import com.aidriy.app.ui.common.shareFile
import com.aidriy.app.ui.components.AccentTile
import com.aidriy.app.ui.components.AidriyCard
import com.aidriy.app.ui.components.AppHeaderBar
import com.aidriy.app.ui.components.ChipOption
import com.aidriy.app.ui.components.ChoiceChipRow
import com.aidriy.app.ui.components.ConfirmDeleteDialog
import com.aidriy.app.ui.components.EmptyState
import com.aidriy.app.ui.components.SectionTitle
import com.aidriy.app.ui.theme.AccentKey
import com.aidriy.app.ui.theme.AidriyColors
import com.aidriy.app.ui.theme.Spacing

@Composable
fun SpeechRoute(onBack: () -> Unit, viewModel: SpeechViewModel = viewModel(factory = SpeechViewModel.Factory)) {
    val job by viewModel.job.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val view = LocalView.current
    var pickVoice by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<SpeechItem?>(null) }
    val busy = job != SpeechJob.Idle

    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it.resolve(context)) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.pause() }
    // Android slows or stops apps behind a dark screen, so keep it on while a recording is made.
    DisposableEffect(view, busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }

    Box(Modifier.fillMaxSize().imePadding().testTag("screen_suara")) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.screenHorizontal, end = Spacing.screenHorizontal, bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item {
                AppHeaderBar(
                    title = stringResource(R.string.speech_title),
                    navigation = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("header_back")) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    },
                )
            }
            item {
                val tooLong = viewModel.text.length > SpeechRepository.MAX_CHARS
                OutlinedTextField(
                    value = viewModel.text,
                    onValueChange = viewModel::onTextChange,
                    placeholder = { Text(stringResource(R.string.speech_hint)) },
                    supportingText = {
                        Text(stringResource(R.string.speech_count, viewModel.text.length, SpeechRepository.MAX_CHARS))
                    },
                    isError = tooLong,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 320.dp).testTag("speech_text"),
                )
            }
            item { VoiceCard(viewModel.voice) { focus.clearFocus(); pickVoice = true } }
            item {
                ChoiceChipRow(
                    options = listOf(
                        ChipOption(0.85f, stringResource(R.string.speech_slow), "speech_slow"),
                        ChipOption(1f, stringResource(R.string.speech_normal), "speech_normal"),
                        ChipOption(1.2f, stringResource(R.string.speech_fast), "speech_fast"),
                    ),
                    selected = viewModel.speed,
                    onSelect = viewModel::selectSpeed,
                )
            }
            item {
                if (busy) {
                    JobCard(job, viewModel::cancel)
                } else {
                    Button(
                        onClick = { focus.clearFocus(); viewModel.generate() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("speech_generate"),
                    ) {
                        Icon(Icons.Outlined.GraphicEq, contentDescription = null)
                        Text(stringResource(R.string.speech_generate), Modifier.padding(start = Spacing.sm))
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.speech_ai_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { SectionTitle(stringResource(R.string.speech_results)) }
            if (items.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.RecordVoiceOver,
                        title = stringResource(R.string.speech_empty_title),
                        body = stringResource(R.string.speech_empty_body),
                    )
                }
            }
            items(items, key = { it.id }) { item ->
                ResultCard(
                    item = item,
                    playback = viewModel.playback?.takeIf { it.key == item.id },
                    onToggle = { viewModel.toggle(item) },
                    onSeek = viewModel::seek,
                    onShare = { shareFile(context, item.path, "audio/mp4", item.title) },
                    onSave = { viewModel.saveToFiles(item) },
                    onDelete = { pendingDelete = item },
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (pickVoice) {
        VoiceSheet(
            selected = viewModel.voice,
            playback = viewModel.playback,
            onPlay = viewModel::toggleSample,
            onPick = { viewModel.selectVoice(it); viewModel.stop(); pickVoice = false },
            onDismiss = { viewModel.stop(); pickVoice = false },
        )
    }
    if (viewModel.askDownload) {
        DownloadDialog(viewModel.modelBytes, viewModel::confirmDownload, viewModel::dismissDownload)
    }
    pendingDelete?.let { item ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.speech_delete_title),
            message = stringResource(R.string.speech_delete_body),
            onConfirm = { viewModel.delete(item); pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun genderLabel(voice: SpeechVoice) = stringResource(if (voice.female) R.string.speech_female else R.string.speech_male)

@Composable
private fun VoiceCard(voice: SpeechVoice, onClick: () -> Unit) {
    AidriyCard(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag("speech_voice")) {
        Row(
            Modifier.padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            AccentTile(Icons.Outlined.RecordVoiceOver, AidriyColors.accent(voice.accent()))
            Column(Modifier.weight(1f)) {
                Text(voice.displayName, style = MaterialTheme.typography.titleMedium)
                Text(genderLabel(voice), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Outlined.ExpandMore, contentDescription = stringResource(R.string.speech_pick_voice))
        }
    }
}

private fun SpeechVoice.accent() = if (female) AccentKey.PURPLE else AccentKey.BLUE

@Composable
private fun VoiceSheet(
    selected: SpeechVoice,
    playback: Playback?,
    onPlay: (SpeechVoice) -> Unit,
    onPick: (SpeechVoice) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            Modifier.testTag("speech_voice_sheet"),
            contentPadding = PaddingValues(horizontal = Spacing.screenHorizontal, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            item { Text(stringResource(R.string.speech_pick_voice), style = MaterialTheme.typography.titleLarge) }
            items(SpeechVoice.entries, key = { it.name }) { voice ->
                val playing = playback?.key == SpeechViewModel.sampleKey(voice) && playback.playing
                AidriyCard(onClick = { onPick(voice) }, modifier = Modifier.fillMaxWidth().testTag("voice_${voice.name}")) {
                    Row(
                        Modifier.padding(Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        PlayButton(playing, stringResource(R.string.speech_sample, voice.displayName)) { onPlay(voice) }
                        Column(Modifier.weight(1f)) {
                            Text(voice.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(genderLabel(voice), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (voice == selected) {
                            Icon(Icons.Outlined.Check, stringResource(R.string.speech_selected), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            item { Box(Modifier.navigationBarsPadding()) }
        }
    }
}

@Composable
private fun PlayButton(playing: Boolean, playLabel: String, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick) {
        if (playing) {
            Icon(Icons.Outlined.Pause, contentDescription = stringResource(R.string.speech_pause))
        } else {
            Icon(Icons.Outlined.PlayArrow, contentDescription = playLabel)
        }
    }
}

@Composable
private fun JobCard(job: SpeechJob, onCancel: () -> Unit) {
    val (label, progress) = when (job) {
        is SpeechJob.Downloading -> stringResource(R.string.speech_downloading, formatBytes(job.done), formatBytes(job.total)) to
            job.done.toFloat() / job.total
        is SpeechJob.Generating -> stringResource(R.string.speech_generating, job.done, job.total) to job.done.toFloat() / job.total
        SpeechJob.Idle -> "" to 0f
    }
    AidriyCard(Modifier.fillMaxWidth().testTag("speech_job")) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            if (job is SpeechJob.Generating && job.done == 0) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.speech_keep_open),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            }
        }
    }
}

@Composable
private fun ResultCard(
    item: SpeechItem,
    playback: Playback?,
    onToggle: () -> Unit,
    onSeek: (Int) -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    AidriyCard(Modifier.fillMaxWidth().testTag("speech_item")) {
        Column(Modifier.padding(Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                PlayButton(playback?.playing == true, stringResource(R.string.speech_play), onToggle)
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${item.voice.displayName} · ${clock(item.durationMs)} · ${formatTimestamp(item.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.action_more))
                    }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.action_share)) }, onClick = { menu = false; onShare() })
                        DropdownMenuItem({ Text(stringResource(R.string.speech_save_files)) }, onClick = { menu = false; onSave() })
                        DropdownMenuItem({ Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            if (playback != null) {
                Slider(
                    value = playback.positionMs.toFloat().coerceIn(0f, playback.durationMs.toFloat()),
                    onValueChange = { onSeek(it.toInt()) },
                    valueRange = 0f..playback.durationMs.coerceAtLeast(1).toFloat(),
                )
            }
        }
    }
}

@Composable
private fun DownloadDialog(bytes: Long, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val uris = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.speech_download_title)) },
        text = {
            Column {
                Text(stringResource(R.string.speech_download_body, formatBytes(bytes)))
                TextButton(onClick = { uris.openUri(VoiceModelStore.LICENSE_URL) }, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.speech_license))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("speech_download_ok")) {
                Text(stringResource(R.string.speech_download_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private fun clock(ms: Long): String = (ms / 1000).let { "%d:%02d".format(it / 60, it % 60) }
