package com.alertalert.ps5.data

import android.content.Context
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Ps5Model
import org.json.JSONArray
import org.json.JSONObject

/** A product page the user added (Staples, Costco, EB Games, etc.). */
data class CustomUrl(
    val url: String,
    val fulfillment: Fulfillment = Fulfillment.DELIVERY,
    val model: Ps5Model? = null,
)

data class Settings(
    /** Hamilton, ON (downtown). Used for Best Buy store lookup and delivery. */
    val postalCode: String = "L8P4R5",
    val radiusKm: Double = 15.0,
    val intervalSec: Int = 45,
    /** Canadian base retail prices, Nov 2026 (Best Buy / Sony list price). */
    val msrpDigital: Double = 749.99,
    val msrpDisc: Double = 819.99,
    val msrpPro: Double = 1099.99,
    /** Extra allowed over base price for official Sony bundles (e.g. game bundles). */
    val bundleAllowance: Double = 75.0,
    val wantDelivery: Boolean = true,
    val wantPickup: Boolean = true,
    val keepAwake: Boolean = true,
    /** Alert when a source says "in stock" but gives no price (NowInStock, some product pages). */
    val alertUnknownPrice: Boolean = true,
    val disabledSources: Set<String> = emptySet(),
    val amazonAsins: List<String> = DEFAULT_ASINS,
    val customUrls: List<CustomUrl> = emptyList(),
    val monitoring: Boolean = false,
) {
    fun msrp(model: Ps5Model): Double = when (model) {
        Ps5Model.DIGITAL -> msrpDigital
        Ps5Model.DISC -> msrpDisc
        Ps5Model.PRO -> msrpPro
    }

    fun ceiling(model: Ps5Model): Double = msrp(model) + bundleAllowance

    companion object {
        /** Amazon.ca ASINs: PS5 Slim Digital, PS5 Slim Disc, PS5 Pro. */
        val DEFAULT_ASINS = listOf("B0CL7NKBBL", "B0CL7RQRY9", "B0DGYL8TDZ")
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): Settings {
        val d = Settings()
        return Settings(
            postalCode = prefs.getString("postalCode", d.postalCode) ?: d.postalCode,
            radiusKm = prefs.getFloat("radiusKm", d.radiusKm.toFloat()).toDouble(),
            intervalSec = prefs.getInt("intervalSec", d.intervalSec),
            msrpDigital = prefs.getFloat("msrpDigital", d.msrpDigital.toFloat()).toDouble().round2(),
            msrpDisc = prefs.getFloat("msrpDisc", d.msrpDisc.toFloat()).toDouble().round2(),
            msrpPro = prefs.getFloat("msrpPro", d.msrpPro.toFloat()).toDouble().round2(),
            bundleAllowance = prefs.getFloat("bundleAllowance", d.bundleAllowance.toFloat()).toDouble().round2(),
            wantDelivery = prefs.getBoolean("wantDelivery", d.wantDelivery),
            wantPickup = prefs.getBoolean("wantPickup", d.wantPickup),
            keepAwake = prefs.getBoolean("keepAwake", d.keepAwake),
            alertUnknownPrice = prefs.getBoolean("alertUnknownPrice", d.alertUnknownPrice),
            disabledSources = prefs.getStringSet("disabledSources", emptySet())?.toSet() ?: emptySet(),
            amazonAsins = prefs.getString("amazonAsins", null)
                ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: d.amazonAsins,
            customUrls = prefs.getString("customUrls", null)?.let(::decodeCustomUrls) ?: emptyList(),
            monitoring = prefs.getBoolean("monitoring", false),
        )
    }

    fun save(s: Settings) {
        prefs.edit()
            .putString("postalCode", s.postalCode.uppercase().replace(" ", ""))
            .putFloat("radiusKm", s.radiusKm.toFloat())
            .putInt("intervalSec", s.intervalSec.coerceIn(MIN_INTERVAL, 3600))
            .putFloat("msrpDigital", s.msrpDigital.toFloat())
            .putFloat("msrpDisc", s.msrpDisc.toFloat())
            .putFloat("msrpPro", s.msrpPro.toFloat())
            .putFloat("bundleAllowance", s.bundleAllowance.toFloat())
            .putBoolean("wantDelivery", s.wantDelivery)
            .putBoolean("wantPickup", s.wantPickup)
            .putBoolean("keepAwake", s.keepAwake)
            .putBoolean("alertUnknownPrice", s.alertUnknownPrice)
            .putStringSet("disabledSources", s.disabledSources)
            .putString("amazonAsins", s.amazonAsins.joinToString(","))
            .putString("customUrls", encodeCustomUrls(s.customUrls))
            .putBoolean("monitoring", s.monitoring)
            .apply()
    }

    fun update(block: (Settings) -> Settings): Settings {
        val next = block(load())
        save(next)
        return next
    }

    private fun encodeCustomUrls(list: List<CustomUrl>): String = JSONArray().apply {
        list.forEach {
            put(JSONObject().put("url", it.url).put("f", it.fulfillment.name).put("m", it.model?.name ?: ""))
        }
    }.toString()

    private fun decodeCustomUrls(raw: String): List<CustomUrl> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            CustomUrl(
                url = o.getString("url"),
                fulfillment = runCatching { Fulfillment.valueOf(o.optString("f")) }.getOrDefault(Fulfillment.DELIVERY),
                model = o.optString("m").takeIf { it.isNotEmpty() }?.let { runCatching { Ps5Model.valueOf(it) }.getOrNull() },
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        const val MIN_INTERVAL = 20
    }
}

private fun Double.round2(): Double = Math.round(this * 100.0) / 100.0
