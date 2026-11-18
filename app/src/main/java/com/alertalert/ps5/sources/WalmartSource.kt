package com.alertalert.ps5.sources

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.ProductClassifier
import com.alertalert.ps5.model.Region
import com.alertalert.ps5.net.Fetcher
import org.json.JSONArray
import org.json.JSONObject

/**
 * Walmart search results (walmart.ca or walmart.com, same platform). The page embeds its product data as JSON (__NEXT_DATA__), including
 * seller, price, stock and fulfillment (delivery / store pickup). Only items sold by Walmart
 * itself count; marketplace resellers are kept but flagged so they never alert.
 *
 * Pickup is for the store Walmart has selected. To use your local store, open Walmart in the
 * in-app browser and choose your store; the checker reuses that cookie.
 */
class WalmartSource(private val http: Fetcher) : StockSource {
    override val id = "walmart"
    override val name = "Walmart"
    override val minIntervalSec = 40

    override suspend fun check(settings: Settings): SourceResult {
        val r = http.get(settings.region.walmartSearchUrl, emptyMap())
        val hasData = r.body.contains("__NEXT_DATA__")
        BotWall.check(r.code, r.body, hasRealData = hasData)
        if (!hasData) throw IllegalStateException("Page layout changed (no product data)")
        val offers = parseSearchPage(r.body, settings.region)
        val own = offers.count { it.firstParty }
        return SourceResult(offers, message = "${offers.size} listings, $own sold by Walmart")
    }

    companion object {

        fun extractNextData(html: String): JSONObject? {
            val m = Regex("<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
                .find(html) ?: return null
            return runCatching { JSONObject(m.groupValues[1]) }.getOrNull()
        }

        fun parseSearchPage(html: String, region: Region = Region.CA): List<Offer> {
            val root = extractNextData(html) ?: return emptyList()
            val products = mutableListOf<JSONObject>()
            collectProducts(root, products, HashSet())
            return products.flatMap { toOffers(it, region.walmartBase) }
        }

        /** walmart.com: priceInfo.priceDetails.priceLines[CURRENT_PRICE].values[PRICE]. */
        private fun currentPriceLine(priceInfo: JSONObject?): Double? {
            val lines = priceInfo?.optJSONObject("priceDetails")?.optJSONArray("priceLines") ?: return null
            for (i in 0 until lines.length()) {
                val l = lines.optJSONObject(i) ?: continue
                if (l.optString("lineType") != "CURRENT_PRICE") continue
                val values = l.optJSONArray("values") ?: continue
                for (j in 0 until values.length()) {
                    val v = values.optJSONObject(j) ?: continue
                    if (v.optString("key") == "PRICE") return ProductClassifier.parsePrice(v.optString("value"))
                }
            }
            return null
        }

        private fun collectProducts(node: Any?, out: MutableList<JSONObject>, seen: MutableSet<String>) {
            when (node) {
                is JSONObject -> {
                    if (node.optString("__typename") == "Product" && node.has("name")) {
                        val id = node.optString("usItemId").ifEmpty { node.optString("id") }
                        if (id.isNotEmpty() && seen.add(id)) out += node
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) collectProducts(node.opt(keys.next()), out, seen)
                }
                is JSONArray -> for (i in 0 until node.length()) collectProducts(node.opt(i), out, seen)
            }
        }

        private fun toOffers(p: JSONObject, base: String): List<Offer> {
            val name = p.optString("name")
            val model = ProductClassifier.classify(name) ?: return emptyList()
            val id = p.optString("usItemId").ifEmpty { p.optString("id") }
            val seller = p.optString("sellerName")
            val firstParty = seller.contains("walmart", ignoreCase = true)
            val availability = p.optJSONObject("availabilityStatusV2")?.optString("value")
                ?: p.optString("availabilityStatus")
            val inStock = availability.equals("IN_STOCK", ignoreCase = true) ||
                p.optString("availabilityStatusDisplayValue").equals("In stock", ignoreCase = true)
            val priceInfo = p.optJSONObject("priceInfo")
            val price = priceInfo?.optJSONObject("currentPrice")?.optDouble("price")?.takeIf { !it.isNaN() && it > 0 }
                ?: currentPriceLine(priceInfo)
                ?: p.optDouble("price").takeIf { !it.isNaN() && it > 0 }
                ?: ProductClassifier.parsePrice(priceInfo?.optString("linePrice"))
                ?: ProductClassifier.parsePrice(priceInfo?.optString("itemPrice"))
            val path = p.optString("canonicalUrl").substringBefore("?")
            val url = if (path.startsWith("http")) path else base + path
            val note = if (firstParty) null else "Marketplace seller: ${seller.ifEmpty { "unknown" }}"

            val summary = p.optJSONArray("fulfillmentSummary")
            val kinds = mutableListOf<Pair<Fulfillment, String?>>()
            if (summary != null) {
                for (i in 0 until summary.length()) {
                    val f = summary.getJSONObject(i)
                    when (f.optString("fulfillment").uppercase()) {
                        "PICKUP" -> kinds += Fulfillment.PICKUP to f.optString("storeId").takeIf { it.isNotEmpty() && it != "0" }
                        "DELIVERY", "SHIPPING" -> kinds += Fulfillment.DELIVERY to null
                    }
                }
            }
            if (kinds.isEmpty()) kinds += Fulfillment.DELIVERY to null
            return kinds.distinct().map { (f, store) ->
                Offer(
                    sourceId = "walmart", retailer = "Walmart", productId = id, name = name, model = model,
                    fulfillment = f, inStock = inStock, price = price, firstParty = firstParty, url = url,
                    locationId = store, locationName = store?.let { "Walmart store #$it" }, note = note,
                )
            }
        }
    }
}
