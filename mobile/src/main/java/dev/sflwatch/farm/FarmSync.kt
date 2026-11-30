package dev.sflwatch.farm

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Reads the Sunflower Land community API on the phone and builds the same /farm payload the watch app already parses:
 * {wood|gold|iron|crimstone:{ready,ready_count,total,next_ready_epoch,first_ready_epoch,ready_at[],updated,error}, gold:{...},
 *  fx:{eurusd,source,date,updated,error}, now}. The API key is never logged or shown.
 */
object FarmSync {
    const val DEFAULT_FARM = ""   // no default: the user enters their own farm ID in the app
    private const val FX_EVERY_MS = 55L * 60 * 1000            // ~hourly (work runs every 15 min)
    private const val FLOWER_EVERY_MS = 9L * 60 * 1000        // every 15-min run (price moves; free APIs, 1 call)
    private const val FARM_EVERY_MS = 9L * 60 * 1000           // every run (>=15 min), or sooner on "sync now"
    private const val FARM_MIN_GAP_MS = 60L * 1000             // watch-tap refresh: at most once a minute

    /** pref/payload key -> resource family. wood/gold keys unchanged (watch v2/v3 compatible). */
    private val KINDS = listOf("wood" to FarmCalc.Kind.WOOD, "gold" to FarmCalc.Kind.GOLD,
        "iron" to FarmCalc.Kind.IRON, "crimstone" to FarmCalc.Kind.CRIMSTONE)

    private fun state(c: Context) = c.getSharedPreferences("farm_state", 0)

    @Volatile private var secure: SharedPreferences? = null
    @Volatile var secureError: String? = null
        private set

    /** Encrypted preferences for the API key. Fails closed: if encrypted storage is unavailable the key is NOT stored anywhere. */
    private fun secret(c: Context): SharedPreferences? = secure ?: synchronized(this) {
        secure ?: try {
            val mk = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
            EncryptedSharedPreferences.create("farm_secret", mk, c,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM).also { secureError = null }
        } catch (e: Exception) {
            secureError = "Encrypted storage is unavailable on this device (${e.javaClass.simpleName}); the API key cannot be saved."
            null
        }?.also { secure = it }
    }

    fun hasKey(c: Context) = !secret(c)?.getString("key", null).isNullOrBlank()
    /** Returns false (and stores nothing) when encrypted storage is unavailable; see [secureError]. */
    fun setKey(c: Context, k: String): Boolean {
        val sp = secret(c) ?: return false
        sp.edit().putString("key", k).apply(); return true
    }
    fun farmId(c: Context) = state(c).getString("farm_id", DEFAULT_FARM) ?: DEFAULT_FARM
    fun setFarmId(c: Context, id: String) = state(c).edit()
        .putString("farm_id", id.filter { it.isDigit() }).apply()

    private fun get(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000; conn.readTimeout = 20000
        conn.setRequestProperty("User-Agent", "sfl-watch-fan-project/1.0")   // non-default UA: Cloudflare blocks Python-urllib (403 / 1010)
        conn.setRequestProperty("Accept", "application/json")
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        try {
            val code = conn.responseCode
            val body = if (code == 200) conn.inputStream.bufferedReader().use { it.readText() }
                       else (try { conn.errorStream?.bufferedReader()?.use { it.readText().take(200) } } catch (e: Exception) { null }) ?: ""
            return code to body
        } finally { conn.disconnect() }
    }

    private fun summary(raMs: List<Long>, updated: Long?, error: String?): JSONObject {
        val nowMs = System.currentTimeMillis()
        val ready = raMs.count { nowMs > it }
        val pending = raMs.filter { nowMs <= it }
        val nxt: Any = if (ready > 0) nowMs / 1000 else pending.minOrNull()?.let { it / 1000 + 1 } ?: JSONObject.NULL
        return JSONObject().put("ready", ready > 0).put("ready_count", ready).put("total", raMs.size)
            .put("next_ready_epoch", nxt)
            .put("first_ready_epoch", raMs.minOrNull()?.let { it / 1000 + 1 } ?: JSONObject.NULL)
            .put("ready_at", JSONArray(raMs.map { it / 1000 + 1 }))
            .put("updated", updated ?: JSONObject.NULL).put("error", error ?: JSONObject.NULL)
    }

