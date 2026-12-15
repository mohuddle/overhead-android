package io.github.mohuddle.overhead

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mohuddle.overhead.sky.notificationsDenied
import io.github.mohuddle.overhead.ui.OverheadScreen
import io.github.mohuddle.overhead.ui.OverheadViewModel
import io.github.mohuddle.overhead.ui.theme.OverheadTheme

class MainActivity : ComponentActivity() {
    private lateinit var model: OverheadViewModel

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val permanentlyDenied = !granted &&
            Build.VERSION.SDK_INT >= 33 &&
            !ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        model.setNotifyDenied(!granted, permanentlyDenied = permanentlyDenied)
    }

    private val locationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            model.readDevice()
        } else {
            val permanentlyDenied =
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    this,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                ) && !ActivityCompat.shouldShowRequestPermissionRationale(
                    this,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            model.denyDevice(permanentlyDenied = permanentlyDenied)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[OverheadViewModel::class.java]
        refreshNotificationPermission()
        setContent {
            val darkTheme = isSystemInDarkTheme()
            DisposableEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                onDispose {}
            }
            OverheadTheme(darkTheme = darkTheme) {
                var draft by rememberSaveable { mutableStateOf("") }
                val state by model.screen.collectAsStateWithLifecycle()
                OverheadScreen(
                    state = state,
                    draft = draft,
                    onDraft = { draft = it },
                    onSet = { model.set(draft) },
                    onDevice = ::askDevice,
                    onWatch = { model.toggleWatch(::askNotifications) },
                    onNotify = { model.toggleNotify(::askNotifications) },
                    onClear = {
                        draft = ""
                        model.clear()
                    },
                    onRing = model::ring,
                    onRow = ::openRow,
                    onRefresh = model::refresh,
                    onOpenSettings = ::openAppSettings,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshNotificationPermission()
    }

    private fun refreshNotificationPermission() {
        val denied = notificationsDenied(
            Build.VERSION.SDK_INT,
            granted(Manifest.permission.POST_NOTIFICATIONS),
        )
        model.setNotifyDenied(denied, permanentlyDenied = if (!denied) false else null)
    }

    private fun askDevice() {
        val fine = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = granted(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine || coarse) {
            model.readDevice()
        } else {
            locationPermission.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        }
    }

    private fun granted(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun askNotifications() {
        val denied = notificationsDenied(
            Build.VERSION.SDK_INT,
            granted(Manifest.permission.POST_NOTIFICATIONS),
        )
        model.setNotifyDenied(denied)
        if (denied) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Couldn't open app settings.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openRow(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" || uri.host != "globe.adsbexchange.com") return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                this,
                "No browser available to open ADS-B Exchange.",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}
