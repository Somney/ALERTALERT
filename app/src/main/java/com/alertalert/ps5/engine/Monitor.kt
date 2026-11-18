package com.alertalert.ps5.engine

import android.content.Context
import com.alertalert.ps5.data.SettingsStore
import com.alertalert.ps5.data.SnapshotStore
import com.alertalert.ps5.model.Snapshot
import com.alertalert.ps5.net.AndroidFetcher
import com.alertalert.ps5.service.Notifier
import com.alertalert.ps5.sources.AmazonSource
import com.alertalert.ps5.sources.BestBuySource
import com.alertalert.ps5.sources.NowInStockSource
import com.alertalert.ps5.sources.ProductPageSource
import com.alertalert.ps5.sources.StockSource
import com.alertalert.ps5.sources.WalmartSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** App-wide entry point: one check of every source, then alerts for anything newly in stock. */
object Monitor {
    private val mutex = Mutex()
    private var initialized = false
    private lateinit var sources: List<StockSource>
    private lateinit var snapshots: SnapshotStore
    private val engine = StockEngine()
    private lateinit var tracker: AlertTracker

    private val _snapshot = MutableStateFlow(Snapshot.EMPTY)
    val snapshot: StateFlow<Snapshot> = _snapshot
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        val http = AndroidFetcher(app)
        sources = listOf(
            BestBuySource(http), WalmartSource(http), AmazonSource(http),
            ProductPageSource(http), NowInStockSource(http),
        )
        snapshots = SnapshotStore(app)
        val (snap, alerted) = snapshots.load()
        _snapshot.value = snap
        tracker = AlertTracker(alerted)
        initialized = true
    }

    /** The sources that cover the user's country. */
    fun sourceList(context: Context): List<StockSource> {
        init(context)
        val region = SettingsStore(context).load().region
        return sources.filter { region in it.regions }
    }

    /** Forget results and alerts from the old location after the user moves. */
    suspend fun reset(context: Context) {
        init(context)
        mutex.withLock {
            engine.reset()
            tracker = AlertTracker()
            _snapshot.value = Snapshot.EMPTY
            snapshots.save(Snapshot.EMPTY, emptySet())
        }
    }

    suspend fun checkNow(context: Context, force: Boolean = false): Snapshot {
        init(context)
        return mutex.withLock {
            _checking.value = true
            try {
                val settings = SettingsStore(context).load()
                if (!settings.onboarded) return@withLock _snapshot.value
                val active = sources.filter { settings.region in it.regions }
                val snap = engine.run(active, settings, _snapshot.value, force)
                val fresh = tracker.newHits(snap, settings)
                _snapshot.value = snap
                snapshots.save(snap, tracker.activeKeys)
                if (fresh.isNotEmpty()) Notifier.restock(context, fresh, settings)
                snap
            } finally {
                _checking.value = false
            }
        }
    }
}