    private fun msList(s: String?): List<Long> = s?.split(',')?.mapNotNull { it.toLongOrNull() } ?: emptyList()

    /** Returns short status: e.g. "FARM OK 24 trees/10 gold" / "NO KEY" / "KEY? (401)". */
    private fun pollFarm(c: Context): String {
        val st = state(c)
        val sp = secret(c)
        if (sp == null) { st.edit().putString("farm_err", "API key storage unavailable").apply(); return "SECURE STORAGE UNAVAILABLE" }
        val key = sp.getString("key", null)?.trim().orEmpty()
        if (farmId(c).isEmpty()) { st.edit().putString("farm_err", "Farm ID not set").apply(); return "NO FARM ID" }
        if (key.isEmpty()) { st.edit().putString("farm_err", "API key not set").apply(); return "NO KEY" }
        return try {
            val (code, body) = get("https://api.sunflower-land.com/community/farms/${farmId(c)}", mapOf("x-api-key" to key))
            when {
                code == 403 && body.contains("1010") -> { st.edit().putString("farm_err", "HTTP 403 Cloudflare 1010 (client blocked)").apply(); "FARM BLOCKED (403/1010)" }
                code == 401 || code == 403 -> { st.edit().putString("farm_err", "HTTP $code (key rejected / VIP expired?)").apply(); "KEY? ($code)" }
                code != 200 -> { st.edit().putString("farm_err", "HTTP $code").apply(); "FARM ERROR HTTP $code" }
                else -> {
                    val d = JSONObject(body); val farm = d.optJSONObject("farm") ?: d
                    val nowMs = System.currentTimeMillis()
                    val wf = SimpleDateFormat("EEE HH:mm", Locale.getDefault())
                    fun info(cc: FarmCalc.Calc) = "base ${FarmCalc.fmtDuration(cc.baseMs)} [${cc.baseSource}] perm: ${cc.permanent}"
                    val ed = st.edit().putString("boosts", FarmCalc.activeBoosts(farm, nowMs))
                    val counts = ArrayList<String>()
                    for ((k, kind) in KINDS) {
                        val cc = FarmCalc.calc(farm, kind, nowMs)
                        ed.putString(k, cc.readyAt.joinToString(",")).putString(k + "_info", info(cc))
                            .putString(k + "_win", FarmCalc.activeWindows(farm, kind, nowMs) { wf.format(Date(it.toLong())) })
                        counts += "${cc.readyAt.size} ${kind.label.lowercase()}"
                    }
                    ed.putString("crimstone_mines", FarmCalc.crimstoneMinesLeft(farm).joinToString(","))
                    ed.putLong("farm_updated", System.currentTimeMillis() / 1000).putLong("farm_at", System.currentTimeMillis())
                        .remove("farm_err").apply()
                    "FARM OK (${counts.joinToString(", ")})"
                }
            }
        } catch (e: Exception) {
            st.edit().putString("farm_err", e.javaClass.simpleName).apply(); "FARM ERROR ${e.javaClass.simpleName}"
        }
    }

