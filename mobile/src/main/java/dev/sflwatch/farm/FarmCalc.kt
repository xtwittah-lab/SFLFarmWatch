package dev.sflwatch.farm

import org.json.JSONObject
import java.util.Locale

/**
 * Port of the Sunflower Land ready-time logic (github sunflower-land/sunflower-land, main, Nov 2026),
 * (re-implemented from the public game source; facts only, no game assets):
 *  - chop.ts getTreeReadyAt / resourceNodes.ts getMineReadyAt:
 *      computeReadyAt(startedAt = choppedAt|minedAt, baseDurationMs, windows)
 *    baseDurationMs already contains the PERMANENT boosts (skills, beavers, shark).
 *  - Base duration per node, in order:
 *      1. node baseDurationMs (current game writes it) -> + temporary windows
 *      2. legacy stone/wood.boostedTime (pre-window snapshots) -> used as the full cycle, NO windows
 *         (the legacy value already had the then-active temporary boosts folded in; the
 *          observed 12.98 h cycle in the Nov snapshot equals boostedTime exactly)
 *      3. inferred permanent boosts (what a chop/mine today would bake) -> + temporary windows
 *         trees: 2h x0.5 (Apprentice|Foreman Beaver built anywhere, no stacking) x Tree Charge 0.9/0.875/0.85
 *         gold : 24h x Midas Sprint 0.9/0.875/0.85 x Midas Rush 0.8/0.75/0.7 x Pickaxe Shark 0.85
 *                (Shark counts when worn by the main bumpkin OR any farm hand - wearables.ts isWearableActive)
 *  - boostWindows.ts: TEMPORARY boosts = speed windows. Nothing is hardcoded; a boost only counts
 *    while a window [createdAt, min(createdAt + EXPIRY + extendedMs, removedAt)] or a
 *    boostHistory[name] {from,to} covers the time.
 *      trees: Super/Time Warp Totem 2x (merged, no stacking), Timber Hourglass 1.35x, Badger Shrine 1.35x
 *      gold : Super/Time Warp Totem 2x (merged, no stacking), Ore Hourglass 2x, Mole Shrine 1.35x
 *    EXPIRY (collectibleBuilt.ts): Time Warp Totem 4h, Super Totem 7d, Timber Hourglass 4h,
 *    Ore Hourglass 5h, Badger/Mole Shrine 7d.
 *    iron: 8h x Iron Hustle 0.7/0.65/0.6; windows = gold's (totems, Ore Hourglass, Mole Shrine)
 *    crimstone: 24h x Crimstone Clam 0.9 x Crimstone Amulet 0.8 (bumpkin or farm hand) x Fireside
 *               Alchemist 0.85/0.75/0.6; windows = Mole Shrine only. minesLeft does not change the timer.
 *  - A node is ready when now > readyAt.
 */
object FarmCalc {
    const val TREE_RECOVERY_MS = 2L * 60 * 60 * 1000
    const val GOLD_RECOVERY_MS = 24L * 60 * 60 * 1000
    const val IRON_RECOVERY_MS = 8L * 60 * 60 * 1000         // constants.ts IRON_RECOVERY_TIME
    const val CRIMSTONE_RECOVERY_MS = 24L * 60 * 60 * 1000   // constants.ts CRIMSTONE_RECOVERY_TIME

    /** Resource families. key = farm JSON object, inner = timer object, start = timestamp field. */
    enum class Kind(val key: String, val inner: String, val start: String, val label: String) {
        WOOD("trees", "wood", "choppedAt", "Trees"), GOLD("gold", "stone", "minedAt", "Gold"),
        IRON("iron", "stone", "minedAt", "Iron"), CRIMSTONE("crimstones", "stone", "minedAt", "Crimstone")
    }
    private const val H = 60L * 60 * 1000
    val EXPIRY = mapOf(
        "Time Warp Totem" to 4 * H, "Super Totem" to 7 * 24 * H,
        "Timber Hourglass" to 4 * H, "Ore Hourglass" to 5 * H,
        "Badger Shrine" to 7 * 24 * H, "Mole Shrine" to 7 * 24 * H)
    private val SKILL_RANKS = mapOf(
        "Tree Charge" to listOf(0.9, 0.875, 0.85),
        "Midas Sprint" to listOf(0.9, 0.875, 0.85),
        "Midas Rush" to listOf(0.8, 0.75, 0.7),
        "Iron Hustle" to listOf(0.7, 0.65, 0.6),          // bumpkinSkills.ts growthMultiplier
        "Fireside Alchemist" to listOf(0.85, 0.75, 0.6))
    private val TREE_BOOSTS = listOf("Timber Hourglass" to 1.35, "Badger Shrine" to 1.35)
    private val GOLD_BOOSTS = listOf("Ore Hourglass" to 2.0, "Mole Shrine" to 1.35)

