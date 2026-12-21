package com.sur.musicplayer

import android.net.Uri

data class MusicTrack(
    val id: String,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String = "Unknown album",
    val durationMs: Long = 0L,
    val artworkData: ByteArray? = null,
    val lyricsText: String? = null
)