    private fun pollFx(c: Context): String {
        val sources = listOf<Triple<String, String, (JSONObject) -> Double>>(
            Triple("kraken", "https://api.kraken.com/0/public/Ticker?pair=EURUSD") { d ->
                val r = d.getJSONObject("result"); val t = r.getJSONObject(r.keys().next())
                (t.getJSONArray("a").getString(0).toDouble() + t.getJSONArray("b").getString(0).toDouble()) / 2 },
            Triple("coinbase", "https://api.coinbase.com/v2/exchange-rates?currency=EUR") { d ->
                d.getJSONObject("data").getJSONObject("rates").getString("USD").toDouble() },
            Triple("ecb", "https://api.frankfurter.dev/v1/latest?base=EUR&symbols=USD") { d -> d.getJSONObject("rates").getDouble("USD") },
            Triple("ecb", "https://api.frankfurter.app/latest?from=EUR&to=USD") { d -> d.getJSONObject("rates").getDouble("USD") })
        var last = "no source"
        for ((name, url, parse) in sources) try {
            val (code, body) = get(url)
            if (code != 200) throw Exception("HTTP $code")
            val rate = parse(JSONObject(body))
            if (rate !in 0.5..2.5) throw Exception("implausible")
            state(c).edit().putString("fx", String.format(Locale.US, "%.4f", rate)).putString("fx_src", name)
                .putLong("fx_at", System.currentTimeMillis()).remove("fx_err").apply()
            return String.format(Locale.US, "FX OK %.4f (%s)", rate, name)
        } catch (e: Exception) { last = "$name: ${e.message ?: e.javaClass.simpleName}" }
        state(c).edit().putString("fx_err", last).apply()
        return "FX ERROR $last"
    }

    /**
     * FLOWER/USD (Sunflower Land token, Base). Keyless public sources, first that answers wins:
     *  1. CoinGecko simple price, id "flower-2"      {"flower-2":{"usd":0.1167}}
     *  2. sfl.world exchange (the game community's price tool; the key is still called "sfl", it is the same token)
     *  3. DexScreener token pairs, highest-liquidity pair priceUsd
     */
    private fun pollFlower(c: Context): String {
        val sources = listOf<Triple<String, String, (JSONObject) -> Double>>(
            Triple("coingecko", "https://api.coingecko.com/api/v3/simple/price?ids=flower-2&vs_currencies=usd") { d ->
                d.getJSONObject("flower-2").getDouble("usd") },
            Triple("sfl.world", "https://sfl.world/api/v1.1/exchange") { d -> d.getJSONObject("sfl").getDouble("usd") },
            Triple("dexscreener", "https://api.dexscreener.com/latest/dex/tokens/0x3E12b9d6A4D12cd9b4a6d613872d0Eb32f68b380") { d ->
                val a = d.getJSONArray("pairs"); var best = 0.0; var liq = -1.0
                for (i in 0 until a.length()) { val p = a.getJSONObject(i)
                    if (p.getJSONObject("baseToken").optString("symbol") != "FLOWER") continue
                    val l = p.optJSONObject("liquidity")?.optDouble("usd", 0.0) ?: 0.0
                    if (l > liq) { liq = l; best = p.getString("priceUsd").toDouble() } }
                best })
        var last = "no source"
        for ((name, url, parse) in sources) try {
            val (code, body) = get(url)
            if (code != 200) throw Exception("HTTP $code")
            val v = parse(JSONObject(body))
            if (!(v > 0.0001 && v < 100.0)) throw Exception("implausible")
            state(c).edit().putString("flower", String.format(Locale.US, "%.5f", v)).putString("flower_src", name)
                .putLong("flower_at", System.currentTimeMillis()).remove("flower_err").apply()
            return String.format(Locale.US, "FLOWER OK %.4f (%s)", v, name)
        } catch (e: Exception) { last = "$name: ${e.message ?: e.javaClass.simpleName}" }
        state(c).edit().putString("flower_err", last).apply()
        return "FLOWER ERROR $last"
    }

