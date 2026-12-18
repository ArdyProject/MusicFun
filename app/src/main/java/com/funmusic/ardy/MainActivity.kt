package com.funmusic.ardy

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.funmusic.ardy.data.AppThemeId
import com.funmusic.ardy.data.ScanFilterConfig
import com.funmusic.ardy.service.MusicFunPlaybackService
import com.funmusic.ardy.ui.screens.MusicFunApp
import com.google.common.util.concurrent.ListenableFuture
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var mediaController by mutableStateOf<MediaController?>(null)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var hasAudioPermission by mutableStateOf(false)
    private var openPlayerFromNotif by mutableStateOf(false)
    private var previousCrashLog by mutableStateOf<String?>(null)

    private val prefs by lazy { getSharedPreferences("musicfun_prefs", Context.MODE_PRIVATE) }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasAudioPermission = grants.values.any { it } || checkAudioPermission()
    }

    override fun attachBaseContext(newBase: Context) {
        val sp = newBase.getSharedPreferences("musicfun_prefs", Context.MODE_PRIVATE)
        val langCode = sp.getString("lang", null)
        if (!langCode.isNullOrBlank()) {
            val locale = Locale(langCode)
            Locale.setDefault(locale)
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            val localizedContext = newBase.createConfigurationContext(config)
            super.attachBaseContext(localizedContext)
        } else {
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Crash guard: save stacktrace if unexpected error happens so user is never left blind
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                prefs.edit().putString("last_crash", throwable.stackTraceToString().take(2000)).commit()
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }

        previousCrashLog = prefs.getString("last_crash", null)
        hasAudioPermission = checkAudioPermission()
        openPlayerFromNotif = intent?.getBooleanExtra("OPEN_PLAYER", false) == true

        val savedTheme = runCatching {
            AppThemeId.valueOf(prefs.getString("theme", AppThemeId.LIGHT.name) ?: AppThemeId.LIGHT.name)
        }.getOrDefault(AppThemeId.LIGHT)
        val savedWallpaper = prefs.getString("wallpaper", null)
        val savedFilters = ScanFilterConfig(
            minDurationSec = prefs.getInt("min_dur", 60),
            minSizeKb = prefs.getFloat("min_size", 75f).toDouble()
        )

        setContent {
            // Request runtime permissions safely AFTER Compose UI attaches
            LaunchedEffect(Unit) {
                if (!hasAudioPermission) {
                    runCatching { requestStoragePermissions() }
                }
            }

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
                    val normalized = if (langTag == "in") "in" else langTag
                    prefs.edit().putString("lang", normalized).apply()
                    recreate()
                },
                onRequestPermission = { runCatching { requestStoragePermissions() } }
            )

            previousCrashLog?.let { logText ->
                AlertDialog(
                    onDismissRequest = {
                        prefs.edit().remove("last_crash").apply()
                        previousCrashLog = null
                    },
                    title = { Text("Diagnostic Log") },
                    text = { Text(logText.take(600)) },
                    confirmButton = {
                        Button(onClick = {
                            prefs.edit().remove("last_crash").apply()
                            previousCrashLog = null
                        }) {
                            Text("OK")
                        }
                    }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        hasAudioPermission = checkAudioPermission()
        runCatching {
            val sessionToken = SessionToken(this, ComponentName(this, MusicFunPlaybackService::class.java))
            val future = MediaController.Builder(this, sessionToken).buildAsync()
            controllerFuture = future
            future.addListener({
                mediaController = runCatching { future.get() }.getOrNull()
            }, ContextCompat.getMainExecutor(this))
        }
    }

    override fun onStop() {
        controllerFuture?.let {
            runCatching { MediaController.releaseFuture(it) }
        }
        controllerFuture = null
        mediaController = null
        super.onStop()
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
}
