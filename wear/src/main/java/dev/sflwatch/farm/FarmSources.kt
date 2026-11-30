package dev.sflwatch.farm

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.*
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.util.Locale
import java.util.concurrent.TimeUnit

private fun pt(s: String) = PlainComplicationText.Builder(s).build()

/**
 * Wood / gold / iron / crimstone. SMALL_IMAGE = full-colour picture (type ICON keeps its colours).
 * SHORT_TEXT = "Ready!" or a live countdown that the watch itself ticks down (TimeDifferenceComplicationText),
 * switching to "Ready!" at the ready instant via a timeline entry, without waiting for new data.
 */

/**
 * Resource families. Each has a "waiting" icon and a "ready" icon (simple placeholder drawables in res/drawable-nodpi;
 * replace them with your own pictures, same file names - see docs/CUSTOM_IMAGES.md).
 */
enum class FarmKind(val label: String, val waiting: Int, val ready: Int) {
    WOOD("Wood", R.drawable.farm_wood_waiting, R.drawable.farm_wood_ready),
    GOLD("Gold", R.drawable.farm_gold_waiting, R.drawable.farm_gold_ready),
    IRON("Iron", R.drawable.farm_iron_waiting, R.drawable.farm_iron_ready),
    CRIMSTONE("Crimstone", R.drawable.farm_crimstone_waiting, R.drawable.farm_crimstone_ready);
    fun node(f: Farm?) = when (this) { WOOD -> f?.wood; GOLD -> f?.gold; IRON -> f?.iron; CRIMSTONE -> f?.crimstone }
}

internal fun noDataText(node: FarmNode?): String = when {
    node?.error?.contains("API key") == true -> "NO KEY"
    node?.error?.contains("Farm ID") == true -> "NO ID"
    node?.error?.contains("401") == true || node?.error?.contains("403") == true -> "KEY?"
    else -> "--"
}

abstract class FarmNodeSource(private val kind: FarmKind) : SuspendingTimelineComplicationDataSourceService() {
    private val far = Duration.ofDays(30)
    private val label get() = kind.label

