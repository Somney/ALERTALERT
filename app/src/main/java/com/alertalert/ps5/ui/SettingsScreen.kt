package com.alertalert.ps5.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.data.SettingsStore
import com.alertalert.ps5.model.Region
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.alertalert.ps5.service.Notifier

@SuppressLint("BatteryLife")
@Composable
fun SettingsScreen(
    settings: Settings,
    onSettings: (Settings) -> Unit,
    onLocation: suspend (String) -> String?,
    requestNotifications: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val miles = settings.region.usesMiles
    val currency = if (settings.region == Region.US) "USD" else "CAD"
    var postal by remember(settings.postalCode) { mutableStateOf(prettyPostal(settings.postalCode)) }
    var locError by remember { mutableStateOf<String?>(null) }
    var radius by remember(settings.radiusKm, miles) {
        mutableStateOf(fmt(if (miles) settings.radiusKm / KM_PER_MI else settings.radiusKm))
    }
    var interval by remember(settings.intervalSec) { mutableStateOf(settings.intervalSec.toString()) }
    var digital by remember(settings.msrpDigital) { mutableStateOf(fmt(settings.msrpDigital)) }
    var disc by remember(settings.msrpDisc) { mutableStateOf(fmt(settings.msrpDisc)) }
    var pro by remember(settings.msrpPro) { mutableStateOf(fmt(settings.msrpPro)) }
    var allowance by remember(settings.bundleAllowance) { mutableStateOf(fmt(settings.bundleAllowance)) }

    val pm = context.getSystemService(PowerManager::class.java)
    val exempt = pm.isIgnoringBatteryOptimizations(context.packageName)

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section("Location") {
            Text("${settings.place} · ${settings.region.label}", style = MaterialTheme.typography.bodyMedium)
            Field("Postal code or ZIP", postal, { postal = it; locError = null })
            locError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(onClick = {
                scope.launch { locError = onLocation(postal) }
            }) { Text("Change location") }
            Text(
                "Moving to another country switches the stores and base prices to that country's.",
                style = MaterialTheme.typography.bodySmall,
            )
            Field(if (miles) "Pickup radius (miles)" else "Pickup radius (km)", radius, { radius = it }, number = true)
        }
        Section("Base retail prices ($currency)") {
            Field("PS5 Digital", digital, { digital = it }, number = true)
            Field("PS5 Disc", disc, { disc = it }, number = true)
            Field("PS5 Pro", pro, { pro = it }, number = true)
            Field("Allow official bundles up to + \$", allowance, { allowance = it }, number = true)
            Text("Alerts fire only when the retailer itself sells it at or under base price + this allowance.",
                style = MaterialTheme.typography.bodySmall)
        }
        Section("Speed") {
            Field("Check every (seconds, min ${SettingsStore.MIN_INTERVAL})", interval, { interval = it }, number = true)
            Toggle("Keep CPU awake while watching (most reliable)", settings.keepAwake) {
                onSettings(settings.copy(keepAwake = it))
            }
            Toggle("Alert even when a source shows no price", settings.alertUnknownPrice) {
                onSettings(settings.copy(alertUnknownPrice = it))
            }
        }
        Button(onClick = {
            onSettings(
                settings.copy(
                    radiusKm = radius.toDoubleOrNull()?.let { if (miles) it * KM_PER_MI else it } ?: settings.radiusKm,
                    intervalSec = (interval.toIntOrNull() ?: settings.intervalSec).coerceAtLeast(SettingsStore.MIN_INTERVAL),
                    msrpDigital = digital.toDoubleOrNull() ?: settings.msrpDigital,
                    msrpDisc = disc.toDoubleOrNull() ?: settings.msrpDisc,
                    msrpPro = pro.toDoubleOrNull() ?: settings.msrpPro,
                    bundleAllowance = allowance.toDoubleOrNull() ?: settings.bundleAllowance,
                ),
            )
        }, modifier = Modifier.fillMaxWidth()) { Text("Save") }

        Section("Make alerts reliable") {
            Text(
                if (exempt) "Battery optimization is off for this app. Good."
                else "Android may pause the app to save battery. Allow it to run in the background:",
                style = MaterialTheme.typography.bodySmall,
            )
            if (!exempt) {
                OutlinedButton(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                        )
                    }
                }) { Text("Allow background running") }
            }
            if (!Notifier.canPost(context)) {
                OutlinedButton(onClick = requestNotifications) { Text("Allow notifications") }
            }
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                            .putExtra(AndroidSettings.EXTRA_CHANNEL_ID, Notifier.CHANNEL_RESTOCK),
                    )
                }
            }) { Text("Alert sound & Do Not Disturb") }
            OutlinedButton(onClick = { Notifier.test(context, settings) }) { Text("Send a test alert") }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, number: Boolean = false) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = value, onCheckedChange = onChange)
    }
}

private const val KM_PER_MI = 1.609344

private fun fmt(d: Double): String = if (d % 1.0 == 0.0) d.toInt().toString() else String.format(java.util.Locale.US, "%.2f", d)
