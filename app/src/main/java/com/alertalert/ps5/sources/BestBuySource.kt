package com.alertalert.ps5.sources

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.ProductClassifier
import com.alertalert.ps5.model.Ps5Model
import com.alertalert.ps5.model.Region
import com.alertalert.ps5.net.Fetcher
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Best Buy Canada, using the same JSON endpoints the bestbuy.ca site uses:
 *  - search: finds every first-party PS5 console SKU (new bundles get picked up automatically)
 *  - locations: Best Buy / Best Buy Express stores near the postal code
 *  - availability: online shipping status + per-store pickup inventory
 */
class BestBuySource(private val http: Fetcher) : StockSource {
    override val id = "bestbuy"
    override val name = "Best Buy Canada"
    override val regions = setOf(Region.CA)

    data class Product(val sku: String, val name: String, val model: Ps5Model, val price: Double?, val url: String)
    data class Store(val id: String, val name: String, val city: String, val distanceKm: Double)

    private var catalog: List<Product> = emptyList()
    private var catalogAt = 0L
    private var stores: List<Store> = emptyList()
    private var storesKey = ""
    private var storesAt = 0L

    override suspend fun check(settings: Settings): SourceResult {
        val now = System.currentTimeMillis()
        if (catalog.isEmpty() || now - catalogAt > CATALOG_TTL) {
            val r = http.get(SEARCH_URL, mapOf("Accept" to "application/json"))
            BotWall.check(r.code, r.body, hasRealData = r.body.trimStart().startsWith("{"))
            val found = parseSearch(r.body)
            catalog = (found + DEFAULT_PRODUCTS.filter { d -> found.none { it.sku == d.sku } })
            catalogAt = now
        }
        val key = "${settings.postalCode}|${settings.radiusKm}"
        if (settings.wantPickup && (key != storesKey || now - storesAt > STORES_TTL)) {
            val r = http.get(locationsUrl(settings.postalCode), mapOf("Accept" to "application/json"))
            BotWall.check(r.code, r.body, hasRealData = r.body.trimStart().startsWith("{"))
            stores = parseLocations(r.body).filter { it.distanceKm <= settings.radiusKm }
            storesKey = key
            storesAt = now
        }
        val useStores = if (settings.wantPickup) stores else emptyList()
        val r = http.get(
            availabilityUrl(catalog.map { it.sku }, useStores.map { it.id }, settings.postalCode),
            mapOf("Accept" to "application/vnd.bestbuy.standardproduct.v1+json"),
        )
        BotWall.check(r.code, r.body, hasRealData = r.body.trimStart().startsWith("{"))
        val offers = parseAvailability(r.body, catalog, useStores)
        return SourceResult(offers, message = "${catalog.size} products, ${useStores.size} stores")
    }

