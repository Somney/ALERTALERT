package com.alertalert.ps5.engine

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.Ps5Model
import com.alertalert.ps5.service.Notifier

/** One line of the aggregate table: a retailer's delivery and pickup status for one PS5 model. */
data class RetailerLine(
    val retailer: String,
    val delivery: Cell?,
    val pickup: Cell?,
)

data class Cell(val text: String, val verdict: Verdict, val url: String?)

object Summary {
    private val rank = listOf(
        Verdict.BUY, Verdict.PRICE_UNKNOWN, Verdict.OVER_PRICE, Verdict.RESELLER, Verdict.SOLD_OUT, Verdict.NOT_PS5,
    )

    fun lines(offers: List<Offer>, model: Ps5Model, s: Settings): List<RetailerLine> =
        offers.filter { it.model == model }
            .groupBy { it.retailer }
            .map { (retailer, list) ->
                RetailerLine(
                    retailer,
                    delivery = if (s.wantDelivery) deliveryCell(list.filter { it.fulfillment == Fulfillment.DELIVERY }, s) else null,
                    pickup = if (s.wantPickup) pickupCell(list.filter { it.fulfillment == Fulfillment.PICKUP }, s) else null,
                )
            }
            .sortedWith(compareBy({ bestRank(it) }, { it.retailer }))

    private fun bestRank(l: RetailerLine) = minOf(
        l.delivery?.let { rank.indexOf(it.verdict) } ?: 99,
        l.pickup?.let { rank.indexOf(it.verdict) } ?: 99,
    )

    private fun deliveryCell(list: List<Offer>, s: Settings): Cell? {
        if (list.isEmpty()) return null
        val withV = list.map { it to AlertPolicy.verdict(it, s) }
        val (best, v) = withV.minBy { rank.indexOf(it.second) }
        val cheapest = withV.filter { it.second == v }.mapNotNull { it.first.price }.minOrNull()
        val text = when (v) {
            Verdict.BUY -> "In stock · ${Notifier.price(cheapest)}"
            Verdict.PRICE_UNKNOWN -> "In stock · check price"
            Verdict.OVER_PRICE -> "Only above base price (from ${Notifier.price(cheapest)})"
            Verdict.RESELLER -> "Resellers only (from ${Notifier.price(cheapest)})"
            Verdict.SOLD_OUT -> best.note?.takeIf { it.contains("soon", true) || it.contains("order", true) } ?: "Sold out"
            Verdict.NOT_PS5 -> "—"
        }
        return Cell(text, v, best.url)
    }

    private fun pickupCell(list: List<Offer>, s: Settings): Cell? {
        if (list.isEmpty()) return null
        val good = list.filter {
            val v = AlertPolicy.verdict(it, s)
            v == Verdict.BUY || v == Verdict.PRICE_UNKNOWN
        }.sortedBy { it.distanceKm ?: 0.0 }
        if (good.isNotEmpty()) {
            val names = good.distinctBy { it.locationId }.joinToString(", ") { o ->
                (o.locationName ?: "Store").removePrefix("Best Buy Express ").removePrefix("Best Buy ") +
                    (o.distanceKm?.let { " (${Notifier.distance(it)})" } ?: "")
            }
            return Cell("In stock: $names", AlertPolicy.verdict(good.first(), s), good.first().url)
        }
        val stores = list.mapNotNull { it.locationId }.distinct().size
        val anyResale = list.any { it.inStock && !it.firstParty }
        val text = when {
            anyResale -> "Resellers only"
            stores > 1 -> "Sold out at all $stores stores"
            else -> "Sold out"
        }
        return Cell(text, if (anyResale) Verdict.RESELLER else Verdict.SOLD_OUT, list.first().url)
    }
}
