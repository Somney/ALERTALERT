package com.alertalert.ps5

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.engine.AlertPolicy
import com.alertalert.ps5.engine.Verdict
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.ProductClassifier
import com.alertalert.ps5.model.Ps5Model
import com.alertalert.ps5.sources.BestBuySource
import com.alertalert.ps5.sources.NowInStockSource
import com.alertalert.ps5.sources.WalmartSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixtures are real responses recorded from the retailers on 2026-11-18. */
class ParsersTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val s = Settings()

    @Test fun classifier() {
        assertEquals(Ps5Model.PRO, ProductClassifier.classify("PlayStation 5 Pro Console"))
        assertEquals(Ps5Model.DIGITAL, ProductClassifier.classify("PlayStation 5 Slim Digital Edition 825GB Console"))
        assertEquals(Ps5Model.DISC, ProductClassifier.classify("PlayStation®5 Disc Console Slim – 1TB"))
        assertNull(ProductClassifier.classify("Disc Drive For PlayStation 5 Digital Edition Console / PlayStation 5 Pro Console - White"))
        assertNull(ProductClassifier.classify("PlayStation 5 Slim Edition Console Cover - Remix Green"))
        assertNull(ProductClassifier.classify("Refurbished Playstation 5 Digital Edition Console, WHITE"))
        assertEquals(1249.99, ProductClassifier.parsePrice("$1,249.99")!!, 0.001)
        assertEquals(1099.0, ProductClassifier.parsePrice("1099")!!, 0.001)
        assertEquals(1249.99, ProductClassifier.parsePrice("1 249,99 $")!!, 0.001)
    }

    @Test fun bestBuy() {
        val catalog = BestBuySource.parseSearch(res("bestbuy_search.json"))
        assertTrue(catalog.any { it.sku == "19492009" && it.model == Ps5Model.PRO && it.price == 1099.99 })
        assertTrue(catalog.none { it.name.contains("Cover") || it.name.contains("Disc Drive") })
        val stores = BestBuySource.parseLocations(res("bestbuy_locations.json")).filter { it.distanceKm <= 15 }
        assertEquals(6, stores.size)
        val offers = BestBuySource.parseAvailability(res("bestbuy_availability.json"), catalog, stores)
        assertTrue(offers.any { it.fulfillment == Fulfillment.DELIVERY })
        assertTrue(offers.count { it.fulfillment == Fulfillment.PICKUP } >= 6)
        // In-stock simulation: same JSON with the Pro purchasable online.
        val inStockJson = res("bestbuy_availability.json").replace("\"purchasable\":false", "\"purchasable\":true")
        val hit = BestBuySource.parseAvailability(inStockJson, catalog, stores)
            .first { it.productId == "19492009" && it.fulfillment == Fulfillment.DELIVERY }
        assertEquals(Verdict.BUY, AlertPolicy.verdict(hit, s))
    }

    @Test fun walmartIgnoresResellers() {
        val offers = WalmartSource.parseSearchPage(res("walmart_search.html"))
        assertTrue(offers.size > 10)
        assertTrue(offers.all { it.model != null })
        assertTrue(offers.none { AlertPolicy.isHit(it, s) }) // all marketplace scalpers on this date
        assertTrue(offers.any { AlertPolicy.verdict(it, s) == Verdict.RESELLER })
    }

    @Test fun nowInStock() {
        val offers = NowInStockSource.parse(res("nowinstock.html"))
        assertTrue(offers.any { it.retailer.startsWith("Amazon CA") && it.model == Ps5Model.PRO })
        assertTrue(offers.any { it.url.startsWith("https://www.bestbuy.ca/") })
        assertFalse(offers.any { it.inStock })
    }
}