    companion object {
        const val BASE = "https://www.bestbuy.ca"
        private const val CATALOG_TTL = 30 * 60 * 1000L
        private const val STORES_TTL = 12 * 60 * 60 * 1000L
        const val SEARCH_URL =
            "$BASE/api/v2/json/search?query=playstation%205%20console&lang=en-CA&pageSize=100&page=1"

        /** Known SKUs (Nov 2026) in case search briefly hides out-of-stock items. */
        val DEFAULT_PRODUCTS = listOf(
            Product("19446112", "PlayStation 5 Slim Digital Edition 825GB Console", Ps5Model.DIGITAL, 749.99,
                "$BASE/en-ca/product/19446112"),
            Product("19446111", "PlayStation 5 Slim 1TB Console", Ps5Model.DISC, 819.99,
                "$BASE/en-ca/product/19446111"),
            Product("19492009", "PlayStation 5 Pro Console", Ps5Model.PRO, 1099.99,
                "$BASE/en-ca/product/19492009"),
        )

        fun locationsUrl(postal: String) =
            "$BASE/api/v2/json/locations?lang=en-CA&postalCode=${enc(postal)}"

        fun availabilityUrl(skus: List<String>, locations: List<String>, postal: String): String {
            val sb = StringBuilder("$BASE/ecomm-api/availability/products")
                .append("?accept=application%2Fvnd.bestbuy.standardproduct.v1%2Bjson&accept-language=en-CA")
            if (locations.isNotEmpty()) sb.append("&locations=").append(locations.joinToString("%7C"))
            sb.append("&postalCode=").append(enc(postal))
            sb.append("&skus=").append(skus.joinToString("%7C"))
            return sb.toString()
        }

        private fun enc(s: String) = URLEncoder.encode(s.replace(" ", ""), "UTF-8")

        fun parseSearch(json: String): List<Product> {
            val arr = JSONObject(json).optJSONArray("products") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val p = arr.getJSONObject(i)
                if (p.optBoolean("isMarketplace", false)) return@mapNotNull null
                if (!p.isNull("seller")) return@mapNotNull null
                val name = p.optString("name")
                val model = ProductClassifier.classify(name) ?: return@mapNotNull null
                val price = p.optDouble("salePrice").takeIf { !it.isNaN() && it > 0 }
                    ?: p.optDouble("regularPrice").takeIf { !it.isNaN() && it > 0 }
                Product(p.getString("sku"), name, model, price, BASE + p.optString("productUrl"))
            }
        }

        fun parseLocations(json: String): List<Store> {
            val arr = JSONObject(json).optJSONArray("locations") ?: return emptyList()
            return (0 until arr.length()).map { i ->
                val l = arr.getJSONObject(i)
                Store(
                    id = l.getString("locationId"),
                    name = l.optString("name"),
                    city = l.optString("city"),
                    distanceKm = l.optDouble("distance", 999.0),
                )
            }.filter { it.name != "" }
        }

        fun parseAvailability(json: String, catalog: List<Product>, stores: List<Store>): List<Offer> {
            val bySku = catalog.associateBy { it.sku }
            val storeById = stores.associateBy { it.id }
            val arr = JSONObject(json).optJSONArray("availabilities") ?: return emptyList()
            val out = mutableListOf<Offer>()
            for (i in 0 until arr.length()) {
                val a = arr.getJSONObject(i)
                val p = bySku[a.optString("sku")] ?: continue
                val firstParty = a.optString("sellerId", "bbyca").let { it == "bbyca" || it.isEmpty() }
                val ship = a.optJSONObject("shipping")
                if (ship != null) {
                    val status = ship.optString("status")
                    val inStock = ship.optBoolean("purchasable", false) || status == "InStock"
                    out += Offer(
                        sourceId = "bestbuy", retailer = "Best Buy", productId = p.sku, name = p.name,
                        model = p.model, fulfillment = Fulfillment.DELIVERY, inStock = inStock,
                        price = p.price, firstParty = firstParty, url = p.url,
                        note = status.takeIf { it.isNotEmpty() }?.let(::prettyStatus),
                    )
                }
                val locs = a.optJSONObject("pickup")?.optJSONArray("locations")
                if (locs != null) {
                    for (j in 0 until locs.length()) {
                        val l = locs.getJSONObject(j)
                        val locId = l.optString("locationKey")
                        val store = storeById[locId]
                        val qty = l.optInt("quantityOnHand", 0)
                        val has = l.optBoolean("hasInventory", false) || qty > 0
                        out += Offer(
                            sourceId = "bestbuy", retailer = "Best Buy", productId = p.sku, name = p.name,
                            model = p.model, fulfillment = Fulfillment.PICKUP, inStock = has,
                            price = p.price, firstParty = firstParty, url = p.url,
                            locationId = locId,
                            locationName = l.optString("name").ifEmpty { store?.name ?: "Store $locId" },
                            distanceKm = store?.distanceKm,
                            note = if (qty > 0) "$qty on hand" else null,
                        )
                    }
                }
            }
            return out
        }

        private fun prettyStatus(s: String) = s.replace(Regex("([a-z])([A-Z])"), "$1 $2")
    }
}
