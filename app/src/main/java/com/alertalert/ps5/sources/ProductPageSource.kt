package com.alertalert.ps5.sources

import com.alertalert.ps5.data.CustomUrl
import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.ProductClassifier
import com.alertalert.ps5.net.Fetcher
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URI

/**
 * Any retailer product page you add (Target, GameStop, Costco, Staples, EB Games, Canadian Tire,
 * PlayStation Direct...). Reads the schema.org product data most retail pages embed
 * for Google, and falls back to Add-to-cart / Sold-out text.
 */
class ProductPageSource(private val http: Fetcher) : StockSource {
    override val id = "pages"
    override val name = "Your product pages"
    override val minIntervalSec = 60

    override suspend fun check(settings: Settings): SourceResult {
        if (settings.customUrls.isEmpty()) return SourceResult(emptyList(), message = "No pages added")
        val offers = mutableListOf<Offer>()
        val problems = mutableListOf<String>()
        for (c in settings.customUrls) {
            try {
                val r = http.get(c.url, emptyMap())
                val hasData = r.body.contains("application/ld+json") || r.body.contains("og:title")
                BotWall.check(r.code, r.body, hasRealData = hasData && r.code in 200..299)
                offers += parse(c, r.body)
            } catch (e: Exception) {
                problems += "${retailerFor(c.url)}: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        val msg = if (problems.isEmpty()) "${offers.size} pages read" else problems.joinToString("; ")
        if (offers.isEmpty() && problems.isNotEmpty()) throw BlockedException(msg)
        return SourceResult(offers, message = msg)
    }

    companion object {
        private val RETAILERS = mapOf(
            "staples.ca" to "Staples", "costco.ca" to "Costco", "gamestop.ca" to "EB Games",
            "ebgames.ca" to "EB Games", "canadiantire.ca" to "Canadian Tire", "toysrus.ca" to "Toys R Us",
            "direct.playstation.com" to "PlayStation Direct", "realcanadiansuperstore.ca" to "Superstore",
            "amazon.ca" to "Amazon.ca", "walmart.ca" to "Walmart", "bestbuy.ca" to "Best Buy",
            "memoryexpress.com" to "Memory Express", "thesource.ca" to "The Source",
            "londondrugs.com" to "London Drugs", "visions.ca" to "Visions", "gianttiger.com" to "Giant Tiger",
            "target.com" to "Target", "bestbuy.com" to "Best Buy", "gamestop.com" to "GameStop",
            "costco.com" to "Costco", "samsclub.com" to "Sam's Club", "newegg.com" to "Newegg",
            "newegg.ca" to "Newegg", "amazon.com" to "Amazon", "walmart.com" to "Walmart",
            "bjs.com" to "BJ's", "kohls.com" to "Kohl's", "meijer.com" to "Meijer", "dell.com" to "Dell",
        )

        fun retailerFor(url: String): String {
            val host = runCatching { URI(url).host }.getOrNull()?.lowercase()?.removePrefix("www.") ?: return url
            return RETAILERS.entries.firstOrNull { host == it.key.lowercase() || host.endsWith("." + it.key.lowercase()) }
                ?.value ?: host
        }

        data class PageInfo(val name: String?, val inStock: Boolean?, val price: Double?, val seller: String?)

        fun parse(c: CustomUrl, html: String): Offer {
            val info = readPage(html)
            val name = info.name ?: "PS5 (${retailerFor(c.url)})"
            val retailer = retailerFor(c.url)
            val firstParty = info.seller == null ||
                info.seller.contains(retailer.substringBefore(" "), ignoreCase = true) ||
                retailer.contains(info.seller, ignoreCase = true)
            return Offer(
                sourceId = "pages", retailer = retailer, productId = c.url, name = name,
                model = c.model ?: ProductClassifier.classify(name),
                fulfillment = c.fulfillment, inStock = info.inStock == true, price = info.price,
                firstParty = firstParty, url = c.url,
                note = when {
                    info.inStock == null -> "Couldn't read stock status"
                    !firstParty -> "Seller: ${info.seller}"
                    else -> null
                },
            )
        }

        fun readPage(html: String): PageInfo {
            val doc = Jsoup.parse(html)
            var name: String? = null
            var inStock: Boolean? = null
            var price: Double? = null
            var seller: String? = null

            for (script in doc.select("script[type=application/ld+json]")) {
                val parsed = runCatching { parseJson(script.data().trim()) }.getOrNull() ?: continue
                val product = findProduct(parsed) ?: continue
                name = name ?: product.optString("name").takeIf { it.isNotEmpty() }
                val offers = product.opt("offers")
                val list = when (offers) {
                    is JSONArray -> (0 until offers.length()).mapNotNull { offers.optJSONObject(it) }
                    is JSONObject -> listOf(offers)
                    else -> emptyList()
                }
                for (o in list) {
                    val avail = o.optString("availability").lowercase()
                    if (avail.isNotEmpty()) {
                        val yes = avail.contains("instock") || avail.contains("limitedavailability") ||
                            avail.contains("preorder") || avail.contains("onlineonly")
                        inStock = (inStock == true) || yes
                    }
                    val p = o.opt("price") ?: o.opt("lowPrice")
                    if (price == null && p != null) price = ProductClassifier.parsePrice(p.toString())
                    val s = o.optJSONObject("seller")?.optString("name")
                    if (seller == null && !s.isNullOrEmpty()) seller = s
                }
            }
            if (name == null) {
                name = doc.selectFirst("meta[property=og:title]")?.attr("content")?.takeIf { it.isNotBlank() }
                    ?: doc.title().takeIf { it.isNotBlank() }
            }
            if (inStock == null) {
                val meta = (doc.selectFirst("meta[property=product:availability]")
                    ?: doc.selectFirst("meta[property=og:availability]"))?.attr("content")?.lowercase()
                if (!meta.isNullOrEmpty()) inStock = meta.contains("in stock") || meta.contains("instock")
            }
            if (price == null) {
                price = (doc.selectFirst("meta[property=product:price:amount]")
                    ?: doc.selectFirst("meta[property=og:price:amount]"))?.attr("content")
                    ?.let(ProductClassifier::parsePrice)
            }
            if (inStock == null) {
                val text = doc.body()?.text()?.lowercase().orEmpty()
                val soldOut = listOf("out of stock", "sold out", "currently unavailable", "not available online")
                    .any { text.contains(it) }
                val canBuy = doc.select("button, input[type=submit]").any {
                    val t = (it.text() + " " + it.attr("value")).lowercase()
                    (t.contains("add to cart") || t.contains("buy now")) && !it.hasAttr("disabled")
                }
                inStock = if (canBuy) true else if (soldOut) false else null
            }
            return PageInfo(name, inStock, price, seller)
        }

        private fun parseJson(s: String): Any = if (s.startsWith("[")) JSONArray(s) else JSONObject(s)

        private fun findProduct(node: Any?): JSONObject? {
            when (node) {
                is JSONObject -> {
                    val type = node.opt("@type")
                    val isProduct = type == "Product" || (type is JSONArray && (0 until type.length()).any { type.optString(it) == "Product" })
                    if (isProduct) return node
                    node.optJSONArray("@graph")?.let { g -> findProduct(g)?.let { return it } }
                    node.optJSONObject("mainEntity")?.let { m -> findProduct(m)?.let { return it } }
                }
                is JSONArray -> for (i in 0 until node.length()) findProduct(node.opt(i))?.let { return it }
            }
            return null
        }
    }
}
