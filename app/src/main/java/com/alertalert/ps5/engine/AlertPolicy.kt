package com.alertalert.ps5.engine

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Offer

enum class Verdict(val label: String) {
    BUY("In stock at base price"),
    PRICE_UNKNOWN("In stock, price not shown"),
    OVER_PRICE("In stock, above base price"),
    RESELLER("Reseller / marketplace"),
    NOT_PS5("Not a base PS5 console"),
    SOLD_OUT("Sold out"),
}

object AlertPolicy {

    fun verdict(o: Offer, s: Settings): Verdict {
        val model = o.model ?: return Verdict.NOT_PS5
        if (!o.inStock) return Verdict.SOLD_OUT
        if (!o.firstParty) return Verdict.RESELLER
        val price = o.price ?: return Verdict.PRICE_UNKNOWN
        return if (price <= s.ceiling(model) + 0.001) Verdict.BUY else Verdict.OVER_PRICE
    }

    fun wanted(o: Offer, s: Settings): Boolean = when (o.fulfillment) {
        Fulfillment.DELIVERY -> s.wantDelivery
        Fulfillment.PICKUP -> s.wantPickup
    }

    /** True when this offer should fire an alert. */
    fun isHit(o: Offer, s: Settings): Boolean {
        if (!s.onboarded || !wanted(o, s)) return false
        return when (verdict(o, s)) {
            Verdict.BUY -> true
            Verdict.PRICE_UNKNOWN -> s.alertUnknownPrice
            else -> false
        }
    }
}