    /** Tap = invisible RefreshActivity: asks the phone for a fresh farm + FX + FLOWER read, then finishes at once. */
    private val tapIntent by lazy {
        PendingIntent.getActivity(this, 7,
            Intent(this, RefreshActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun img(res: Int, desc: String) = SmallImageComplicationData.Builder(
        SmallImage.Builder(Icon.createWithResource(this, res), SmallImageType.ICON).build(), pt(desc)).setTapAction(tapIntent).build()

    private fun text(t: ComplicationText, desc: String) = ShortTextComplicationData.Builder(t, pt(desc)).setTapAction(tapIntent).build()

    internal fun build(type: ComplicationType, node: FarmNode?, now: Instant): ComplicationDataTimeline? {
        val readyAt = node?.firstReadyEpoch?.let { Instant.ofEpochSecond(it) }
        val ready = readyAt != null && !now.isBefore(readyAt)
        val count = node?.readyCount(now.epochSecond) ?: 0
        val desc = if (readyAt == null) "$label: no data" else if (ready) "$label ready ($count/${node!!.total})" else "$label not ready"
        return when (type) {
            ComplicationType.SHORT_TEXT -> when {
                readyAt == null -> ComplicationDataTimeline(text(pt(noDataText(node)), desc), emptyList())
                ready -> ComplicationDataTimeline(text(pt("Ready!"), desc), emptyList())
                else -> {
                    val countdown = TimeDifferenceComplicationText.Builder(
                        TimeDifferenceStyle.SHORT_DUAL_UNIT, CountDownTimeReference(readyAt))
                        .setMinimumTimeUnit(TimeUnit.MINUTES).setDisplayAsNow(false).build()
                    ComplicationDataTimeline(text(countdown, desc),
                        listOf(TimelineEntry(TimeInterval(readyAt, readyAt.plus(far)), text(pt("Ready!"), "$label ready"))))
                }
            }
            ComplicationType.SMALL_IMAGE ->
                if (readyAt == null || ready) ComplicationDataTimeline(img(if (ready) kind.ready else kind.waiting, desc), emptyList())
                else ComplicationDataTimeline(img(kind.waiting, desc),
                    listOf(TimelineEntry(TimeInterval(readyAt, readyAt.plus(far)), img(kind.ready, "$label ready"))))
            else -> null
        }
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? {
        val f = withContext(Dispatchers.IO) { FarmRepo.fetch(applicationContext) }
        return build(request.complicationType, kind.node(f), Instant.now())
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val now = Instant.now().epochSecond
        val sample = FarmNode(now + 72 * 60, listOf(now + 72 * 60), 1, now, null)
        return build(type, sample, Instant.now())?.defaultComplicationData
    }
}

class WoodSource : FarmNodeSource(FarmKind.WOOD)
class GoldSource : FarmNodeSource(FarmKind.GOLD)
class IronSource : FarmNodeSource(FarmKind.IRON)
class CrimstoneSource : FarmNodeSource(FarmKind.CRIMSTONE)

/**
 * EUR/USD (v1.4): the complication TEXT is the number only ("1.09"), the TITLE is "€/$".
 * No colour, font or icon is sent - the watch face (WFS text layer) decides how it looks,
 * and the "€/$" prefix is a separate, editable text layer on the face (or the slot's Title layer).
 */
private fun fxNumber(rate: Double?) = if (rate == null) "--" else String.format(Locale.US, "%.2f", rate)

abstract class FxBase(private val prefixed: Boolean) : SuspendingComplicationDataSourceService() {
    internal fun build(rate: Double?): ComplicationData {
        val n = fxNumber(rate)
        val text = if (prefixed) "€/$ $n" else n
        val b = ShortTextComplicationData.Builder(pt(text), pt("EUR/USD $n"))
        if (!prefixed) b.setTitle(pt("€/$"))
        return b.build()
    }
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        val f = withContext(Dispatchers.IO) { FarmRepo.fetch(applicationContext) }
        return build(f?.eurusd)
    }
    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        if (type == ComplicationType.SHORT_TEXT) build(1.09) else null
}

/** "EUR/USD" source (same component as before, so the watch keeps it selected): text "1.09", title "€/$". */
class FxSource : FxBase(false)

/** "EUR/USD with €/$" source: the old one-piece text "€/$ 1.09", for faces that want it. */
class FxPrefixedSource : FxBase(true)

/**
 * v1.7-farm-combo: Iron + Crimstone in TWO complication slots instead of four (WFS allows max 8 slots per face).
 *  - "Farm Iron+Crimstone icons" (SMALL_IMAGE): one pre-composed picture, iron rock on top, crimstone below,
 *    each in its ready or empty state (4 drawables farm_ores_iron_<r|e>_crim_<r|e>).
 *  - "Farm Iron+Crimstone text" (SHORT_TEXT): TEXT = iron "Ready!"/countdown, TITLE = crimstone "Ready!"/countdown.
 * Both switch exactly at each ready instant through timeline entries; countdowns tick on the watch itself.
 */
private fun pt2(s: String) = PlainComplicationText.Builder(s).build()

abstract class OresBase : SuspendingTimelineComplicationDataSourceService() {
    protected val far: Duration = Duration.ofDays(30)
    private val tapIntent by lazy {
        PendingIntent.getActivity(this, 7, Intent(this, RefreshActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    protected fun tap() = tapIntent
    protected fun readyAt(n: FarmNode?) = n?.firstReadyEpoch?.let { Instant.ofEpochSecond(it) }

    /** state at instant t -> data; timeline entries at every future ready instant. */
    protected fun timeline(iron: FarmNode?, crim: FarmNode?, now: Instant, at: (Instant) -> ComplicationData): ComplicationDataTimeline {
        val cuts = listOfNotNull(readyAt(iron), readyAt(crim)).filter { it.isAfter(now) }.distinct().sorted()
        val entries = cuts.mapIndexed { i, s -> TimelineEntry(TimeInterval(s, if (i + 1 < cuts.size) cuts[i + 1] else s.plus(far)), at(s)) }
        return ComplicationDataTimeline(at(now), entries)
    }

    abstract fun build(type: ComplicationType, iron: FarmNode?, crim: FarmNode?, now: Instant): ComplicationDataTimeline?

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? {
        val f = withContext(Dispatchers.IO) { FarmRepo.fetch(applicationContext) }
        return build(request.complicationType, f?.iron, f?.crimstone, Instant.now())
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val now = Instant.now().epochSecond
        return build(type, FarmNode(now - 60, listOf(now - 60), 1, now, null), FarmNode(now + 3 * 3600, listOf(now + 3 * 3600), 1, now, null),
            Instant.now())?.defaultComplicationData
    }
}

class OresIconSource : OresBase() {
    private fun res(ironReady: Boolean, crimReady: Boolean) = when {
        ironReady && crimReady -> R.drawable.farm_ores_iron_ready_crim_ready
        ironReady -> R.drawable.farm_ores_iron_ready_crim_empty
        crimReady -> R.drawable.farm_ores_iron_empty_crim_ready
        else -> R.drawable.farm_ores_iron_empty_crim_empty
    }
    override fun build(type: ComplicationType, iron: FarmNode?, crim: FarmNode?, now: Instant): ComplicationDataTimeline? {
        if (type != ComplicationType.SMALL_IMAGE) return null
        val ri = readyAt(iron); val rc = readyAt(crim)
        return timeline(iron, crim, now) { t ->
            val ir = ri != null && !t.isBefore(ri); val cr = rc != null && !t.isBefore(rc)
            SmallImageComplicationData.Builder(SmallImage.Builder(Icon.createWithResource(this, res(ir, cr)), SmallImageType.ICON).build(),
                pt2("Iron ${if (ir) "ready" else "not ready"}, crimstone ${if (cr) "ready" else "not ready"}")).setTapAction(tap()).build()
        }
    }
}

class OresTextSource : OresBase() {
    private fun noData(n: FarmNode?) = when {
        n?.error?.contains("API key") == true -> "NO KEY"
        n?.error?.contains("Farm ID") == true -> "NO ID"
        n?.error?.contains("401") == true || n?.error?.contains("403") == true -> "KEY?"
        else -> "--"
    }
    private fun part(n: FarmNode?, t: Instant): ComplicationText {
        val r = readyAt(n) ?: return pt2(noData(n))
        if (!t.isBefore(r)) return pt2("Ready!")
        return TimeDifferenceComplicationText.Builder(TimeDifferenceStyle.SHORT_DUAL_UNIT, CountDownTimeReference(r))
            .setMinimumTimeUnit(TimeUnit.MINUTES).setDisplayAsNow(false).build()
    }
    override fun build(type: ComplicationType, iron: FarmNode?, crim: FarmNode?, now: Instant): ComplicationDataTimeline? {
        if (type != ComplicationType.SHORT_TEXT) return null
        return timeline(iron, crim, now) { t ->
            ShortTextComplicationData.Builder(part(iron, t), pt2("Iron and crimstone"))
                .setTitle(part(crim, t)).setTapAction(tap()).build()
        }
    }
}

/**
 * FLOWER/USD (v1.8): SHORT_TEXT, TEXT = price in USD with 4 decimals ("0.1167"), TITLE = "FLOWER".
 * The phone fetches the price (CoinGecko -> sfl.world -> DexScreener) with the farm data and EUR/USD.
 */
private fun flowerNumber(v: Double?) = if (v == null) "--" else String.format(Locale.US, if (v >= 1.0) "%.2f" else "%.4f", v)

class FlowerSource : SuspendingComplicationDataSourceService() {
    private fun build(v: Double?): ComplicationData {
        val n = flowerNumber(v)
        return ShortTextComplicationData.Builder(pt(n), pt("FLOWER price $n USD")).setTitle(pt("FLOWER")).build()
    }
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        val f = withContext(Dispatchers.IO) { FarmRepo.fetch(applicationContext) }
        return build(f?.flowerUsd)
    }
    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        if (type == ComplicationType.SHORT_TEXT) build(0.1167) else null
}
