package com.alertalert.ps5.sources

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.ProductClassifier
import com.alertalert.ps5.net.Fetcher
import java.net.URLDecoder

/**
 * NowInStock.net's Canadian PS5 tracker. A second opinion that polls retailers from its own
 * servers, so it still works when a retailer blocks your phone. Online (delivery) only.
 */
class NowInStockSource(private val http: Fetcher) : StockSource {
    override val id = "nowinstock"
    override val name = "NowInStock (backup)"
    override val minIntervalSec = 120

    override suspend fun check(settings: Settings): SourceResult {
        val r = http.get(URL, emptyMap())
        val hasData = r.body.contains("stockStatus")
        BotWall.check(r.code, r.body, hasRealData = hasData)
        val offers = parse(r.body)
        return SourceResult(offers, message = "${offers.size} tracked listings")
    }

    companion object {
        const val URL = "https://www.nowinstock.net/ca/videogaming/consoles/sonyps5/"

        private val rowRe = Regex("<tr id=\"tr(\\d+)\"[^>]*>(.*?)</tr>", RegexOption.DOT_MATCHES_ALL)
        private val linkRe = Regex("href=\"([^\"]+)\"[^>]*>([^<]+)</a>")
        private val statusRe = Regex("class=\"stockStatus(\\w+)\"")
        private val priceRe = Regex("trackerPrice[^>]*>([^<]*)<")

        fun parse(html: String): List<Offer> = rowRe.findAll(html).mapNotNull { m ->
            val row = m.groupValues[2]
            val link = linkRe.find(row) ?: return@mapNotNull null
            val label = unescape(link.groupValues[2]).trim()
            val retailer = label.substringAfterLast(" : ", "").trim().ifEmpty { return@mapNotNull null }
            val product = label.substringBeforeLast(" : ").trim()
            val model = ProductClassifier.classify("PlayStation 5 console $product") ?: return@mapNotNull null
            val status = statusRe.find(row)?.groupValues?.get(1) ?: ""
            val price = ProductClassifier.parsePrice(priceRe.find(row)?.groupValues?.get(1))
            Offer(
                sourceId = "nowinstock", retailer = "$retailer (via NowInStock)", productId = m.groupValues[1],
                name = "PS5 $product", model = model, fulfillment = Fulfillment.DELIVERY,
                inStock = status.equals("In", ignoreCase = true) || status.equals("InStock", ignoreCase = true),
                price = price, firstParty = true, url = directUrl(unescape(link.groupValues[1])),
            )
        }.toList()

        /** Unwraps affiliate redirect links (go.redirectingat.com?...&url=<real>) to the retailer page. */
        fun directUrl(href: String): String {
            val u = Regex("[?&]url=([^&]+)").find(href)?.groupValues?.get(1) ?: return href
            return runCatching { URLDecoder.decode(u, "UTF-8") }.getOrDefault(href)
        }

        private fun unescape(s: String) = s.replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"")
    }
}
