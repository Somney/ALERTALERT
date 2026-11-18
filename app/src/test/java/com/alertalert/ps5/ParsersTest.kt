package com.alertalert.ps5

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.engine.AlertPolicy
import com.alertalert.ps5.engine.Verdict
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.ProductClassifier
import com.alertalert.ps5.model.Ps5Model
import com.alertalert.ps5.model.Region
import com.alertalert.ps5.net.LocationLookup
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
    private val s = Settings().withLocation("L8P 4R5", "Hamilton, ON")
    private val us = Settings().withLocation("10001", "New York, NY")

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

    @Test fun regionDetection() {
        assertEquals(Region.CA, Region.detect("L8P 4R5"))
        assertEquals(Region.CA, Region.detect("l8p4r5"))
        assertEquals(Region.US, Region.detect("10001"))
        assertEquals(Region.US, Region.detect("10001-1234"))
        assertNull(Region.detect("1000"))
        assertEquals(Region.US, us.region)
        assertEquals(599.99, us.msrpDigital, 0.001)
        assertEquals("10001", us.postalCode)
        assertTrue(us.amazonAsins.contains("B0CL61F39H"))
        // Moving within the same country keeps your own price edits.
        val edited = us.copy(msrpPro = 950.0).withLocation("90210", "Beverly Hills, CA")
        assertEquals(950.0, edited.msrpPro, 0.001)
        // Moving country resets to that country's prices.
        assertEquals(1099.99, edited.withLocation("M5V 3L9", "Toronto, ON").msrpPro, 0.001)
    }

    @Test fun locationLookup() {
        assertEquals("New York City, NY", LocationLookup.parse(res("zip_us.json"))!!.label)
        assertEquals("Hamilton, ON", LocationLookup.parse(res("zip_ca.json"))!!.label)
    }

    @Test fun walmartUsFindsRealInStockAtBasePrice() {
        val offers = WalmartSource.parseSearchPage(res("walmart_us_search.html"), Region.US)
        val hits = offers.filter { AlertPolicy.isHit(it, us) }
        // On 2026-11-18 Walmart.com itself had the PS5 Digital Slim in stock at \$599.
        assertTrue(hits.any { it.model == Ps5Model.DIGITAL && it.price == 599.0 && it.url.startsWith("https://www.walmart.com/") })
        assertTrue(hits.all { it.firstParty })
        assertTrue(offers.none { it.name.contains("Restored") || it.name.contains("Portal") })
    }

    @Test fun nowInStockUs() {
        val offers = NowInStockSource.parse(res("nowinstock_us.html"))
        assertTrue(offers.any { it.retailer.startsWith("Newegg") })
        assertTrue(offers.any { it.retailer.startsWith("Sam's Club") })
        val disc = offers.first { it.retailer.startsWith("Amazon") && it.inStock && it.model == Ps5Model.DISC }
        assertEquals(649.99, disc.price!!, 0.001)
        assertEquals(Verdict.BUY, AlertPolicy.verdict(disc, us))
    }
}