    data class Window(val from: Double, val to: Double, val speed: Double, val name: String = "")

    /** Per-family result incl. what the debug line shows. */
    data class Calc(val readyAt: List<Long>, val baseMs: Double?, val baseSource: String, val permanent: String)

    // ---------- helpers ----------
    private fun num(o: JSONObject?, k: String): Double? =
        if (o != null && o.has(k) && !o.isNull(k)) o.optDouble(k).takeIf { !it.isNaN() } else null

    private fun placements(farm: JSONObject, name: String): List<JSONObject> {
        val sources = listOf(
            farm.optJSONObject("collectibles"),
            farm.optJSONObject("home")?.optJSONObject("collectibles"),
            farm.optJSONObject("interior")?.optJSONObject("ground")?.optJSONObject("collectibles"),
            farm.optJSONObject("interior")?.optJSONObject("level_one")?.optJSONObject("collectibles"))
        val out = ArrayList<JSONObject>()
        for (s in sources) { val a = s?.optJSONArray(name) ?: continue; for (i in 0 until a.length()) a.optJSONObject(i)?.let { out.add(it) } }
        return out
    }

    /** collectibleBuilt.ts isCollectibleBuilt: readyAt <= now, has coordinates, not used. */
    fun isBuilt(farm: JSONObject, name: String, nowMs: Long): Boolean = placements(farm, name).any { p ->
        (num(p, "readyAt") ?: 0.0) <= nowMs && p.has("coordinates") && !p.isNull("coordinates") && !p.optBoolean("used", false)
    }

    private fun skillLevel(farm: JSONObject, name: String): Int {
        val lvl = farm.optJSONObject("bumpkin")?.optJSONObject("skills")?.optInt(name, 0) ?: 0
        return lvl.coerceIn(0, SKILL_RANKS[name]?.size ?: lvl)
    }

    /** wearables.ts isWearableActive: main bumpkin OR any farm hand (farmHands.bumpkins[*].equipped). */
    fun isWearableActive(farm: JSONObject, item: String): Boolean {
        fun has(eq: JSONObject?) = eq != null && eq.keys().asSequence().any { eq.optString(it) == item }
        if (has(farm.optJSONObject("bumpkin")?.optJSONObject("equipped"))) return true
        val hands = farm.optJSONObject("farmHands")?.optJSONObject("bumpkins") ?: return false
        return hands.keys().asSequence().any { has(hands.optJSONObject(it)?.optJSONObject("equipped")) }
    }

    // ---------- permanent boosts (inferred base) ----------
    fun treeRecoveryMs(farm: JSONObject, nowMs: Long): Pair<Double, String> {
        var ms = TREE_RECOVERY_MS.toDouble(); val parts = ArrayList<String>()
        val foreman = isBuilt(farm, "Foreman Beaver", nowMs); val apprentice = isBuilt(farm, "Apprentice Beaver", nowMs)
        if (foreman || apprentice) { ms *= 0.5; parts += (if (foreman) "Foreman" else "Apprentice") + " Beaver x0.5" }
        skillLevel(farm, "Tree Charge").takeIf { it > 0 }?.let { val m = SKILL_RANKS.getValue("Tree Charge")[it - 1]; ms *= m; parts += "Tree Charge x$m" }
        return ms to parts.joinToString(", ").ifEmpty { "none" }
    }

    fun goldRecoveryMs(farm: JSONObject): Pair<Double, String> {
        var ms = GOLD_RECOVERY_MS.toDouble(); val parts = ArrayList<String>()
        if (isWearableActive(farm, "Pickaxe Shark")) { ms *= 0.85; parts += "Pickaxe Shark x0.85" }
        for (s in listOf("Midas Sprint", "Midas Rush")) skillLevel(farm, s).takeIf { it > 0 }?.let {
            val m = SKILL_RANKS.getValue(s)[it - 1]; ms *= m; parts += "$s x$m" }
        return ms to parts.joinToString(", ").ifEmpty { "none" }
    }

    /** ironMine.ts getIronRecoveryTimeForDisplay: 8h x Iron Hustle (0.7/0.65/0.6). */
    fun ironRecoveryMs(farm: JSONObject): Pair<Double, String> {
        var ms = IRON_RECOVERY_MS.toDouble(); val parts = ArrayList<String>()
        skillLevel(farm, "Iron Hustle").takeIf { it > 0 }?.let { val m = SKILL_RANKS.getValue("Iron Hustle")[it - 1]; ms *= m; parts += "Iron Hustle x$m" }
        return ms to parts.joinToString(", ").ifEmpty { "none" }
    }

