package com.funmusic.ardy.data

import android.net.Uri

data class AudioTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val folderName: String,
    val folderPath: String,
    val filePath: String,
    val contentUri: Uri,
    val durationMs: Long,
    val sizeBytes: Long,
    val lrcPath: String? = null
)

data class LrcLine(
    val timeMs: Long,
    val text: String
)

data class ScanFilterConfig(
    val minDurationSec: Int = 60,
    val minSizeKb: Double = 75.0
)

enum class AppThemeId(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System"),
    GRAD_BLACK("Hitam"),
    GRAD_BLUE("Biru"),
    GRAD_ICE_BLUE("Ice Blue"),
    GRAD_NAVY("Navy"),
    GRAD_RED("Merah"),
    GRAD_YELLOW("Kuning"),
    GRAD_GREEN("Hijau"),
    GRAD_PURPLE("Purple"),
    GRAD_BROWN("Brown")
}
