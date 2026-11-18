package com.alertalert.ps5.sources

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.Region
import com.alertalert.ps5.model.SourceState

class SourceResult(
    val offers: List<Offer>,
    val state: SourceState = SourceState.OK,
    val message: String = "",
)

class BlockedException(message: String) : Exception(message)

interface StockSource {
    val id: String
    val name: String
    /** Lowest time between checks of this source, to avoid hammering it. */
    val minIntervalSec: Int get() = 0
    /** Countries this source covers; it's only shown and checked there. */
    val regions: Set<Region> get() = Region.entries.toSet()

    suspend fun check(settings: Settings): SourceResult
}

/** Recognizes bot-protection pages so we report "blocked" instead of "sold out". */
object BotWall {
    private val markers = listOf(
        "captcha", "robot or human", "are you a human", "access denied",
        "pardon our interruption", "px-captcha", "request unsuccessful", "verify you are human",
    )

    fun check(code: Int, body: String, hasRealData: Boolean = false) {
        if (code == 403 || code == 429 || code == 503) {
            throw BlockedException("HTTP $code - open it in the in-app browser once, then retry")
        }
        if (!hasRealData) {
            val head = body.take(20000).lowercase()
            if (markers.any { head.contains(it) }) {
                throw BlockedException("Bot check page - open it in the in-app browser once, then retry")
            }
        }
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
    }
}
