package dev.sflwatch.farm

import android.content.ComponentName
import android.content.Context
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import org.json.JSONObject

/** One resource family (wood, gold, iron or crimstone). Epoch seconds. Ready when now >= firstReadyEpoch. */
data class FarmNode(val firstReadyEpoch: Long?, val readyAt: List<Long>, val total: Int, val updated: Long?, val error: String?) {
    fun readyCount(nowS: Long) = readyAt.count { nowS >= it }
}
data class Farm(val wood: FarmNode?, val gold: FarmNode?, val eurusd: Double?, val fxDate: String?,
                val iron: FarmNode? = null, val crimstone: FarmNode? = null, val flowerUsd: Double? = null)

object FarmRepo {
    private const val PREFS = "farm"
    val SOURCES = listOf(WoodSource::class.java, GoldSource::class.java, IronSource::class.java, CrimstoneSource::class.java, OresIconSource::class.java, OresTextSource::class.java, FlowerSource::class.java, FxSource::class.java, FxPrefixedSource::class.java)

    fun store(c: Context, body: String) = c.getSharedPreferences(PREFS, 0).edit()
        .putString("last", body).putLong("received", System.currentTimeMillis()).apply()

    private fun node(o: JSONObject?): FarmNode? {
        if (o == null) return null
        val arr = o.optJSONArray("ready_at")
        val list = (0 until (arr?.length() ?: 0)).map { arr!!.getLong(it) }.sorted()
        val first = if (o.isNull("first_ready_epoch")) list.minOrNull() else o.optLong("first_ready_epoch")
        return FarmNode(first, list, o.optInt("total", list.size),
            if (o.isNull("updated")) null else o.optLong("updated"),
            if (o.isNull("error")) null else o.optString("error"))
    }

    fun parse(s: String): Farm {
        val o = JSONObject(s)
        val fx = o.optJSONObject("fx")
        val rate = fx?.let { if (it.isNull("eurusd")) null else it.optDouble("eurusd").takeIf { v -> !v.isNaN() } }
        return Farm(node(o.optJSONObject("wood")), node(o.optJSONObject("gold")), rate, fx?.optString("date"),
            node(o.optJSONObject("iron")), node(o.optJSONObject("crimstone")),
            o.optJSONObject("flower")?.let { if (it.isNull("usd")) null else it.optDouble("usd").takeIf { v -> !v.isNaN() } })
    }

    /** Latest JSON pushed by the phone. The watch makes no network calls; it only reads the phone's Data Layer payload. */
    fun fetch(c: Context): Farm? =
        c.getSharedPreferences(PREFS, 0).getString("last", null)?.let { try { parse(it) } catch (e: Exception) { null } }

    /** Asks the phone app (MessageClient "/refresh") to fetch everything now. The phone applies a 60 s cooldown. */
    fun askPhone(c: Context) {
        val mc = com.google.android.gms.wearable.Wearable.getMessageClient(c)
        com.google.android.gms.wearable.Wearable.getNodeClient(c).connectedNodes.addOnSuccessListener { nodes ->
            nodes.forEach { mc.sendMessage(it.id, "/refresh", "farm".toByteArray()) } }
    }

    fun requestUpdateAll(c: Context) = SOURCES.forEach {
        ComplicationDataSourceUpdateRequester.create(c, ComponentName(c, it)).requestUpdateAll()
    }
}
