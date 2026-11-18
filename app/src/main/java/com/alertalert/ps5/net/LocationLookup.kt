package com.alertalert.ps5.net

import com.alertalert.ps5.model.Region
import org.json.JSONObject

data class Place(val name: String, val state: String, val lat: Double?, val lng: Double?) {
    val label: String get() = if (state.isNotEmpty()) "$name, $state" else name
}

/** Turns a postal code / ZIP into a place name (free zippopotam.us service, no key). */
object LocationLookup {
    suspend fun lookup(http: Fetcher, region: Region, code: String): Place? = runCatching {
        val c = Region.normalize(code)
        val url = when (region) {
            Region.CA -> "https://api.zippopotam.us/CA/${c.take(3)}"
            Region.US -> "https://api.zippopotam.us/us/${c.take(5)}"
        }
        val r = http.get(url, mapOf("Accept" to "application/json"))
        if (r.code != 200) null else parse(r.body)
    }.getOrNull()

    fun parse(json: String): Place? {
        val places = JSONObject(json).optJSONArray("places") ?: return null
        if (places.length() == 0) return null
        val p = places.getJSONObject(0)
        // "Hamilton (Durand / Kirkendall / Chedoke Park)" -> "Hamilton"
        val name = p.optString("place name").substringBefore(" (").trim()
        return Place(
            name = name,
            state = p.optString("state abbreviation"),
            lat = p.optString("latitude").toDoubleOrNull(),
            lng = p.optString("longitude").toDoubleOrNull(),
        )
    }
}
