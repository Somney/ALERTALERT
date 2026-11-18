package com.alertalert.ps5.sources

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.ProductClassifier
import com.alertalert.ps5.model.Ps5Model
import com.alertalert.ps5.net.Fetcher

/**
 * Amazon.ca product pages (delivery only). Only counts the offer when the Buy Box seller is
 * Amazon.ca itself (merchant A3DWYIK6Y9EEQB), so third-party scalpers never alert.
 */
class AmazonSource(private val http: Fetcher) : StockSource {
    override val id = "amazon"
    override val name = "Amazon.ca"
    override val minIntervalSec = 90

    override suspend fun check(settings: Settings): SourceResult {
        val offers = mutableListOf<Offer>()
        var blocked: String? = null
        for (asin in settings.amazonAsins) {
            val r = http.get("https://www.amazon.ca/dp/$asin?th=1&psc=1", emptyMap())
            val hasData = r.body.contains("productTitle")
            try {
                BotWall.check(r.code, r.body, hasRealData = hasData)
            } catch (e: BlockedException) {
                blocked = e.message
                continue
            }
            parseProductPage(asin, r.body)?.let { offers += it }
        }
        if (offers.isEmpty() && blocked != null) throw BlockedException(blocked)
        return SourceResult(offers, message = "${offers.size}/${settings.amazonAsins.size} pages read")
    }

    companion object {
        const val AMAZON_CA_MERCHANT = "A3DWYIK6Y9EEQB"

        fun parseProductPage(asin: String, html: String): Offer? {
            val title = Regex("id=\"productTitle\"[^>]*>\\s*([^<]+)").find(html)?.groupValues?.get(1)?.trim()
                ?: return null
            val model = ProductClassifier.classify(title) ?: guessModel(asin)
            val addToCart = html.contains("id=\"add-to-cart-button\"") || html.contains("id=\"buy-now-button\"")
            val unavailable = html.contains("Currently unavailable", ignoreCase = true)
            val merchant = Regex("id=\"merchantID\"[^>]*value=\"([A-Z0-9]+)\"").find(html)?.groupValues?.get(1)
                ?: Regex("name=\"merchantID\"[^>]*value=\"([A-Z0-9]+)\"").find(html)?.groupValues?.get(1)
            val soldByAmazon = merchant == AMAZON_CA_MERCHANT ||
                Regex("Ships from and sold by\\s*Amazon\\.ca", RegexOption.IGNORE_CASE).containsMatchIn(html) ||
                Regex("Sold by[\\s\\S]{0,400}?>\\s*Amazon\\.ca\\s*<", RegexOption.IGNORE_CASE).containsMatchIn(html)
            val coreIdx = html.indexOf("corePrice").takeIf { it >= 0 } ?: 0
            val price = Regex("class=\"a-offscreen\">\\s*([^<]+)<").find(html, coreIdx)?.groupValues?.get(1)
                ?.let(ProductClassifier::parsePrice)
            return Offer(
                sourceId = "amazon", retailer = "Amazon.ca", productId = asin, name = title, model = model,
                fulfillment = Fulfillment.DELIVERY, inStock = addToCart && !unavailable, price = price,
                firstParty = soldByAmazon, url = "https://www.amazon.ca/dp/$asin",
                note = if (addToCart && !soldByAmazon) "Third-party seller" else null,
            )
        }

        private fun guessModel(asin: String): Ps5Model? = when (asin) {
            "B0CL7NKBBL" -> Ps5Model.DIGITAL
            "B0CL7RQRY9" -> Ps5Model.DISC
            "B0DGYL8TDZ" -> Ps5Model.PRO
            else -> null
        }
    }
}
