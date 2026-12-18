package com.funmusic.ardy

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.funmusic.ardy.data.AppThemeId
import com.funmusic.ardy.data.ScanFilterConfig
import com.funmusic.ardy.service.MusicFunPlaybackService
import com.funmusic.ardy.ui.screens.MusicFunApp

class MainActivity : AppCompatActivity() {
    private var mediaController by mutableStateOf<MediaController?>(null)
    private var hasAudioPermission by mutableStateOf(false)
    private var openPlayerFromNotif by mutableStateOf(false)

    private val prefs by lazy { getSharedPreferences("musicfun_prefs", Context.MODE_PRIVATE) }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasAudioPermission = grants.values.any { it } || checkAudioPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasAudioPermission = checkAudioPermission()
        openPlayerFromNotif = intent?.getBooleanExtra("OPEN_PLAYER", false) == true

        val sessionToken = SessionToken(this, ComponentName(this, MusicFunPlaybackService::class.java))
        val controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture.addListener({
            mediaController = runCatching { controllerFuture.get() }.getOrNull()
        }, ContextCompat.getMainExecutor(this))

        if (!hasAudioPermission) {
            requestStoragePermissions()
        }

        val savedTheme = runCatching {
            AppThemeId.valueOf(prefs.getString("theme", AppThemeId.LIGHT.name) ?: AppThemeId.LIGHT.name)
        }.getOrDefault(AppThemeId.LIGHT)
        val savedWallpaper = prefs.getString("wallpaper", null)
        val savedFilters = ScanFilterConfig(
            minDurationSec = prefs.getInt("min_dur", 60),
            minSizeKb = prefs.getFloat("min_size", 75f).toDouble()
        )

        setContent {
            MusicFunApp(
                controller = mediaController,
                hasAudioPermission = hasAudioPermission,
                initialOpenPlayer = openPlayerFromNotif,
                savedTheme = savedTheme,
                savedWallpaperUri = savedWallpaper,
                savedFilters = savedFilters,
                onSaveTheme = { prefs.edit().putString("theme", it.name).apply() },
                onSaveWallpaper = { prefs.edit().putString("wallpaper", it).apply() },
                onSaveFilters = {
                    prefs.edit()
                        .putInt("min_dur", it.minDurationSec)
                        .putFloat("min_size", it.minSizeKb.toFloat())
                        .apply()
                },
                onChangeLanguage = { langTag ->
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(langTag))
                    recreate()
                },
                onRequestPermission = { requestStoragePermissions() }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("OPEN_PLAYER", false)) {
            openPlayerFromNotif = true
        }
    }

    private fun checkAudioPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestStoragePermissions() {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= 33) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    override fun onDestroy() {
        mediaController?.release()
        mediaController = null
        super.onDestroy()
    }
}
