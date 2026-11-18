package com.alertalert.ps5.data

import android.content.Context
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.model.Ps5Model
import com.alertalert.ps5.model.Snapshot
import com.alertalert.ps5.model.SourceState
import com.alertalert.ps5.model.SourceStatus
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Saves the last check and the already-alerted keys so restarts don't re-alert. */
class SnapshotStore(context: Context) {
    private val file = File(context.filesDir, "snapshot.json")

    fun load(): Pair<Snapshot, Set<String>> = runCatching {
        val o = JSONObject(file.readText())
        decode(o.getJSONObject("snapshot")) to o.getJSONArray("alerted").let { a ->
            (0 until a.length()).map { a.getString(it) }.toSet()
        }
    }.getOrDefault(Snapshot.EMPTY to emptySet())

    fun save(snapshot: Snapshot, alerted: Set<String>) {
        val o = JSONObject()
            .put("snapshot", encode(snapshot))
            .put("alerted", JSONArray(alerted.toList()))
        val tmp = File(file.parentFile, "snapshot.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file)
    }

    companion object {
        fun encode(s: Snapshot): JSONObject = JSONObject()
            .put("checkedAt", s.checkedAt)
            .put("offers", JSONArray().apply { s.offers.forEach { put(encodeOffer(it)) } })
            .put("statuses", JSONArray().apply {
                s.statuses.forEach {
                    put(JSONObject().put("id", it.sourceId).put("name", it.name).put("state", it.state.name)
                        .put("msg", it.message).put("at", it.checkedAt))
                }
            })

        private fun encodeOffer(o: Offer) = JSONObject()
            .put("src", o.sourceId).put("ret", o.retailer).put("pid", o.productId).put("name", o.name)
            .put("model", o.model?.name ?: "").put("f", o.fulfillment.name).put("in", o.inStock)
            .put("price", o.price ?: JSONObject.NULL).put("fp", o.firstParty).put("url", o.url)
            .put("lid", o.locationId ?: JSONObject.NULL).put("lname", o.locationName ?: JSONObject.NULL)
            .put("dist", o.distanceKm ?: JSONObject.NULL).put("note", o.note ?: JSONObject.NULL)

        fun decode(o: JSONObject): Snapshot {
            val offers = o.getJSONArray("offers").let { a ->
                (0 until a.length()).map { i ->
                    val x = a.getJSONObject(i)
                    Offer(
                        sourceId = x.getString("src"), retailer = x.getString("ret"), productId = x.getString("pid"),
                        name = x.getString("name"),
                        model = x.optString("model").takeIf { it.isNotEmpty() }?.let { Ps5Model.valueOf(it) },
                        fulfillment = Fulfillment.valueOf(x.getString("f")), inStock = x.getBoolean("in"),
                        price = if (x.isNull("price")) null else x.getDouble("price"),
                        firstParty = x.getBoolean("fp"), url = x.getString("url"),
                        locationId = if (x.isNull("lid")) null else x.getString("lid"),
                        locationName = if (x.isNull("lname")) null else x.getString("lname"),
                        distanceKm = if (x.isNull("dist")) null else x.getDouble("dist"),
                        note = if (x.isNull("note")) null else x.getString("note"),
                    )
                }
            }
            val statuses = o.getJSONArray("statuses").let { a ->
                (0 until a.length()).map { i ->
                    val x = a.getJSONObject(i)
                    SourceStatus(x.getString("id"), x.getString("name"), SourceState.valueOf(x.getString("state")),
                        x.getString("msg"), x.getLong("at"))
                }
            }
            return Snapshot(o.getLong("checkedAt"), offers, statuses)
        }
    }
}
