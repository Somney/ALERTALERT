@file:OptIn(ExperimentalMaterial3Api::class)

package com.alertalert.ps5.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.alertalert.ps5.data.CustomUrl
import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Ps5Model
import com.alertalert.ps5.model.Region
import com.alertalert.ps5.model.Snapshot
import com.alertalert.ps5.model.SourceState
import com.alertalert.ps5.sources.ProductPageSource
import com.alertalert.ps5.sources.StockSource

/** Retailers without a built-in checker: open their search, then tap "Watch this page". */
fun findLinks(region: Region): List<Pair<String, String>> = when (region) {
    Region.CA -> listOf(
        "Staples" to "https://www.staples.ca/search?query=playstation%205%20console",
        "Costco" to "https://www.costco.ca/s?keyword=playstation%205",
        "EB Games" to "https://www.gamestop.ca/SearchResult/QuickSearch?q=playstation%205%20console",
        "Canadian Tire" to "https://www.canadiantire.ca/en/search-results.html?q=playstation%205%20console",
        "Toys R Us" to "https://www.toysrus.ca/en/search?q=playstation%205%20console",
        "PlayStation Direct" to "https://direct.playstation.com/en-ca/buy-consoles",
        "Superstore" to "https://www.realcanadiansuperstore.ca/search?search-bar=playstation%205",
    )
    Region.US -> listOf(
        "Target" to "https://www.target.com/s?searchTerm=playstation+5+console",
        "Best Buy" to "https://www.bestbuy.com/site/searchpage.jsp?st=playstation+5+console",
        "GameStop" to "https://www.gamestop.com/search/?q=playstation+5+console",
        "Costco" to "https://www.costco.com/s?keyword=playstation+5",
        "Sam's Club" to "https://www.samsclub.com/s/playstation%205",
        "Newegg" to "https://www.newegg.com/p/pl?d=playstation+5+console",
        "PlayStation Direct" to "https://direct.playstation.com/en-us/buy-consoles",
    )
}

private fun browserHome(id: String, region: Region): String? = when (id) {
    "bestbuy" -> "https://www.bestbuy.ca/en-ca/search?search=playstation+5+console"
    "walmart" -> region.walmartSearchUrl
    "amazon" -> "https://${region.amazonDomain}/dp/${region.amazonAsins.keys.first()}"
    "nowinstock" -> region.nowInStockUrl
    else -> null
}

private fun sourceHelp(id: String, region: Region): String? = when (id) {
    "bestbuy" -> "Delivery + pickup at every Best Buy / Best Buy Express within your radius. Finds new PS5 SKUs automatically."
    "walmart" -> "Delivery + pickup. Only counts items sold by Walmart itself. To check your local store, open Walmart below and pick your store."
    "amazon" -> "Delivery only. Only counts when Amazon itself is the seller."
    "pages" -> "Product pages you added (" + findLinks(region).take(3).joinToString(", ") { it.first } + "…)."
    "nowinstock" -> if (region == Region.US) {
        "Backup tracker run from NowInStock's servers: Best Buy, Amazon, Newegg, Sam's Club, Walmart. Online stock only."
    } else {
        "Backup tracker run from NowInStock's servers. Online stock only; prices may not be shown."
    }
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcesScreen(
    sources: List<StockSource>,
    snapshot: Snapshot,
    settings: Settings,
    onSettings: (Settings) -> Unit,
    openInApp: (String) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "region") {
            Text(
                "Stores for ${settings.region.label}, picked from your location (${settings.place}).",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        sources.forEach { src ->
            item(key = src.id) {
                val status = snapshot.statuses.firstOrNull { it.sourceId == src.id }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(src.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Switch(
                                checked = src.id !in settings.disabledSources,
                                onCheckedChange = { on ->
                                    onSettings(settings.copy(disabledSources =
                                        if (on) settings.disabledSources - src.id else settings.disabledSources + src.id))
                                },
                            )
                        }
                        sourceHelp(src.id, settings.region)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (status != null) {
                            val color = when (status.state) {
                                SourceState.OK -> goodColor()
                                SourceState.BLOCKED, SourceState.ERROR -> warnColor()
                                SourceState.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val label = when (status.state) {
                                SourceState.OK -> "Working"
                                SourceState.BLOCKED -> "Blocked"
                                SourceState.ERROR -> "Error"
                                SourceState.SKIPPED -> "Off"
                            }
                            Text(
                                "$label · ${status.message} · " + DateUtils.getRelativeTimeSpanString(status.checkedAt),
                                color = color, style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        browserHome(src.id, settings.region)?.let { url ->
                            TextButton(onClick = { openInApp(url) }, contentPadding = PaddingValues(0.dp)) {
                                Text(if (src.id == "walmart") "Open Walmart (pick store / clear bot check)" else "Open in app browser")
                            }
                        }
                        if (src.id == "amazon") AsinEditor(settings, onSettings)
                    }
                }
            }
        }
        item(key = "pages-list") { CustomPages(settings, onSettings) }
        item(key = "find") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add more retailers", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Open a store, go to the PS5 product page, then tap \"Watch this page\". " +
                            "You can also share a product link to this app from Chrome.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        findLinks(settings.region).forEach { (name, url) ->
                            AssistChip(onClick = { openInApp(url) }, label = { Text(name) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AsinEditor(settings: Settings, onSettings: (Settings) -> Unit) {
    var text by remember(settings.amazonAsins) { mutableStateOf(settings.amazonAsins.joinToString(", ")) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text, onValueChange = { text = it },
            label = { Text("Amazon product IDs (ASIN)") }, singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            onSettings(settings.copy(amazonAsins = text.split(",", " ").map { it.trim().uppercase() }.filter { it.length == 10 }))
        }) { Text("Save") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomPages(settings: Settings, onSettings: (Settings) -> Unit) {
    var url by remember { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Your product pages", style = MaterialTheme.typography.titleMedium)
            if (settings.customUrls.isEmpty()) {
                Text("None yet.", style = MaterialTheme.typography.bodySmall)
            }
            settings.customUrls.forEachIndexed { i, c ->
                if (i > 0) HorizontalDivider()
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ProductPageSource.retailerFor(c.url), style = MaterialTheme.typography.labelLarge)
                            Text(c.url, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        IconButton(onClick = { onSettings(settings.copy(customUrls = settings.customUrls - c)) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove")
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Fulfillment.entries.forEach { f ->
                            FilterChip(
                                selected = c.fulfillment == f,
                                onClick = { onSettings(settings.copy(customUrls = settings.customUrls.map { if (it == c) it.copy(fulfillment = f) else it })) },
                                label = { Text(f.label) },
                            )
                        }
                        val models: List<Ps5Model?> = listOf(null) + Ps5Model.entries
                        models.forEach { m ->
                            FilterChip(
                                selected = c.model == m,
                                onClick = { onSettings(settings.copy(customUrls = settings.customUrls.map { if (it == c) it.copy(model = m) else it })) },
                                label = { Text(m?.label?.removePrefix("PS5 ") ?: "Auto") },
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = url, onValueChange = { url = it }, singleLine = true,
                    label = { Text("Paste a product page link") }, modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val u = url.trim()
                        if (u.startsWith("http") && settings.customUrls.none { it.url == u }) {
                            onSettings(settings.copy(customUrls = settings.customUrls + CustomUrl(u)))
                        }
                        url = ""
                    },
                    modifier = Modifier.padding(start = 8.dp),
                ) { Text("Add") }
            }
        }
    }
}
