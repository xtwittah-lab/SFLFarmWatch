package dev.sflwatch.farm

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.widget.*
import androidx.work.*
import com.google.android.gms.wearable.*
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

object Sync {
    fun prefs(c: Context) = c.getSharedPreferences("sflwatch", 0)

    /** Blocking: farm + EUR/USD + FLOWER price (all internet, computed on the phone), then pushed to the watch. */
    fun run(c: Context, forceFx: Boolean = false, forceFarm: Boolean = false, tap: Boolean = false): String {
        val s = "${java.util.Date()}\n${FarmSync.run(c, forceFx, forceFarm, tap)}"
        prefs(c).edit().putString("status", s).apply()
        return s
    }

    /** Every 15 minutes (the WorkManager minimum for periodic work). */
    fun schedule(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork("sflwatch",
        ExistingPeriodicWorkPolicy.UPDATE,
        PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())

    fun now(c: Context, forceFarm: Boolean = false) = WorkManager.getInstance(c).enqueue(
        OneTimeWorkRequestBuilder<SyncWorker>().setInputData(workDataOf("forceFarm" to forceFarm)).build())

    /** Watch complication tap. One job at a time (KEEP drops taps while one runs); FarmSync applies the 60 s cooldown. */
    fun tap(c: Context) = WorkManager.getInstance(c).enqueueUniqueWork("tap", ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<SyncWorker>().setInputData(workDataOf("forceFarm" to true, "tap" to true)).build())
}

class SyncWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        Sync.run(applicationContext, forceFarm = inputData.getBoolean("forceFarm", false), tap = inputData.getBoolean("tap", false))
        return Result.success() }
}

/** Receives "/refresh" messages from the watch (tap on a complication, or the Refresh button). */
class WatchListener : WearableListenerService() {
    override fun onMessageReceived(m: MessageEvent) {
        if (m.path != "/refresh") return
        if (String(m.data ?: ByteArray(0)) == "farm") Sync.tap(applicationContext)
        else Sync.now(applicationContext, forceFarm = true)
    }
}

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Sync.schedule(this)
        val ctx = this@MainActivity
        val out = TextView(this).apply { textSize = 13f; text = Sync.prefs(ctx).getString("status", "no sync yet") }
        val dbg = TextView(this).apply { textSize = 13f; text = "\n" + FarmSync.debug(ctx) }
        val keyState = TextView(this)
        fun refreshKeyState() { keyState.text = if (FarmSync.hasKey(ctx)) "Sunflower API key: saved ●●●●●●●●"
            else FarmSync.secureError?.let { "⚠ $it" } ?: "Sunflower API key: NOT set" }
        refreshKeyState()
        val key = EditText(this).apply {
            hint = "Paste your Sunflower API key (leave empty = keep)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
        }
        val farmId = EditText(this).apply {
            setText(FarmSync.farmId(ctx)); inputType = InputType.TYPE_CLASS_NUMBER; hint = "Your farm ID (numbers only)"
        }
        val go = Button(this).apply { text = "Save + sync now"; setOnClickListener {
            val k = key.text.toString().trim()
            val saved = k.isEmpty() || FarmSync.setKey(ctx, k)
            key.setText("")
            FarmSync.setFarmId(ctx, farmId.text.toString().trim())
            refreshKeyState()
            if (!saved) { refreshKeyState(); out.text = "Key NOT saved: ${FarmSync.secureError}"; return@setOnClickListener }
            out.text = "Syncing…"
            thread { val s = Sync.run(applicationContext, forceFx = true); runOnUiThread { out.text = s; dbg.text = "\n" + FarmSync.debug(ctx) } } } }
        val clear = Button(this).apply { text = "Delete saved key"; setOnClickListener {
            FarmSync.setKey(ctx, ""); refreshKeyState() } }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 80, 40, 40)
            addView(TextView(context).apply { text = "Sunflower Land farm timers + EUR/USD + FLOWER/USD → Watch\n(every 15 min, and when you tap a farm item on the watch; max 1 API call per minute)\nUnofficial fan project, not affiliated with Sunflower Land." })
            addView(TextView(context).apply { text = "\nSunflower Land" }); addView(keyState); addView(key)
            addView(TextView(context).apply { text = "Farm ID" }); addView(farmId)
            addView(go); addView(clear); addView(out); addView(dbg) }
        setContentView(ScrollView(this).apply { addView(col) })
    }
}
