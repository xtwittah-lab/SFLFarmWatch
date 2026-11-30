package dev.sflwatch.farm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class FarmCalcTest {
    private val H = 3_600_000.0
    private val now = 1_800_000_000_000L          // synthetic "now"
    private val report = StringBuilder()
    private fun log(s: String) { report.append(s).append('\n'); }

    /** Synthetic farm: Apprentice Beaver in interior, Tree Charge 1, Midas Sprint 1, Midas Rush 1. */
    private fun farm(start: Long, collectibles: String = "{}", nodeExtraGold: String = "", nodeExtraTree: String = "",
                     equipped: String = "{}", hands: String = "{}", history: String = "{}") = JSONObject("""{
      "bumpkin": {"skills": {"Tree Charge": 1, "Midas Sprint": 1, "Midas Rush": 1}, "equipped": $equipped},
      "farmHands": {"bumpkins": $hands},
      "trees": {"1": {"wood": {"choppedAt": $start $nodeExtraTree}}},
      "gold":  {"1": {"stone": {"minedAt": $start $nodeExtraGold}}},
      "collectibles": $collectibles,
      "home": {"collectibles": {}},
      "interior": {"ground": {"collectibles": {"Apprentice Beaver": [{"id":"b","createdAt":1700000000000,"readyAt":1700000000000,"coordinates":{"x":1,"y":1}}]}}},
      "boostHistory": $history }""")

    private fun dur(f: JSONObject, gold: Boolean, start: Long) = (FarmCalc.readyTimes(f, gold, now)[0] - start) / H

    @Test fun noWindows() = assertEquals(1000.0 + 7_200_000, FarmCalc.computeReadyAt(1000.0, 7_200_000.0, emptyList()), 0.0)

    @Test fun scenarios() {
        val s = now - 60_000L
        val mole = """{"Mole Shrine":[{"id":"m","createdAt":${now - 2 * 24 * 3_600_000L},"coordinates":{"x":1,"y":1}}]}"""
        // A: no temporary boosts -> inferred permanent only (Mole Shrine NOT hardcoded)
        val a = farm(s); val aT = dur(a, false, s); val aG = dur(a, true, s)
        log("A no temp boosts:        tree %.2f min, gold %.4f h".format(aT * 60, aG)); assertEquals(54.0, aT * 60, 0.01); assertEquals(17.28, aG, 0.001)
        // B: Mole Shrine placed 2 days ago (active, 7d) -> gold /1.35, trees unchanged
        val b = farm(s, mole); val bT = dur(b, false, s); val bG = dur(b, true, s)
        log("B Mole Shrine active:    tree %.2f min, gold %.4f h".format(bT * 60, bG)); assertEquals(54.0, bT * 60, 0.01); assertEquals(12.8, bG, 0.001)
        // C: Mole Shrine expires 2h after mining -> 2h at 1.35x then 1x: 2 + (17.28 - 2.7) = 16.58h
        val c = farm(s, """{"Mole Shrine":[{"id":"m","createdAt":${s + 2 * 3_600_000L - 7 * 24 * 3_600_000L},"coordinates":{}}]}""")
        val cG = dur(c, true, s); log("C Mole expires +2h:      gold %.4f h".format(cG)); assertEquals(16.58, cG, 0.001)
        // D: Mole Shrine + Ore Hourglass (2x 5h) multiply: 5h*2.7=13.5 work, rest 3.78/1.35=2.8h -> 7.8h
        val d = farm(s, """{"Mole Shrine":[{"id":"m","createdAt":${now - 86_400_000L},"coordinates":{}}],"Ore Hourglass":[{"id":"o","createdAt":$s,"coordinates":{}}]}""")
        val dG = dur(d, true, s); log("D Mole + Ore Hourglass:  gold %.4f h".format(dG)); assertEquals(7.8, dG, 0.001)
        // E: Super Totem + Time Warp Totem overlapping -> merged, 2x not 4x: tree 27 min
        val e = farm(s, """{"Super Totem":[{"id":"s","createdAt":${now - H.toLong()},"coordinates":{}}],"Time Warp Totem":[{"id":"t","createdAt":$s,"coordinates":{}}]}""")
        val eT = dur(e, false, s); log("E both totems (merged):  tree %.2f min".format(eT * 60)); assertEquals(27.0, eT * 60, 0.01)
        // F: Timber Hourglass 1.35x -> 40 min
        val f = farm(s, """{"Timber Hourglass":[{"id":"t","createdAt":$s,"coordinates":{}}]}""")
        val fT = dur(f, false, s); log("F Timber Hourglass:      tree %.2f min".format(fT * 60)); assertEquals(40.0, fT * 60, 0.01)
        // G: node baseDurationMs wins over inference (+windows): gold base 14.688h with Mole -> 10.88h
        val g = farm(s, mole, nodeExtraGold = ""","baseDurationMs": ${24 * H * 0.9 * 0.8 * 0.85}""")
        val gG = dur(g, true, s); log("G node baseDurationMs:   gold %.4f h".format(gG)); assertEquals(10.88, gG, 0.001)
        // H: legacy boostedTime (no baseDurationMs) is the full cycle, windows not re-applied
        val hh = farm(s, mole, nodeExtraGold = ""","boostedTime": 46742399.99999999""")
        val hG = dur(hh, true, s); log("H legacy boostedTime:    gold %.4f h".format(hG)); assertEquals(12.984, hG, 0.001)
        // I: Pickaxe Shark on main bumpkin counts, on a farm hand it doesn't
        val i1 = dur(farm(s, equipped = """{"tool":"Pickaxe Shark"}"""), true, s)
        val i2 = dur(farm(s, hands = """{"7":{"equipped":{"tool":"Pickaxe Shark"}}}"""), true, s)
        log("I Shark main / farmhand: gold %.4f h / %.4f h".format(i1, i2)); assertEquals(14.688, i1, 0.001); assertEquals(14.688, i2, 0.001)
        // J: past Mole window only in boostHistory, mining after it -> no effect
        val j = farm(s, history = """{"Mole Shrine":[{"from":${s - 8 * 86_400_000L},"to":${s - 86_400_000L}}]}""")
        val jG = dur(j, true, s); log("J expired history only:  gold %.4f h".format(jG)); assertEquals(17.28, jG, 0.001)
        // L: iron inferred = 8h x Iron Hustle; Mole Shrine applies to iron, Ore Hourglass too
        val l = JSONObject(b.toString()); l.getJSONObject("bumpkin").getJSONObject("skills").put("Iron Hustle", 2)
        l.put("iron", JSONObject("""{"1":{"stone":{"minedAt":$s}}}"""))
        val lI = (FarmCalc.calc(l, FarmCalc.Kind.IRON, now).readyAt[0] - s) / H
        log("L iron Hustle2 + Mole:   iron %.4f h".format(lI)); assertEquals(8 * 0.65 / 1.35, lI, 0.001)
        // M: crimstone: Ore Hourglass/totems do NOT apply, Mole does; Amulet on farm hand counts
        val m = farm(s, """{"Mole Shrine":[{"id":"m","createdAt":${now - 86_400_000L},"coordinates":{}}],"Ore Hourglass":[{"id":"o","createdAt":$s,"coordinates":{}}],"Super Totem":[{"id":"t","createdAt":$s,"coordinates":{}}]}""",
            hands = """{"4":{"equipped":{"necklace":"Crimstone Amulet"}}}""")
        m.getJSONObject("bumpkin").getJSONObject("skills").put("Fireside Alchemist", 1)
        m.put("crimstones", JSONObject("""{"1":{"stone":{"minedAt":$s},"minesLeft":3}}"""))
        val mC = (FarmCalc.calc(m, FarmCalc.Kind.CRIMSTONE, now).readyAt[0] - s) / H
        log("M crim Amulet+FA1+Mole:  crim %.4f h (Ore Hourglass/totem ignored)".format(mC)); assertEquals(24 * 0.8 * 0.85 / 1.35, mC, 0.001)
        // K: Beaver not built (no coordinates) -> 108 min
        val k = JSONObject(a.toString()); k.getJSONObject("interior").getJSONObject("ground").getJSONObject("collectibles")
            .getJSONArray("Apprentice Beaver").getJSONObject(0).remove("coordinates")
        val kT = dur(k, false, s); log("K beaver not placed:     tree %.2f min".format(kT * 60)); assertEquals(108.0, kT * 60, 0.01)
    }
}
