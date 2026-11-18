package com.alertalert.ps5.model

/** The three base PS5 models. Each has its own base retail (MSRP) ceiling. */
enum class Ps5Model(val label: String) {
    DIGITAL("PS5 Digital"),
    DISC("PS5 Disc"),
    PRO("PS5 Pro"),
}

enum class Fulfillment(val label: String) {
    DELIVERY("Delivery"),
    PICKUP("Pickup"),
}

/**
 * One retailer listing for one way of getting it (delivery, or pickup at one store).
 * Everything the app shows and alerts on is an Offer.
 */
data class Offer(
    val sourceId: String,
    val retailer: String,
    val productId: String,
    val name: String,
    val model: Ps5Model?,
    val fulfillment: Fulfillment,
    val inStock: Boolean,
    val price: Double?,
    /** Sold by the retailer itself, not a marketplace reseller. */
    val firstParty: Boolean,
    val url: String,
    val locationId: String? = null,
    val locationName: String? = null,
    val distanceKm: Double? = null,
    val note: String? = null,
) {
    val key: String get() = listOf(sourceId, productId, fulfillment.name, locationId ?: "").joinToString("|")
}

enum class SourceState { OK, BLOCKED, ERROR, SKIPPED }

data class SourceStatus(
    val sourceId: String,
    val name: String,
    val state: SourceState,
    val message: String,
    val checkedAt: Long,
)

data class Snapshot(
    val checkedAt: Long,
    val offers: List<Offer>,
    val statuses: List<SourceStatus>,
) {
    companion object {
        val EMPTY = Snapshot(0L, emptyList(), emptyList())
    }
}