    fun payload(c: Context): String {
        val st = state(c)
        val fxAt = st.getLong("fx_at", 0)
        val fx = JSONObject().put("eurusd", st.getString("fx", null)?.toDoubleOrNull() ?: JSONObject.NULL)
            .put("source", st.getString("fx_src", null) ?: JSONObject.NULL)
            .put("date", if (fxAt > 0) SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(fxAt)) else JSONObject.NULL)
            .put("updated", if (fxAt > 0) fxAt / 1000 else JSONObject.NULL)
            .put("error", st.getString("fx_err", null) ?: JSONObject.NULL)
        val flAt = st.getLong("flower_at", 0)
        val flower = JSONObject().put("usd", st.getString("flower", null)?.toDoubleOrNull() ?: JSONObject.NULL)
            .put("source", st.getString("flower_src", null) ?: JSONObject.NULL)
            .put("updated", if (flAt > 0) flAt / 1000 else JSONObject.NULL)
            .put("error", st.getString("flower_err", null) ?: JSONObject.NULL)
        val upd = st.getLong("farm_updated", 0).takeIf { it > 0 }
        val err = st.getString("farm_err", null)
        return JSONObject()
            .apply { for ((k, _) in KINDS) put(k, summary(msList(st.getString(k, null)), upd, err)) }
            .put("fx", fx).put("flower", flower).put("now", System.currentTimeMillis() / 1000).toString()
    }

    /** Blocking. Polls what is due, then pushes /farm to the watch. */
    fun run(c: Context, force: Boolean = false, forceFarm: Boolean = false, tap: Boolean = false): String {
        val st = state(c); val now = System.currentTimeMillis()
        // v1.7 tap: farm + FX fetched now, unless the last tap-fetch was < 60 s ago (then only the cached data is re-pushed).
        val tapOk = tap && now - st.getLong("tap_at", 0) > FARM_MIN_GAP_MS
        if (tapOk) st.edit().putLong("tap_at", now).apply()
        val farmDue = if (tap) tapOk || st.contains("farm_err") && now - st.getLong("farm_at", 0) > FARM_MIN_GAP_MS
            else force || now - st.getLong("farm_at", 0) > FARM_EVERY_MS || st.contains("farm_err") ||
                (forceFarm && now - st.getLong("farm_at", 0) > FARM_MIN_GAP_MS)
        val fxDue = if (tap) tapOk || now - st.getLong("fx_at", 0) > FX_EVERY_MS
            else force || now - st.getLong("fx_at", 0) > FX_EVERY_MS || st.contains("fx_err")
        val fx = if (fxDue) pollFx(c)
                 else "FX OK ${st.getString("fx", "?")} (cached)"
        val flowerDue = if (tap) tapOk || now - st.getLong("flower_at", 0) > FX_EVERY_MS
            else force || now - st.getLong("flower_at", 0) > FLOWER_EVERY_MS || st.contains("flower_err")
        val flower = if (flowerDue) pollFlower(c) else "FLOWER OK ${st.getString("flower", "?")} (cached)"
        val farm = if (farmDue) pollFarm(c)
                   else "FARM OK (cached)"
        val push = try {
            val req = PutDataMapRequest.create("/farm").apply {
                dataMap.putString("json", payload(c)); dataMap.putLong("ts", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Tasks.await(Wearable.getDataClient(c).putDataItem(req), 15, TimeUnit.SECONDS); "→ watch OK"
        } catch (e: Exception) { "→ watch ERROR ${e.javaClass.simpleName}" }
        return "$fx\n$flower\n$farm $push"
    }

    /** Human check vs the game: counts + next ready time (phone's local clock) per family. */
    fun debug(c: Context): String {
        val st = state(c); val now = System.currentTimeMillis()
        val fmt = SimpleDateFormat("EEE HH:mm", Locale.getDefault())
        fun line(label: String, key: String): String {
            val ra = msList(st.getString(key, null))
            if (ra.isEmpty()) return "$label: no data"
            val ready = ra.count { now > it }
            val next = ra.filter { now <= it }.minOrNull()
            val last = ra.maxOrNull()!!
            return "$label: $ready/${ra.size} ready" +
                (if (next != null) ", next ${fmt.format(Date(next))}" else "") +
                (if (last > now) ", all ${fmt.format(Date(last))}" else "")
        }
        val at = st.getLong("farm_at", 0)
        fun extra(key: String) = "\n   ${st.getString(key + "_info", "base ?")}\n   windows: ${st.getString(key + "_win", "?")}"
        val mines = st.getString("crimstone_mines", "").orEmpty()
        return KINDS.joinToString("\n") { (k, kind) -> line(kind.label, k) + extra(k) } +
            (if (mines.isNotEmpty()) "\n   crimstone minesLeft: $mines" else "") +
            (if (at > 0) "\nFarm read ${fmt.format(Date(at))}" else "") +
            "\nFLOWER/USD: ${st.getString("flower", "--")} (${st.getString("flower_src", "?")})"
    }
}
