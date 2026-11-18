package com.alertalert.ps5.engine

import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.Snapshot
import com.alertalert.ps5.model.SourceState
import com.alertalert.ps5.model.SourceStatus
import com.alertalert.ps5.sources.BlockedException
import com.alertalert.ps5.sources.StockSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs every enabled source in parallel and merges them into one Snapshot. A source that fails
 * or is skipped keeps its previous offers, so a hiccup never looks like "sold out" and never
 * re-fires an alert when it recovers.
 */
class StockEngine(private val now: () -> Long = System::currentTimeMillis) {

    private val lastRun = HashMap<String, Long>()

    fun reset() = lastRun.clear()

    suspend fun run(sources: List<StockSource>, settings: Settings, previous: Snapshot, force: Boolean): Snapshot =
        coroutineScope {
            val t = now()
            val results = sources.map { src ->
                async {
                    val prevOffers = previous.offers.filter { it.sourceId == src.id }
                    val prevStatus = previous.statuses.firstOrNull { it.sourceId == src.id }
                    if (src.id in settings.disabledSources) {
                        return@async emptyList<Offer>() to SourceStatus(src.id, src.name, SourceState.SKIPPED, "Turned off", t)
                    }
                    val last = lastRun[src.id] ?: 0L
                    if (!force && t - last < src.minIntervalSec * 1000L && prevStatus != null) {
                        return@async prevOffers to prevStatus
                    }
                    lastRun[src.id] = t
                    try {
                        val r = withTimeoutOrNull(45_000) { src.check(settings) }
                            ?: throw IllegalStateException("Timed out")
                        r.offers to SourceStatus(src.id, src.name, r.state, r.message, t)
                    } catch (e: BlockedException) {
                        prevOffers to SourceStatus(src.id, src.name, SourceState.BLOCKED, e.message ?: "Blocked", t)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        prevOffers to SourceStatus(
                            src.id, src.name, SourceState.ERROR,
                            e.message ?: e.javaClass.simpleName, t,
                        )
                    }
                }
            }.awaitAll()
            Snapshot(t, results.flatMap { it.first }, results.map { it.second })
        }
}

/** Remembers which hits were already alerted so you get one alert per restock, not one per check. */
class AlertTracker(initial: Set<String> = emptySet()) {
    var activeKeys: Set<String> = initial
        private set

    /** Returns the offers that just became available. */
    fun newHits(snapshot: Snapshot, settings: Settings): List<Offer> {
        val hits = snapshot.offers.filter { AlertPolicy.isHit(it, settings) }
        val fresh = hits.filter { it.key !in activeKeys }
        activeKeys = hits.map { it.key }.toSet()
        return fresh
    }
}
