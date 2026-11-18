package com.alertalert.ps5.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.alertalert.ps5.model.Region

/** Stores checked automatically in each country (shown before the user commits). */
fun storesFor(region: Region): List<String> = when (region) {
    Region.CA -> listOf(
        "Best Buy: delivery + pickup at stores near you",
        "Walmart: delivery + pickup (sold by Walmart only)",
        "Amazon.ca (sold by Amazon only)",
        "NowInStock tracker (backup)",
        "Plus any page you add: Staples, Costco, EB Games, Canadian Tire…",
    )
    Region.US -> listOf(
        "Walmart: delivery + pickup (sold by Walmart only)",
        "Amazon (sold by Amazon only)",
        "NowInStock tracker: Best Buy, Amazon, Newegg, Sam's Club, Walmart",
        "Plus any page you add: Target, GameStop, Best Buy, Costco…",
    )
}

@Composable
fun OnboardingScreen(onDone: suspend (String) -> String?) {
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var submit by remember { mutableStateOf(false) }
    val region = Region.detect(code)

    if (submit) {
        androidx.compose.runtime.LaunchedEffect(code) {
            busy = true
            error = onDone(code)
            busy = false
            submit = false
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("Where should we look?", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Enter your postal code (Canada) or ZIP code (US). The app picks the right stores, base prices " +
                "and nearby pickup locations for you.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.take(10); error = null },
            label = { Text("Postal code or ZIP") },
            placeholder = { Text("L8P 4R5 or 90210") },
            singleLine = true,
            isError = error != null,
            supportingText = {
                Text(
                    error ?: when (region) {
                        Region.CA -> "Canada"
                        Region.US -> "United States"
                        null -> if (code.isBlank()) "" else "Keep typing…"
                    },
                )
            },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (region != null && !busy) submit = true }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (region != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Stores we'll check in ${region.label}", style = MaterialTheme.typography.titleSmall)
                    storesFor(region).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    Text(
                        "Base prices: Digital ${money(region.msrpDigital)}, Disc ${money(region.msrpDisc)}, " +
                            "Pro ${money(region.msrpPro)}. You can change these later.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        Button(
            onClick = { submit = true },
            enabled = region != null && !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Continue")
        }
    }
}

fun money(v: Double): String = "$" + String.format(java.util.Locale.US, "%,.2f", v)
