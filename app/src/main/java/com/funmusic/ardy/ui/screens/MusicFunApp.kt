package com.funmusic.ardy.ui.screens

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import com.funmusic.ardy.R
import com.funmusic.ardy.data.*
import com.funmusic.ardy.service.MusicFunPlaybackService
import com.funmusic.ardy.service.SleepTimerStore
import com.funmusic.ardy.ui.components.MangaIcons
import com.funmusic.ardy.ui.components.WavySeekBar
import com.funmusic.ardy.ui.theme.MangaPalette
import com.funmusic.ardy.ui.theme.MusicFunTheme
import com.funmusic.ardy.ui.theme.resolveMangaPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private enum class MainTab { SONGS, FOLDERS, SETTINGS }

@Composable
fun MusicFunApp(
    controller: MediaController?,
    hasAudioPermission: Boolean,
    initialOpenPlayer: Boolean,
    savedTheme: AppThemeId,
    savedWallpaperUri: String?,
    savedFilters: ScanFilterConfig,
    onSaveTheme: (AppThemeId) -> Unit,
    onSaveWallpaper: (String?) -> Unit,
    onSaveFilters: (ScanFilterConfig) -> Unit,
    onChangeLanguage: (String) -> Unit,
    onRequestPermission: () -> Unit
) {
    val context = LocalContext.current

    var themeId by remember { mutableStateOf(savedTheme) }
    var wallpaperUri by remember { mutableStateOf(savedWallpaperUri) }
    var filters by remember { mutableStateOf(savedFilters) }

    val palette = resolveMangaPalette(themeId, wallpaperUri != null)

    // Dynamic Loading Screen synced to actual MediaStore scan
    var isSplashDone by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableFloatStateOf(0.15f) }
    var allTracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }

    // Playback state synced to MediaController
    var currentMediaId by remember { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var isShuffle by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    // UI states
    var activeTab by remember { mutableStateOf(MainTab.SONGS) }
    var searchQuery by remember { mutableStateOf("") }
    var showFullPlayer by remember { mutableStateOf(initialOpenPlayer) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var sleepRemainingSec by remember { mutableStateOf<Int?>(null) }
    var customLrcMap by remember { mutableStateOf<Map<Long, List<LrcLine>>>(emptyMap()) }

    // Confirmation modal state
    var pendingConfirmTitle by remember { mutableStateOf<String?>(null) }
    var pendingConfirmMsg by remember { mutableStateOf("") }
    var pendingConfirmAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Perform initial scan dynamically
    LaunchedEffect(hasAudioPermission, filters) {
        if (hasAudioPermission) {
            scanProgress = 0.45f
            val scanned = MusicRepository.scanDeviceAudio(context, filters)
            allTracks = scanned
            scanProgress = 1.0f
            delay(120)
            isSplashDone = true
        } else {
            scanProgress = 1.0f
            isSplashDone = true
        }
    }

    // Listen to MediaController state updates
    DisposableEffect(controller) {
        if (controller == null) return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                currentMediaId = player.currentMediaItem?.mediaId
                isPlaying = player.isPlaying
                isShuffle = player.shuffleModeEnabled
                repeatMode = player.repeatMode
                durationMs = player.duration.coerceAtLeast(0L)
            }
        }
        controller.addListener(listener)
        currentMediaId = controller.currentMediaItem?.mediaId
        isPlaying = controller.isPlaying
        isShuffle = controller.shuffleModeEnabled
        repeatMode = controller.repeatMode
        durationMs = controller.duration.coerceAtLeast(0L)
        onDispose { controller.removeListener(listener) }
    }

    // Poll player progress smoothly
    LaunchedEffect(controller, isPlaying) {
        while (controller != null) {
            positionMs = controller.currentPosition.coerceAtLeast(0L)
            if (controller.duration > 0) durationMs = controller.duration
            delay(if (isPlaying) 250L else 600L)
        }
    }

    // Sleep timer synced to foreground MusicFunPlaybackService
    val sleepEndElapsedMs by SleepTimerStore.endElapsedMs.collectAsState()
    LaunchedEffect(sleepEndElapsedMs) {
        val target = sleepEndElapsedMs
        if (target == null) {
            sleepRemainingSec = null
            return@LaunchedEffect
        }
        while (true) {
            val leftMs = target - SystemClock.elapsedRealtime()
            if (leftMs <= 0L) {
                sleepRemainingSec = null
                break
            }
            sleepRemainingSec = ((leftMs + 999L) / 1000L).toInt()
            delay(500L)
        }
    }

    var pendingDeleteTrack by remember { mutableStateOf<AudioTrack?>(null) }

    fun removeDeletedTrackFromState(track: AudioTrack) {
        allTracks = allTracks.filterNot { it.id == track.id }
        controller?.let { ctrl ->
            for (i in 0 until ctrl.mediaItemCount) {
                if (ctrl.getMediaItemAt(i).mediaId == track.id.toString()) {
                    ctrl.removeMediaItem(i)
                    break
                }
            }
        }
    }

    val deleteSenderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            pendingDeleteTrack?.let { removeDeletedTrackFromState(it) }
        }
        pendingDeleteTrack = null
    }

    fun requestDeleteTrack(track: AudioTrack) {
        pendingConfirmTitle = context.getString(R.string.delete_song)
        pendingConfirmMsg = "${context.getString(R.string.confirm_delete_msg)} (${track.title})"
        pendingConfirmAction = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    pendingDeleteTrack = track
                    val pi = MediaStore.createDeleteRequest(
                        context.contentResolver,
                        listOf(track.contentUri)
                    )
                    deleteSenderLauncher.launch(
                        IntentSenderRequest.Builder(pi.intentSender).build()
                    )
                }.onFailure {
                    pendingDeleteTrack = null
                }
            } else {
                val deleted = runCatching {
                    context.contentResolver.delete(track.contentUri, null, null) > 0 ||
                        (track.filePath.isNotBlank() && File(track.filePath).delete())
                }.getOrDefault(false)
                if (deleted) {
                    removeDeletedTrackFromState(track)
                }
            }
        }
    }

    val currentTrack = remember(allTracks, currentMediaId) {
        allTracks.find { it.id.toString() == currentMediaId } ?: allTracks.firstOrNull()
    }

    fun playQueue(tracks: List<AudioTrack>, startIndex: Int, shuffle: Boolean = isShuffle) {
        if (controller == null || tracks.isEmpty()) return
        val items = tracks.map { track ->
            MediaItem.Builder()
                .setMediaId(track.id.toString())
                .setUri(track.contentUri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .build()
                )
                .build()
        }
        controller.shuffleModeEnabled = shuffle
        controller.setMediaItems(items, startIndex, 0L)
        controller.prepare()
        controller.play()
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            wallpaperUri = uri.toString()
            onSaveWallpaper(uri.toString())
        }
    }

    MusicFunTheme(palette = palette) {
        Box(modifier = Modifier.fillMaxSize().background(palette.backgroundBrush)) {
            // Custom wallpaper photo with 50% blur effect + readable scrim
            if (wallpaperUri != null) {
                CustomBlurredWallpaper(uriString = wallpaperUri!!)
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.52f)))
            }

            if (!isSplashDone) {
                DynamicSplashScreen(progress = scanProgress, palette = palette)
            } else {
                Scaffold(
                    containerColor = Color.Transparent,
                    bottomBar = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.surface)
                                .border(2.dp, palette.border)
                                .navigationBarsPadding()
                        ) {
                            if (currentTrack != null) {
                                MiniPlayerBar(
                                    track = currentTrack,
                                    isPlaying = isPlaying,
                                    progress = if (durationMs > 0) positionMs.toFloat() / durationMs.toFloat() else 0f,
                                    palette = palette,
                                    onOpenPlayer = { showFullPlayer = true },
                                    onTogglePlay = {
                                        if (controller?.isPlaying == true) controller.pause()
                                        else if (controller != null && controller.mediaItemCount > 0) controller.play()
                                        else playQueue(allTracks, 0)
                                    },
                                    onNext = { controller?.seekToNextMediaItem() }
                                )
                            }
                            NavigationBar(
                                containerColor = palette.surface,
                                tonalElevation = 0.dp
                            ) {
                                NavigationBarItem(
                                    selected = activeTab == MainTab.SONGS,
                                    onClick = { activeTab = MainTab.SONGS },
                                    icon = { Icon(MangaIcons.MusicNote, contentDescription = null) },
                                    label = { Text(stringResource(R.string.tab_songs), maxLines = 1) }
                                )
                                NavigationBarItem(
                                    selected = activeTab == MainTab.FOLDERS,
                                    onClick = { activeTab = MainTab.FOLDERS },
                                    icon = { Icon(MangaIcons.Folder, contentDescription = null) },
                                    label = { Text(stringResource(R.string.tab_folders), maxLines = 1) }
                                )
                                NavigationBarItem(
                                    selected = activeTab == MainTab.SETTINGS,
                                    onClick = { activeTab = MainTab.SETTINGS },
                                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                    label = { Text(stringResource(R.string.tab_settings), maxLines = 1) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .statusBarsPadding()
                    ) {
                        // Top Manga App Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(R.drawable.app_logo),
                                    contentDescription = "MUSICFUN",
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.5.dp, palette.border, RoundedCornerShape(8.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    color = palette.text,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 19.sp
                                )
                            }

                            if (!hasAudioPermission) {
                                Button(
                                    onClick = onRequestPermission,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accent,
                                        contentColor = palette.onAccent
                                    )
                                ) {
                                    Text(stringResource(R.string.grant_permission))
                                }
                            }
                        }

                        when (activeTab) {
                            MainTab.SONGS -> AllSongsView(
                                tracks = allTracks,
                                searchQuery = searchQuery,
                                onSearchChange = { searchQuery = it },
                                currentMediaId = currentMediaId,
                                isPlaying = isPlaying,
                                palette = palette,
                                onPlayTrack = { track, list ->
                                    val idx = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                                    playQueue(list, idx, isShuffle)
                                },
                                onPlayAll = { list, shuffle -> playQueue(list, 0, shuffle) },
                                onDeleteTrack = { track -> requestDeleteTrack(track) }
                            )

                            MainTab.FOLDERS -> FolderView(
                                tracks = allTracks,
                                currentMediaId = currentMediaId,
                                isPlaying = isPlaying,
                                palette = palette,
                                onPlayTrack = { track, folderList ->
                                    val idx = folderList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                                    playQueue(folderList, idx, isShuffle)
                                },
                                onPlayFolder = { folderList, shuffle ->
                                    playQueue(folderList, 0, shuffle)
                                },
                                onDeleteTrack = { track -> requestDeleteTrack(track) }
                            )

                            MainTab.SETTINGS -> SettingsView(
                                themeId = themeId,
                                hasWallpaper = wallpaperUri != null,
                                filters = filters,
                                sleepRemainingSec = sleepRemainingSec,
                                palette = palette,
                                onRequestTheme = { chosen ->
                                    pendingConfirmTitle = context.getString(R.string.confirm_title)
                                    pendingConfirmMsg = context.getString(R.string.confirm_theme_msg)
                                    pendingConfirmAction = {
                                        themeId = chosen
                                        wallpaperUri = null
                                        onSaveWallpaper(null)
                                        onSaveTheme(chosen)
                                    }
                                },
                                onUploadPhoto = { wallpaperPicker.launch(arrayOf("image/*")) },
                                onResetPhoto = {
                                    wallpaperUri = null
                                    onSaveWallpaper(null)
                                },
                                onRequestLanguage = { langTag ->
                                    pendingConfirmTitle = context.getString(R.string.confirm_title)
                                    pendingConfirmMsg = context.getString(R.string.confirm_lang_msg)
                                    pendingConfirmAction = { onChangeLanguage(langTag) }
                                },
                                onRequestFilters = { newCfg ->
                                    pendingConfirmTitle = context.getString(R.string.confirm_title)
                                    pendingConfirmMsg = context.getString(R.string.confirm_filter_msg)
                                    pendingConfirmAction = {
                                        filters = newCfg
                                        onSaveFilters(newCfg)
                                    }
                                },
                                onOpenSleepTimer = { showSleepDialog = true }
                            )
                        }
                    }
                }
            }

            // Smooth Slide-Up Full Music Player Sheet
            AnimatedVisibility(
                visible = showFullPlayer && currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                currentTrack?.let { track ->
                    FullPlayerSheet(
                        track = track,
                        isPlaying = isPlaying,
                        positionMs = positionMs,
                        durationMs = durationMs.takeIf { it > 0 } ?: track.durationMs,
                        isShuffle = isShuffle,
                        isRepeat = repeatMode == Player.REPEAT_MODE_ONE,
                        sleepRemainingSec = sleepRemainingSec,
                        customLrc = customLrcMap[track.id],
                        palette = palette,
                        onAttachLrc = { lines ->
                            customLrcMap = customLrcMap + (track.id to lines)
                        },
                        onClose = { showFullPlayer = false },
                        onTogglePlay = {
                            if (controller?.isPlaying == true) controller.pause()
                            else controller?.play()
                        },
                        onPrev = { controller?.seekToPreviousMediaItem() },
                        onNext = { controller?.seekToNextMediaItem() },
                        onSeekTo = { ms -> controller?.seekTo(ms) },
                        onToggleShuffle = {
                            val next = !isShuffle
                            controller?.shuffleModeEnabled = next
                            isShuffle = next
                        },
                        onToggleRepeat = {
                            val nextMode = if (repeatMode == Player.REPEAT_MODE_ONE) {
                                Player.REPEAT_MODE_OFF
                            } else {
                                Player.REPEAT_MODE_ONE
                            }
                            controller?.repeatMode = nextMode
                            repeatMode = nextMode
                        },
                        onOpenSleepTimer = { showSleepDialog = true }
                    )
                }
            }

            // Sleep Timer Modal
            if (showSleepDialog) {
                SleepTimerDialog(
                    remainingSec = sleepRemainingSec,
                    palette = palette,
                    onStart = { minutes ->
                        val durationMs = (minutes * 60_000L).coerceAtLeast(1000L)
                        val ctrl = controller
                        if (ctrl != null) {
                            ctrl.sendCustomCommand(
                                SessionCommand(MusicFunPlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY),
                                Bundle().apply { putLong(MusicFunPlaybackService.EXTRA_DURATION_MS, durationMs) }
                            )
                        } else {
                            val svcIntent = Intent(context, MusicFunPlaybackService::class.java).apply {
                                action = MusicFunPlaybackService.CMD_SET_SLEEP_TIMER
                                putExtra(MusicFunPlaybackService.EXTRA_DURATION_MS, durationMs)
                            }
                            runCatching { context.startService(svcIntent) }
                        }
                        showSleepDialog = false
                    },
                    onCancel = {
                        val ctrl = controller
                        if (ctrl != null) {
                            ctrl.sendCustomCommand(
                                SessionCommand(MusicFunPlaybackService.CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY),
                                Bundle.EMPTY
                            )
                        } else {
                            val svcIntent = Intent(context, MusicFunPlaybackService::class.java).apply {
                                action = MusicFunPlaybackService.CMD_CANCEL_SLEEP_TIMER
                            }
                            runCatching { context.startService(svcIntent) }
                        }
                        showSleepDialog = false
                    },
                    onDismiss = { showSleepDialog = false }
                )
            }

            // Confirmation Modal for Critical Settings
            if (pendingConfirmTitle != null) {
                AlertDialog(
                    onDismissRequest = { pendingConfirmTitle = null },
                    title = { Text(pendingConfirmTitle ?: "", fontWeight = FontWeight.Bold) },
                    text = { Text(pendingConfirmMsg) },
                    confirmButton = {
                        Button(onClick = {
                            pendingConfirmAction?.invoke()
                            pendingConfirmTitle = null
                        }) {
                            Text(stringResource(R.string.confirm_yes))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingConfirmTitle = null }) {
                            Text(stringResource(R.string.confirm_no))
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun CustomBlurredWallpaper(uriString: String) {
    val context = LocalContext.current
    var bitmap by remember(uriString) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uriString) {
        bitmap = withContext(Dispatchers.IO) {
            try {
                val uri = Uri.parse(uriString)
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
                var sample = 1
                while (opts.outWidth / sample > 720 || opts.outHeight / sample > 720) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                }
            } catch (_: Throwable) {
                null
            }
        }
    }

    bitmap?.let { bmp ->
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(24.dp) // 50% visual blur effect
        )
    }
}

