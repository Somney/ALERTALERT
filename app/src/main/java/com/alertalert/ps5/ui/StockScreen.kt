@file:OptIn(ExperimentalMaterial3Api::class)

package com.alertalert.ps5.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.engine.AlertPolicy
import com.alertalert.ps5.engine.Cell
import com.alertalert.ps5.engine.Summary
import com.alertalert.ps5.engine.Verdict
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.Ps5Model
import com.alertalert.ps5.model.Snapshot
import com.alertalert.ps5.model.SourceState
import com.alertalert.ps5.service.Notifier

@Composable
fun StockScreen(
    snapshot: Snapshot,
    settings: Settings,
    checking: Boolean,
    onMonitoring: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
    onSettings: (Settings) -> Unit,
    openUrl: (String) -> Unit,
) {
    val hits = snapshot.offers.filter { AlertPolicy.isHit(it, settings) }
        .sortedWith(compareBy({ it.fulfillment }, { it.distanceKm ?: 0.0 }))
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { MonitorCard(snapshot, settings, checking, onMonitoring, onCheckNow) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.wantDelivery,
                    onClick = { onSettings(settings.copy(wantDelivery = !settings.wantDelivery)) },
                    label = { Text("Delivery") },
                )
                FilterChip(
                    selected = settings.wantPickup,
                    onClick = { onSettings(settings.copy(wantPickup = !settings.wantPickup)) },
                    label = { Text("Pickup near ${prettyPostal(settings.postalCode)}") },
                )
            }
        }
        item {
            Text(
                if (hits.isEmpty()) "In stock at base price" else "In stock at base price (${hits.size})",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (hits.isEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Text(
                        if (snapshot.checkedAt == 0L) "No checks yet. Tap Check now or turn on monitoring."
                        else "Nothing at base price right now. You'll get an alarm-style alert the moment that changes.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            items(hits, key = { it.key }) { HitCard(it, settings, openUrl) }
        }
        Ps5Model.entries.forEach { model ->
            val lines = Summary.lines(snapshot.offers, model, settings)
            item(key = "model-${model.name}") { ModelCard(model, settings, lines, openUrl) }
        }
        item { IgnoredNote(snapshot.offers, settings) }
    }
}

@Composable
private fun MonitorCard(
    snapshot: Snapshot,
    settings: Settings,
    checking: Boolean,
    onMonitoring: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (settings.monitoring) "Watching for restocks" else "Monitoring is off",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        if (settings.monitoring) "Checks every ~${settings.intervalSec} s, even with the screen off"
                        else "Turn on to get instant alerts",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = settings.monitoring, onCheckedChange = onMonitoring)
            }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                val bad = snapshot.statuses.count { it.state == SourceState.BLOCKED || it.state == SourceState.ERROR }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (snapshot.checkedAt == 0L) "Never checked"
                        else "Last check " + DateUtils.getRelativeTimeSpanString(snapshot.checkedAt),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (bad > 0) {
                        Text("$bad source(s) need attention, see Sources", color = warnColor(),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (checking) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    OutlinedButton(onClick = onCheckNow) { Text("Check now") }
                }
            }
        }
    }
}

@Composable
private fun HitCard(o: Offer, settings: Settings, openUrl: (String) -> Unit) {
    val verified = AlertPolicy.verdict(o, settings) == Verdict.BUY
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = goodColor().copy(alpha = 0.15f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${o.model?.label ?: "PS5"} · ${o.retailer}", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold)
            Text(Notifier.describe(o), style = MaterialTheme.typography.bodyMedium)
            if (!verified) Text("Price not shown by this source, check before buying", color = warnColor(),
                style = MaterialTheme.typography.bodySmall)
            Text(o.name, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.size(4.dp))
            Button(onClick = { openUrl(o.url) }) { Text("Buy now") }
        }
    }
}

@Composable
private fun ModelCard(model: Ps5Model, settings: Settings, lines: List<com.alertalert.ps5.engine.RetailerLine>, openUrl: (String) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(model.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("base ${Notifier.price(settings.msrp(model))}", style = MaterialTheme.typography.bodySmall)
            }
            if (lines.isEmpty()) {
                Text("No listings found yet", style = MaterialTheme.typography.bodySmall)
            }
            lines.forEachIndexed { i, line ->
                if (i > 0) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(line.retailer, style = MaterialTheme.typography.labelLarge)
                    line.delivery?.let { CellRow("Delivery", it, openUrl) }
                    line.pickup?.let { CellRow("Pickup", it, openUrl) }
                }
            }
        }
    }
}

@Composable
private fun CellRow(label: String, cell: Cell, openUrl: (String) -> Unit) {
    val color = when (cell.verdict) {
        Verdict.BUY -> goodColor()
        Verdict.PRICE_UNKNOWN, Verdict.OVER_PRICE, Verdict.RESELLER -> warnColor()
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = cell.url != null) { cell.url?.let(openUrl) }.padding(vertical = 2.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(64.dp))
        Text(cell.text, style = MaterialTheme.typography.bodySmall, color = color,
            fontWeight = if (cell.verdict == Verdict.BUY) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun IgnoredNote(offers: List<Offer>, settings: Settings) {
    val ignored = offers.filter {
        val v = AlertPolicy.verdict(it, settings)
        v == Verdict.RESELLER || v == Verdict.OVER_PRICE
    }
    if (ignored.isEmpty()) return
    val cheapest = ignored.mapNotNull { it.price }.minOrNull()
    Text(
        "Ignoring ${ignored.size} in-stock listings from resellers or above base price" +
            (cheapest?.let { " (cheapest ${Notifier.price(it)})" } ?: "") + ".",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

fun prettyPostal(p: String): String = p.uppercase().replace(" ", "").let { if (it.length == 6) it.take(3) + " " + it.drop(3) else it }

fun openExternal(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

