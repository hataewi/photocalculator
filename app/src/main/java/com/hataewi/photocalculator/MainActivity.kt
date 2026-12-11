package com.hataewi.photocalculator

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hataewi.photocalculator.settings.AppPrefs
import com.hataewi.photocalculator.ui.MeterScreen
import com.hataewi.photocalculator.ui.MeterSession
import com.hataewi.photocalculator.ui.PermissionScreen
import com.hataewi.photocalculator.ui.SettingsSheet
import com.hataewi.photocalculator.ui.theme.PhotoCalculatorTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The camera preview runs edge to edge; the panel insets itself instead.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val prefs = AppPrefs(this)
        if (!prefs.languageInitialised) applyLanguage(prefs, AppPrefs.DEFAULT_LANGUAGE)
        setContent {
            PhotoCalculatorTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppRoot(prefs)
                }
            }
        }
    }
}

/** Applies a per-app language through AppCompat (works below Android 13 too). */
fun applyLanguage(prefs: AppPrefs, code: String) {
    prefs.language = code
    val locales = if (code == AppPrefs.SYSTEM_LANGUAGE) {
        LocaleListCompat.getEmptyLocaleList()
    } else {
        LocaleListCompat.forLanguageTags(code)
    }
    AppCompatDelegate.setApplicationLocales(locales)
}

@Composable
fun AppRoot(prefs: AppPrefs) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    var hasPermission by remember { mutableStateOf(hasCameraPermission(context)) }
    var showSettings by remember { mutableStateOf(false) }
    val session = remember { MeterSession(context, prefs) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
    }

    DisposableEffect(Unit) {
        onDispose { session.detach() }
    }

    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = hasCameraPermission(context)
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    if (hasPermission) {
        MeterScreen(
            session = session,
            prefs = prefs,
            onOpenSettings = { showSettings = true },
        )
    } else {
        PermissionScreen(
            onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + context.packageName),
                    ),
                )
            },
        )
    }

    if (showSettings) {
        SettingsSheet(
            prefs = prefs,
            onPrefsChanged = { session.refreshFromPrefs() },
            onResetMeter = { session.clearLocks() },
            onDismiss = { showSettings = false },
        )
    }
}

private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