@Composable
private fun DynamicSplashScreen(progress: Float, palette: MangaPalette) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.backgroundBrush),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .border(2.dp, palette.border, RoundedCornerShape(20.dp))
                .background(palette.surface, RoundedCornerShape(20.dp))
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.app_logo),
                contentDescription = "MusicFun Logo",
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(2.dp, palette.border, RoundedCornerShape(16.dp))
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "MusicFun Player",
                color = palette.text,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp
            )
            Text(
                text = "MUSICFUN · 1.0_2026.ArdyMusicFun",
                color = palette.mutedText,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(18.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = palette.accent
            )
        }
    }
}

@Composable
private fun LazyTrackThumbnail(track: AudioTrack, palette: MangaPalette, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(track.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(track.id) {
        bitmap = MusicRepository.loadThumbnailLazy(context, track.id, track.contentUri)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.5.dp, palette.border, RoundedCornerShape(10.dp))
            .background(palette.surfaceMuted),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                MangaIcons.MusicNote,
                contentDescription = null,
                tint = palette.mutedText,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun MiniPlayerBar(
    track: AudioTrack,
    isPlaying: Boolean,
    progress: Float,
    palette: MangaPalette,
    onOpenPlayer: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(3.dp),
            color = palette.accent,
            trackColor = palette.surfaceMuted
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenPlayer)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyTrackThumbnail(track = track, palette = palette, modifier = Modifier.size(42.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = palette.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    color = palette.mutedText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTogglePlay) {
                Icon(
                    imageVector = if (isPlaying) MangaIcons.Pause else Icons.Filled.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = palette.text
                )
            }
            IconButton(onClick = onNext) {
                Icon(
                    imageVector = MangaIcons.SkipNext,
                    contentDescription = "Next",
                    tint = palette.text
                )
            }
        }
    }
}