    /** mineCrimstone.ts getCrimstoneRecoveryTimeForDisplay: 24h x Crimstone Clam 0.9 x Crimstone Amulet 0.8 x Fireside Alchemist. */
    fun crimstoneRecoveryMs(farm: JSONObject, nowMs: Long): Pair<Double, String> {
        var ms = CRIMSTONE_RECOVERY_MS.toDouble(); val parts = ArrayList<String>()
        if (isBuilt(farm, "Crimstone Clam", nowMs)) { ms *= 0.9; parts += "Crimstone Clam x0.9" }
        if (isWearableActive(farm, "Crimstone Amulet")) { ms *= 0.8; parts += "Crimstone Amulet x0.8" }
        skillLevel(farm, "Fireside Alchemist").takeIf { it > 0 }?.let { val m = SKILL_RANKS.getValue("Fireside Alchemist")[it - 1]; ms *= m; parts += "Fireside Alchemist x$m" }
        return ms to parts.joinToString(", ").ifEmpty { "none" }
    }

    fun recoveryMs(farm: JSONObject, kind: Kind, nowMs: Long): Pair<Double, String> = when (kind) {
        Kind.WOOD -> treeRecoveryMs(farm, nowMs); Kind.GOLD -> goldRecoveryMs(farm)
        Kind.IRON -> ironRecoveryMs(farm); Kind.CRIMSTONE -> crimstoneRecoveryMs(farm, nowMs)
    }

    // ---------- temporary windows (boostWindows.ts) ----------
    private fun mergeWindows(ws: List<Window>): List<Window> {
        if (ws.size <= 1) return ws
        val sorted = ws.sortedBy { it.from }
        val out = mutableListOf(sorted[0])
        for (i in 1 until sorted.size) {
            val last = out.last(); val cur = sorted[i]
            if (cur.speed == last.speed && cur.from <= last.to) out[out.size - 1] = last.copy(to = maxOf(last.to, cur.to))
            else out.add(cur)
        }
        return out
    }

    fun boostWindows(farm: JSONObject, name: String, speed: Double): List<Window> {
        val live = placements(farm, name).mapNotNull { p ->
            val from = num(p, "createdAt") ?: return@mapNotNull null
            val expiry = from + EXPIRY.getValue(name) + (num(p, "extendedMs") ?: 0.0)
            val to = num(p, "removedAt")?.let { minOf(expiry, it) } ?: expiry
            Window(from, to, speed, name)
        }
        val hist = farm.optJSONObject("boostHistory")?.optJSONArray(name)
        val history = (0 until (hist?.length() ?: 0)).mapNotNull { i ->
            val w = hist!!.optJSONObject(i) ?: return@mapNotNull null
            val f = num(w, "from"); val t = num(w, "to")
            if (f == null || t == null) null else Window(f, t, speed, name)
        }
        return mergeWindows((live + history).filter { it.to > it.from })
    }

    private fun totems(farm: JSONObject) =
        mergeWindows(boostWindows(farm, "Super Totem", 2.0) + boostWindows(farm, "Time Warp Totem", 2.0)).map { it.copy(name = "Totem") }
    fun treeWindows(farm: JSONObject) = totems(farm) + TREE_BOOSTS.flatMap { (n, s) -> boostWindows(farm, n, s) }
    fun goldWindows(farm: JSONObject) = totems(farm) + GOLD_BOOSTS.flatMap { (n, s) -> boostWindows(farm, n, s) }
    /** getMineBoostWindows: iron = gold (totems, Ore Hourglass 2x, Mole Shrine 1.35x); crimstone = Mole Shrine only. */
    fun windows(farm: JSONObject, kind: Kind): List<Window> = when (kind) {
        Kind.WOOD -> treeWindows(farm); Kind.GOLD, Kind.IRON -> goldWindows(farm)
        Kind.CRIMSTONE -> boostWindows(farm, "Mole Shrine", 1.35)
    }

