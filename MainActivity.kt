package com.sur.musicplayer

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.UUID
import android.util.Base64
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import java.util.concurrent.Executor

private val SurGreen = Color(0xFF1DB954)
private val SurBackground = Color(0xFF090909)
private val SurSurface = Color(0xFF181818)

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            if (future.isDone && !future.isCancelled) {
                try { setContent { SurApp(future.get()) } } catch (_: Exception) { setContent { SurUnavailable() } }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onDestroy()
    }
}

@Composable
private fun SurUnavailable() {
    MaterialTheme(colorScheme = darkColorScheme(primary = SurGreen, background = SurBackground, surface = SurSurface)) {
        Box(Modifier.fillMaxSize().background(SurBackground), contentAlignment = Alignment.Center) {
            Text("Sur couldn't connect to its playback service. Please restart the app.", color = Color.White)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SurApp(player: MediaController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val database = remember { SurDatabase.get(context) }
    val scope = rememberCoroutineScope()
    val storedTracks by database.tracks().observeAll().collectAsState(initial = emptyList())
    val tracks = remember(storedTracks) { storedTracks.map { entity ->
        MusicTrack(entity.id, Uri.parse(entity.uri), entity.title, entity.artist, entity.album,
            entity.durationMs, entity.artworkBase64?.let { Base64.decode(it, Base64.DEFAULT) }, entity.lyricsText)
    } }
    var showLyrics by remember { mutableStateOf(false) }
    var lyricsText by remember { mutableStateOf("") }
    var lyricLines by remember { mutableStateOf<List<LyricLine>>(emptyList()) }
    var lyricsTrackId by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableStateOf("Home") }
    var showNowPlaying by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var currentTitle by remember { mutableStateOf(player.mediaMetadata.title?.toString().orEmpty()) }
    var currentArtist by remember { mutableStateOf(player.mediaMetadata.artist?.toString().orEmpty()) }
    var currentArtwork by remember { mutableStateOf(player.mediaMetadata.artworkData) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var shuffle by remember { mutableStateOf(player.shuffleModeEnabled) }
    var repeat by remember { mutableIntStateOf(player.repeatMode) }
    var showQueue by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentTitle = mediaItem?.mediaMetadata?.title?.toString().orEmpty()
                currentArtist = mediaItem?.mediaMetadata?.artist?.toString().orEmpty()
                currentArtwork = mediaItem?.mediaMetadata?.artworkData
                duration = player.duration.coerceAtLeast(0L)
                position = player.currentPosition.coerceAtLeast(0L)
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                duration = player.duration.coerceAtLeast(0L)
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { shuffle = shuffleModeEnabled }
            override fun onRepeatModeChanged(repeatMode: Int) { repeat = repeatMode }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player) {
        while (true) {
            if (player.isCurrentMediaItemLive.not()) {
                position = player.currentPosition.coerceAtLeast(0L)
                duration = player.duration.coerceAtLeast(0L)
            }
            kotlinx.coroutines.delay(500)
        }
    }

    val lyricsImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) { }
            val text = try { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } } catch (_: Exception) { null }
            val id = player.currentMediaItem?.mediaId
            if (!text.isNullOrBlank() && id != null) {
                scope.launch {
                    database.tracks().saveLyrics(id, text)
                    lyricsText = text
                    lyricLines = LyricsParser.parse(text)
                    lyricsTrackId = id
                    showLyrics = true
                }
            }
        }
    }

    LaunchedEffect(player.currentMediaItemIndex, player.currentMediaItem?.mediaId) {
        val id = player.currentMediaItem?.mediaId
        lyricsTrackId = id
        val saved = if (id != null) database.tracks().get(id)?.lyricsText else null
        lyricsText = saved.orEmpty()
        lyricLines = saved?.let { LyricsParser.parse(it) }.orEmpty()
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val imported = mutableListOf<MusicTrack>()
        uris.forEach { uri ->
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Unknown title"
                val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "Unknown artist"
                val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "Unknown album"
                val length = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val artwork = retriever.embeddedPicture
                val embeddedLyrics = try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes().let { if (it.size > 8 * 1024 * 1024) it.copyOf(8 * 1024 * 1024) else it }
                        EmbeddedLyricsReader.readId3v2(bytes)
                    }
                } catch (_: Exception) { null }
                if (tracks.none { it.uri == uri } && imported.none { it.uri == uri }) {
                    imported.add(MusicTrack(UUID.randomUUID().toString(), uri, title, artist, album, length, artwork, embeddedLyrics))
                }
            } catch (_: Exception) {
                // Unsupported or unreadable documents are skipped without stopping the import batch.
            } finally { retriever.release() }
        }
        if (imported.isNotEmpty()) {
            database.tracks().upsertAll(imported.map { track ->
                TrackEntity(track.id, track.uri.toString(), track.title, track.artist, track.album,
                    track.durationMs, track.artworkData?.let { Base64.encodeToString(it, Base64.NO_WRAP) }, track.lyricsText)
            })
        }
    }

    fun playTrack(index: Int) {
        val items = tracks.map { track ->
            MediaItem.Builder().setMediaId(track.id).setUri(track.uri).setMediaMetadata(
                MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album)
                    .setArtworkData(track.artworkData, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
            ).build()
        }
        player.setMediaItems(items, index, 0L)
        player.prepare()
        player.play()
        showNowPlaying = true
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = SurGreen, onPrimary = Color.Black, background = SurBackground,
        surface = SurSurface, onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(containerColor = SurBackground, bottomBar = {
            if (!showNowPlaying) NavigationBar(containerColor = Color(0xFF101010), contentColor = Color.White) {
                listOf("Home" to Icons.Default.LibraryMusic, "Your Library" to Icons.Default.FolderOpen).forEach { (label, icon) ->
                    NavigationBarItem(selected = selectedTab == label, onClick = { selectedTab = label },
                        icon = { Icon(icon, null) }, label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = SurGreen, indicatorColor = Color(0xFF243329)))
                }
            }
        }) { padding ->
            if (showLyrics) {
                SynchronizedLyricsScreen(
                    lines = lyricLines, positionMs = position, onBack = { showLyrics = false },
                    onSeek = { player.seekTo(it) }, onImport = { lyricsImportLauncher.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream")) }
                )
            } else if (showNowPlaying) {
                NowPlayingScreen(
                    title = currentTitle.ifBlank { "Nothing playing" }, artist = currentArtist.ifBlank { "Choose a song from your library" }, artworkData = currentArtwork,
                    playing = isPlaying, position = position, duration = duration,
                    shuffle = shuffle, repeatMode = repeat,
                    onBack = { showNowPlaying = false }, onPlayPause = { if (player.isPlaying) player.pause() else player.play() },
                    onPrevious = { player.seekToPreviousMediaItem() }, onNext = { player.seekToNextMediaItem() },
                    onSeek = { player.seekTo(it) }, onShuffle = { player.shuffleModeEnabled = !player.shuffleModeEnabled },
                    onRepeat = { player.repeatMode = when (player.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF } },
                    onQueue = { showQueue = true },
                    onLyrics = { showLyrics = true },
                    onImportLyrics = { lyricsImportLauncher.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream")) }
                )
            } else {
                Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(22.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("SUR", color = SurGreen, fontSize = 27.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                            Text("YOUR MUSIC. YOUR WORLD.", color = Color.LightGray, fontSize = 9.sp, letterSpacing = 1.6.sp)
                        }
                        FilledIconButton(onClick = { importLauncher.launch(arrayOf("audio/*")) }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = SurGreen, contentColor = Color.Black)) {
                            Icon(Icons.Default.Add, contentDescription = "Import music")
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    Text(if (selectedTab == "Home") "Good evening" else "Your Library", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    Text(if (tracks.isEmpty()) "Your music, all in one place." else "${tracks.size} ${if (tracks.size == 1) "song" else "songs"} in your collection", color = Color.Gray, fontSize = 13.sp)
                    Spacer(Modifier.height(20.dp))
                    if (tracks.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.FolderOpen, null, tint = SurGreen, modifier = Modifier.size(58.dp))
                                Spacer(Modifier.height(16.dp))
                                Text("Bring your music to Sur", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(7.dp))
                                Text("Manually select MP3 files from your phone.", color = Color.Gray, fontSize = 13.sp)
                                Spacer(Modifier.height(18.dp))
                                Button(onClick = { importLauncher.launch(arrayOf("audio/*")) }, colors = ButtonDefaults.buttonColors(containerColor = SurGreen, contentColor = Color.Black)) {
                                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(7.dp)); Text("Import music", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Recently added", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { importLauncher.launch(arrayOf("audio/*")) }) { Text("Add music", color = SurGreen) }
                        }
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            items(tracks, key = { it.id }) { track ->
                                Row(Modifier.fillMaxWidth().clickable { playTrack(tracks.indexOf(track)) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(48.dp).background(Color(0xFF292929), RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.LibraryMusic, null, tint = SurGreen, modifier = Modifier.size(24.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                        Text(track.artist, color = Color.Gray, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (currentTitle == track.title && isPlaying) Icon(Icons.Default.PlayArrow, null, tint = SurGreen)
                                }
                            }
                        }
                    }
                    if (player.mediaItemCount > 0) {
                        Surface(color = Color(0xFF242424), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { showNowPlaying = true }) {
                            Column {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(currentTitle.ifBlank { "Now playing" }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(currentArtist, color = Color.Gray, fontSize = 11.sp)
                                    }
                                    IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White)
                                    }
                                    IconButton(onClick = { player.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, null, tint = Color.White) }
                                }
                                LinearProgressIndicator(progress = { if (duration > 0) position.toFloat() / duration else 0f }, modifier = Modifier.fillMaxWidth().height(2.dp), color = SurGreen, trackColor = Color.Transparent)
                            }
                        }
                    }
                }
            }
        }
        if (showQueue) {
            AlertDialog(
                onDismissRequest = { showQueue = false },
                title = { Text("Up next") },
                text = {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items((0 until player.mediaItemCount).toList()) { index ->
                            val item = player.getMediaItemAt(index)
                            Row(Modifier.fillMaxWidth().clickable {
                                player.seekToDefaultPosition(index)
                                player.play()
                                showQueue = false
                            }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${index + 1}.", color = Color.Gray, modifier = Modifier.width(30.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.mediaMetadata.title?.toString() ?: "Unknown title", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.mediaMetadata.artist?.toString() ?: "Unknown artist", color = Color.Gray, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showQueue = false }) { Text("Close", color = SurGreen) } },
                containerColor = SurSurface,
                titleContentColor = Color.White,
                textContentColor = Color.White
            )
        }
    }
}

@Composable
private fun NowPlayingScreen(
    title: String, artist: String, artworkData: ByteArray?, playing: Boolean, position: Long, duration: Long,
    shuffle: Boolean, repeatMode: Int, onBack: () -> Unit, onPlayPause: () -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onSeek: (Long) -> Unit,
    onShuffle: () -> Unit, onRepeat: () -> Unit, onQueue: () -> Unit, onLyrics: () -> Unit, onImportLyrics: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(SurBackground).padding(horizontal = 24.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("NOW PLAYING", color = Color.Gray, fontSize = 10.sp, letterSpacing = 2.sp)
                Text("SUR PLAYER", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = onQueue) { Icon(Icons.Default.QueueMusic, "Queue", tint = Color.White) }
        }
        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val artworkBitmap = remember(artworkData) {
                artworkData?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            }
            if (artworkBitmap != null) {
                Image(bitmap = artworkBitmap, contentDescription = "Album artwork", modifier = Modifier.fillMaxWidth().aspectRatio(1f), contentScale = ContentScale.Crop)
            } else {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color(0xFF202820), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("SUR", color = SurGreen, fontSize = 66.sp, fontWeight = FontWeight.Black, letterSpacing = 8.sp)
                        Text("YOUR MUSIC. YOUR WORLD.", color = Color.LightGray, fontSize = 9.sp, letterSpacing = 2.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(artist, color = Color.Gray, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = {}) { Icon(Icons.Default.FavoriteBorder, "Add to favourites", tint = Color.LightGray) }
        }
        Spacer(Modifier.height(18.dp))
        Slider(value = if (duration > 0) position.coerceIn(0L, duration).toFloat() else 0f,
            onValueChange = { onSeek(it.toLong()) }, valueRange = 0f..(duration.coerceAtLeast(1L).toFloat()),
            colors = SliderDefaults.colors(thumbColor = SurGreen, activeTrackColor = SurGreen, inactiveTrackColor = Color(0xFF444444)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(position), color = Color.Gray, fontSize = 11.sp)
            Text(formatTime(duration), color = Color.Gray, fontSize = 11.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onShuffle) { Icon(Icons.Default.Shuffle, "Shuffle", tint = if (shuffle) SurGreen else Color.Gray) }
            IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp)) { Icon(Icons.Default.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(36.dp)) }
            FilledIconButton(onClick = onPlayPause, modifier = Modifier.size(68.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black)) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", modifier = Modifier.size(38.dp))
            }
            IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) { Icon(Icons.Default.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(36.dp)) }
            IconButton(onClick = onRepeat) { Icon(Icons.Default.Repeat, "Repeat", tint = if (repeatMode != Player.REPEAT_MODE_OFF) SurGreen else Color.Gray) }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onLyrics) { Icon(Icons.Default.Lyrics, null, tint = SurGreen); Spacer(Modifier.width(6.dp)); Text("Lyrics", color = SurGreen) }
            TextButton(onClick = onImportLyrics) { Icon(Icons.Default.UploadFile, null, tint = Color.LightGray); Spacer(Modifier.width(6.dp)); Text("Import .LRC", color = Color.LightGray) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SynchronizedLyricsScreen(
    lines: List<LyricLine>, positionMs: Long, onBack: () -> Unit, onSeek: (Long) -> Unit, onImport: () -> Unit
) {
    val hasTimestamps = lines.zipWithNext().any { (a, b) -> b.timeMs > a.timeMs }
    val currentIndex = if (hasTimestamps) lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0) else -1
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(currentIndex, lines.size) {
        if (hasTimestamps && lines.isNotEmpty()) listState.animateScrollToItem(currentIndex.coerceAtLeast(0))
    }
    Column(Modifier.fillMaxSize().background(SurBackground).padding(horizontal = 22.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back", tint = Color.White) }
            Text("LYRICS", color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onImport) { Text("Import", color = SurGreen) }
        }
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Lyrics, null, tint = SurGreen, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.height(14.dp))
                    Text("No synchronized lyrics yet", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Import an .LRC file for this song", color = Color.Gray, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onImport, colors = ButtonDefaults.buttonColors(containerColor = SurGreen, contentColor = Color.Black)) { Text("Choose LRC file") }
                }
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 120.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                items(lines.size) { index ->
                    val line = lines[index]
                    val active = hasTimestamps && index == currentIndex
                    Text(line.text.ifBlank { "♪" }, modifier = Modifier.fillMaxWidth().clickable { onSeek(line.timeMs) }.padding(vertical = 5.dp),
                        color = if (active) SurGreen else Color(0xFF777777),
                        fontSize = if (active) 27.sp else 21.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        lineHeight = if (active) 35.sp else 29.sp)
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