@Composable
private fun AllSongsView(
    tracks: List<AudioTrack>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    currentMediaId: String?,
    isPlaying: Boolean,
    palette: MangaPalette,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayAll: (List<AudioTrack>, Boolean) -> Unit,
    onDeleteTrack: (AudioTrack) -> Unit
) {
    val filtered = remember(tracks, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) tracks else tracks.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onPlayAll(filtered, false) },
                enabled = filtered.isNotEmpty()
            ) {
                Text(stringResource(R.string.play_all))
            }
            Button(
                onClick = { onPlayAll(filtered, true) },
                enabled = filtered.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent
                )
            ) {
                Text(stringResource(R.string.shuffle_all))
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { track ->
                val isCurrent = track.id.toString() == currentMediaId
                var menuExpanded by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, palette.border, RoundedCornerShape(14.dp))
                        .background(if (isCurrent) palette.surfaceMuted else palette.surface)
                        .clickable { onPlayTrack(track, filtered) }
                        .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyTrackThumbnail(track = track, palette = palette, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = if (isCurrent) palette.accent else palette.text,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} · ${track.sizeBytes / 1024} KB",
                            color = palette.mutedText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = formatMs(track.durationMs) + if (isCurrent && isPlaying) " ▶" else "",
                        color = palette.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.track_options),
                                tint = palette.text
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete_song), color = palette.accent, fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = palette.accent) },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteTrack(track)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderView(
    tracks: List<AudioTrack>,
    currentMediaId: String?,
    isPlaying: Boolean,
    palette: MangaPalette,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayFolder: (List<AudioTrack>, Boolean) -> Unit,
    onDeleteTrack: (AudioTrack) -> Unit
) {
    val grouped = remember(tracks) { tracks.groupBy { it.folderPath } }
    var selectedFolder by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (selectedFolder == null) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(grouped.entries.toList(), key = { it.key }) { (path, items) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, palette.border, RoundedCornerShape(14.dp))
                            .background(palette.surface)
                            .clickable { selectedFolder = path }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(MangaIcons.Folder, contentDescription = null, tint = palette.accent, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(items.firstOrNull()?.folderName ?: path, color = palette.text, fontWeight = FontWeight.Bold)
                            Text("$path · ${items.size} tracks", color = palette.mutedText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        } else {
            val folderTracks = grouped[selectedFolder].orEmpty()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = { selectedFolder = null }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = palette.text)
                }
                Text(
                    text = folderTracks.firstOrNull()?.folderName ?: selectedFolder.orEmpty(),
                    color = palette.text,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Button(onClick = { onPlayFolder(folderTracks, true) }) {
                    Text(stringResource(R.string.shuffle_all))
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(folderTracks, key = { it.id }) { track ->
                    val isCurrent = track.id.toString() == currentMediaId
                    var menuExpanded by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, palette.border, RoundedCornerShape(14.dp))
                            .background(if (isCurrent) palette.surfaceMuted else palette.surface)
                            .clickable { onPlayTrack(track, folderTracks) }
                            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyTrackThumbnail(track = track, palette = palette, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, color = palette.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, color = palette.mutedText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(formatMs(track.durationMs) + if (isCurrent && isPlaying) " ▶" else "", color = palette.text, fontSize = 12.sp)
                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = stringResource(R.string.track_options),
                                    tint = palette.text
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.delete_song), color = palette.accent, fontWeight = FontWeight.Bold) },
                                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = palette.accent) },
                                    onClick = {
                                        menuExpanded = false
                                        onDeleteTrack(track)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullPlayerSheet(
    track: AudioTrack,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    isShuffle: Boolean,
    isRepeat: Boolean,
    sleepRemainingSec: Int?,
    customLrc: List<LrcLine>?,
    palette: MangaPalette,
    onAttachLrc: (List<LrcLine>) -> Unit,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onOpenSleepTimer: () -> Unit
) {
    val context = LocalContext.current
    var showLyrics by remember { mutableStateOf(false) }

    val diskLrc = remember(track.lrcPath) {
        track.lrcPath?.let { path ->
            runCatching { LrcParser.parse(File(path).readText()) }.getOrNull()
        }
    }
    val lrcLines = customLrc ?: diskLrc.orEmpty()
    val activeIdx = LrcParser.findActiveIndex(lrcLines, positionMs)
    val lrcListState = rememberLazyListState()

    LaunchedEffect(activeIdx, showLyrics) {
        if (showLyrics && activeIdx >= 0) {
            lrcListState.animateScrollToItem(activeIdx)
        }
    }

    val lrcPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (!content.isNullOrBlank()) {
                onAttachLrc(LrcParser.parse(content))
                showLyrics = true
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.backgroundBrush)
            .background(if (palette.isDark) Color(0xCC0F1013) else Color(0xE6FFFFFF))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Close", tint = palette.text)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenSleepTimer) {
                    Icon(MangaIcons.Moon, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = sleepRemainingSec?.let { formatSec(it) } ?: stringResource(R.string.sleep_timer),
                        fontSize = 12.sp
                    )
                }
                Button(
                    onClick = { showLyrics = !showLyrics },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (showLyrics) palette.accent else palette.surfaceMuted,
                        contentColor = if (showLyrics) palette.onAccent else palette.text
                    )
                ) {
                    Text(stringResource(if (showLyrics) R.string.hide_lyrics else R.string.lyrics), fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            if (showLyrics) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(2.dp, palette.border, RoundedCornerShape(18.dp))
                        .background(palette.surface, RoundedCornerShape(18.dp))
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${track.title} · .LRC", color = palette.text, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                        TextButton(onClick = { lrcPicker.launch(arrayOf("*/*")) }) {
                            Text(stringResource(R.string.load_lrc))
                        }
                    }
                    if (lrcLines.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.no_lyrics), color = palette.mutedText)
                        }
                    } else {
                        LazyColumn(
                            state = lrcListState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            items(lrcLines.size) { idx ->
                                val line = lrcLines[idx]
                                val active = idx == activeIdx
                                Text(
                                    text = line.text,
                                    color = if (active) palette.accent else palette.mutedText,
                                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Normal,
                                    fontSize = if (active) 18.sp else 14.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSeekTo(line.timeMs) }
                                        .padding(vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                LazyTrackThumbnail(
                    track = track,
                    palette = palette,
                    modifier = Modifier.size(250.dp)
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Text(track.title, color = palette.text, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${track.artist} · ${track.album}", color = palette.mutedText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

        Spacer(Modifier.height(14.dp))
        WavySeekBar(
            currentPositionMs = positionMs,
            durationMs = durationMs,
            isPlaying = isPlaying,
            accentColor = palette.accent,
            trackColor = palette.mutedText.copy(alpha = 0.35f),
            onSeekTo = onSeekTo
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatMs(positionMs), color = palette.mutedText, fontSize = 12.sp)
            Text(formatMs(durationMs), color = palette.mutedText, fontSize = 12.sp)
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleShuffle) {
                Icon(MangaIcons.Shuffle, contentDescription = "Shuffle", tint = if (isShuffle) palette.accent else palette.mutedText)
            }
            IconButton(onClick = onPrev, modifier = Modifier.size(52.dp)) {
                Icon(MangaIcons.SkipPrevious, contentDescription = "Previous", tint = palette.text, modifier = Modifier.size(30.dp))
            }
            Button(
                onClick = onTogglePlay,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                modifier = Modifier.size(68.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) MangaIcons.Pause else Icons.Filled.PlayArrow,
                    contentDescription = "Play/Pause",
                    modifier = Modifier.size(30.dp)
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                Icon(MangaIcons.SkipNext, contentDescription = "Next", tint = palette.text, modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = onToggleRepeat) {
                Icon(MangaIcons.Repeat, contentDescription = "Repeat", tint = if (isRepeat) palette.accent else palette.mutedText)
            }
        }
    }
}

@Composable
private fun SettingsView(
    themeId: AppThemeId,
    hasWallpaper: Boolean,
    filters: ScanFilterConfig,
    sleepRemainingSec: Int?,
    palette: MangaPalette,
    onRequestTheme: (AppThemeId) -> Unit,
    onUploadPhoto: () -> Unit,
    onResetPhoto: () -> Unit,
    onRequestLanguage: (String) -> Unit,
    onRequestFilters: (ScanFilterConfig) -> Unit,
    onOpenSleepTimer: () -> Unit
) {
    var minDurStr by remember(filters) { mutableStateOf(filters.minDurationSec.toString()) }
    var minSizeStr by remember(filters) { mutableStateOf(filters.minSizeKb.toString()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Theme Selector
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, palette.border, RoundedCornerShape(16.dp))
                .background(palette.surface, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(stringResource(R.string.theme_section), color = palette.text, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            AppThemeId.entries.chunked(3).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { item ->
                        val active = item == themeId && !hasWallpaper
                        OutlinedButton(
                            onClick = { onRequestTheme(item) },
                            modifier = Modifier.weight(1f),
                            colors = if (active) {
                                ButtonDefaults.outlinedButtonColors(containerColor = palette.accent, contentColor = palette.onAccent)
                            } else {
                                ButtonDefaults.outlinedButtonColors(contentColor = palette.text)
                            }
                        ) {
                            Text(item.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.custom_wallpaper), color = palette.mutedText, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onUploadPhoto) { Text(stringResource(R.string.upload_photo)) }
                if (hasWallpaper) {
                    OutlinedButton(onClick = onResetPhoto) { Text(stringResource(R.string.reset_photo)) }
                }
            }
        }

        // Language Selector
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, palette.border, RoundedCornerShape(16.dp))
                .background(palette.surface, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(stringResource(R.string.language_section), color = palette.text, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("in" to "Indonesia", "ja" to "日本語", "en" to "English").forEach { (code, label) ->
                    OutlinedButton(onClick = { onRequestLanguage(code) }, modifier = Modifier.weight(1f)) {
                        Text(label, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }

        // Scan Filters & Sleep Timer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, palette.border, RoundedCornerShape(16.dp))
                .background(palette.surface, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.scan_filters), color = palette.text, fontWeight = FontWeight.Bold)
                TextButton(onClick = onOpenSleepTimer) {
                    Text(sleepRemainingSec?.let { formatSec(it) } ?: stringResource(R.string.sleep_timer))
                }
            }
            OutlinedTextField(
                value = minDurStr,
                onValueChange = { minDurStr = it },
                label = { Text(stringResource(R.string.min_duration_sec)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = minSizeStr,
                onValueChange = { minSizeStr = it },
                label = { Text(stringResource(R.string.min_size_kb)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = {
                onRequestFilters(
                    ScanFilterConfig(
                        minDurationSec = minDurStr.toIntOrNull()?.coerceAtLeast(0) ?: 60,
                        minSizeKb = minSizeStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 75.0
                    )
                )
            }) {
                Text(stringResource(R.string.apply_filters))
            }
        }

        // Developer Info Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, palette.border, RoundedCornerShape(16.dp))
                .background(palette.surface, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.dev_photo),
                contentDescription = "ARDY LASRO GANDA SIHOMBING",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.5.dp, palette.border, RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(stringResource(R.string.developer_info), color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("ARDY LASRO GANDA SIHOMBING", color = palette.text, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                Text("GitHub: ArdyProject", color = palette.mutedText, fontSize = 12.sp)
                Text("ardysihombing2006@gmail.com", color = palette.mutedText, fontSize = 12.sp)
                Text("com.funmusic.ardy · 1.0_2026.ArdyMusicFun", color = palette.mutedText, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun SleepTimerDialog(
    remainingSec: Int?,
    palette: MangaPalette,
    onStart: (Int) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    var customMinutes by remember { mutableStateOf("20") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sleep_timer), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = remainingSec?.let { formatSec(it) } ?: "00:00",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.accent
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 15, 30).forEach { mins ->
                        OutlinedButton(onClick = { onStart(mins) }) { Text("${mins}m") }
                    }
                }
                OutlinedTextField(
                    value = customMinutes,
                    onValueChange = { customMinutes = it },
                    label = { Text(stringResource(R.string.sleep_custom_min)) },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = { onStart(customMinutes.toIntOrNull()?.coerceAtLeast(1) ?: 15) }) {
                Text(stringResource(R.string.sleep_start))
            }
        },
        dismissButton = {
            if (remainingSec != null) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.sleep_cancel)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.confirm_no)) }
            }
        }
    )
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(totalSec / 60L, totalSec % 60L)
}

private fun formatSec(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return "%02d:%02d".format(s / 60, s % 60)
}
