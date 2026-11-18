@file:OptIn(ExperimentalMaterial3Api::class)

package com.alertalert.ps5.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alertalert.ps5.data.CustomUrl
import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.data.SettingsStore
import com.alertalert.ps5.engine.Monitor
import com.alertalert.ps5.model.Region
import com.alertalert.ps5.net.AndroidFetcher
import com.alertalert.ps5.net.LocationLookup
import com.alertalert.ps5.service.Notifier
import com.alertalert.ps5.service.MonitorService
import com.alertalert.ps5.sources.ProductPageSource
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var store: SettingsStore
    private var settings by mutableStateOf(Settings())

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = SettingsStore(this)
        settings = store.load()
        Notifier.useMiles = settings.region.usesMiles
        Monitor.init(this)
        handleShare(intent)
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)

        setContent {
            AppTheme {
                if (!settings.onboarded) {
                    Scaffold { pad ->
                        Box(Modifier.padding(pad)) { OnboardingScreen(onDone = ::applyLocation) }
                    }
                    return@AppTheme
                }
                val snapshot by Monitor.snapshot.collectAsStateWithLifecycle()
                val checking by Monitor.checking.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val tabs = listOf("Stock" to Icons.Default.Home, "Sources" to Icons.AutoMirrored.Filled.List, "Settings" to Icons.Default.Settings)

                Scaffold(
                    topBar = { TopAppBar(title = { Text("PS5 Restock · ${settings.place}") }) },
                    bottomBar = {
                        NavigationBar {
                            tabs.forEachIndexed { i, (label, icon) ->
                                NavigationBarItem(
                                    selected = tab == i, onClick = { tab = i },
                                    icon = { Icon(icon, contentDescription = null) }, label = { Text(label) },
                                )
                            }
                        }
                    },
                ) { pad ->
                    Box(Modifier.padding(pad)) {
                        when (tab) {
                            0 -> StockScreen(
                                snapshot = snapshot, settings = settings, checking = checking,
                                onMonitoring = { on ->
                                    if (on) MonitorService.start(this@MainActivity) else MonitorService.stop(this@MainActivity)
                                    settings = store.load()
                                },
                                onCheckNow = { scope.launch { Monitor.checkNow(this@MainActivity, force = true) } },
                                onSettings = ::updateSettings,
                                openUrl = { openExternal(this@MainActivity, it) },
                            )
                            1 -> SourcesScreen(
                                sources = Monitor.sourceList(this@MainActivity), snapshot = snapshot, settings = settings,
                                onSettings = ::updateSettings,
                                openInApp = { BrowserActivity.open(this@MainActivity, it) },
                            )
                            else -> SettingsScreen(
                                settings = settings, onSettings = ::updateSettings,
                                onLocation = ::applyLocation,
                                requestNotifications = {
                                    if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        settings = store.load()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /**
     * Sets the user's location from a postal code / ZIP. Returns an error message, or null on
     * success. Changing country switches stores and base prices to that country's.
     */
    private suspend fun applyLocation(code: String): String? {
        val region = Region.detect(code) ?: return "Enter a Canadian postal code (A1A 1A1) or a US ZIP (12345)"
        val place = LocationLookup.lookup(AndroidFetcher(this), region, code)
        val old = store.load()
        val next = old.withLocation(code, place?.label ?: prettyPostal(Region.normalize(code)))
        store.save(next)
        if (next.postalCode != old.postalCode || next.region != old.region) Monitor.reset(this)
        settings = store.load()
        Notifier.useMiles = settings.region.usesMiles
        return null
    }

    private fun updateSettings(next: Settings) {
        store.save(next.copy(monitoring = store.load().monitoring))
        settings = store.load()
    }

    /** Sharing a product link from Chrome (or any app) adds it to the watch list. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val url = Regex("https?://\\S+").find(text)?.value ?: return
        store.update { s -> if (s.customUrls.any { it.url == url }) s else s.copy(customUrls = s.customUrls + CustomUrl(url)) }
        settings = store.load()
        Toast.makeText(this, "Watching ${ProductPageSource.retailerFor(url)} page", Toast.LENGTH_LONG).show()
    }
}