    fun computeReadyAt(startedAt: Double, baseDurationMs: Double, windows: List<Window>): Double {
        if (baseDurationMs <= 0) return startedAt
        val clipped = windows.map { it.copy(from = maxOf(it.from, startedAt)) }.filter { it.to > it.from }
        var accumulated = 0.0
        var tailStart = startedAt
        if (clipped.isNotEmpty()) {
            val bounds = (listOf(startedAt) + clipped.flatMap { listOf(it.from, it.to) }).toSortedSet().toList()
            for (i in 0 until bounds.size - 1) {
                val from = bounds[i]; val to = bounds[i + 1]; val mid = (from + to) / 2
                val speed = clipped.fold(1.0) { acc, w -> if (w.from <= mid && mid < w.to) acc * w.speed else acc }
                val work = (to - from) * speed
                if (accumulated + work >= baseDurationMs) return from + (baseDurationMs - accumulated) / speed
                accumulated += work
            }
            tailStart = bounds.last()
        }
        return tailStart + (baseDurationMs - accumulated)
    }

    // ---------- per family ----------
    fun calc(farm: JSONObject, kind: Kind, nowMs: Long = System.currentTimeMillis()): Calc {
        val (inferred, perm) = recoveryMs(farm, kind, nowMs)
        val nodes = farm.optJSONObject(kind.key) ?: return Calc(emptyList(), null, "no nodes", perm)
        val windows = windows(farm, kind)
        val out = ArrayList<Long>(); val sources = LinkedHashMap<String, Int>(); var shownBase: Double? = null
        for (id in nodes.keys()) {
            val node = nodes.optJSONObject(id) ?: continue
            val r = node.optJSONObject(kind.inner)
            val start = num(r, kind.start)
            if (start == null) { out.add(0); continue }           // never chopped/mined -> ready
            val stored = num(r, "baseDurationMs"); val legacy = num(r, "boostedTime")
            val (ready, src, base) = when {
                stored != null -> Triple(computeReadyAt(start, stored, windows), "node", stored)
                legacy != null && legacy > 0 -> Triple(start + legacy, "legacy", legacy)
                else -> Triple(computeReadyAt(start, inferred, windows), "inferred", inferred)
            }
            sources[src] = (sources[src] ?: 0) + 1
            if (shownBase == null || src != "legacy") shownBase = base
            out.add(Math.ceil(ready).toLong())
        }
        return Calc(out.sorted(), shownBase, sources.entries.joinToString("+") { "${it.key}:${it.value}" }.ifEmpty { "none" }, perm)
    }

    fun calc(farm: JSONObject, gold: Boolean, nowMs: Long = System.currentTimeMillis()) = calc(farm, if (gold) Kind.GOLD else Kind.WOOD, nowMs)

    /** Back-compat. */
    fun readyTimes(farm: JSONObject, gold: Boolean, nowMs: Long = System.currentTimeMillis()) = calc(farm, gold, nowMs).readyAt

    /** Crimstone minesLeft per node (1..5; the 5th mine of a cycle gives the bonus), for the debug line. */
    fun crimstoneMinesLeft(farm: JSONObject): List<Int> {
        val n = farm.optJSONObject("crimstones") ?: return emptyList()
        return n.keys().asSequence().mapNotNull { n.optJSONObject(it)?.optInt("minesLeft", -1)?.takeIf { v -> v >= 0 } }.toList()
    }

    /** Temporary windows active at nowMs for one family, e.g. "Mole Shrine 1.35x→Fri 22:08" / "none". */
    fun activeWindows(farm: JSONObject, kind: Kind, nowMs: Long, fmt: (Double) -> String): String =
        windows(farm, kind).filter { it.from <= nowMs && nowMs < it.to }
            .joinToString(", ") { "${it.name} ${fmtSpeed(it.speed)}x→${fmt(it.to)}" }.ifEmpty { "none" }

    fun activeWindows(farm: JSONObject, gold: Boolean, nowMs: Long, fmt: (Double) -> String) =
        activeWindows(farm, if (gold) Kind.GOLD else Kind.WOOD, nowMs, fmt)

    private fun fmtSpeed(s: Double) = if (s == Math.floor(s)) s.toInt().toString() else String.format(Locale.US, "%.2f", s)

    fun fmtDuration(ms: Double?): String = when {
        ms == null -> "?"
        ms >= 3 * H -> String.format(Locale.US, "%.2fh", ms / H)
        else -> String.format(Locale.US, "%.1fm", ms / 60000)
    }

    /** All temporary boosts active now (both families), kept for older callers. */
    fun activeBoosts(farm: JSONObject, nowMs: Long): String {
        val list = listOf("Super Totem" to 2.0, "Time Warp Totem" to 2.0) + TREE_BOOSTS + GOLD_BOOSTS
        return list.filter { (n, s) -> boostWindows(farm, n, s).any { it.from <= nowMs && nowMs < it.to } }
            .joinToString(", ") { it.first }.ifEmpty { "none" }
    }
}
