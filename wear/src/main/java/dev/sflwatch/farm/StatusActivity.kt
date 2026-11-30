package dev.sflwatch.farm

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Launcher screen on the watch: shows the latest ready times and a button that asks the phone to refresh. */
class StatusActivity : Activity() {
    private lateinit var out: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val pad = (resources.displayMetrics.widthPixels * 0.12).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, pad); gravity = Gravity.CENTER_HORIZONTAL }
        out = TextView(this).apply { textSize = 13f; setTextColor(Color.WHITE); typeface = android.graphics.Typeface.MONOSPACE }
        val refresh = Button(this).apply { text = "Refresh now"; setOnClickListener { FarmRepo.askPhone(applicationContext); postDelayed({ show() }, 6000); show() } }
        listOf(out, refresh).forEach { col.addView(it) }
        setContentView(ScrollView(this).apply { addView(col) })
        show()
    }

    private fun show() {
        val f = FarmRepo.fetch(applicationContext); val now = System.currentTimeMillis() / 1000
        val fmt = SimpleDateFormat("EEE HH:mm", Locale.getDefault())
        val sb = StringBuilder()
        if (f == null) sb.append("No data yet.\nOpen the phone app, enter farm ID + API key, press 'Save + sync now'.")
        else {
            for (k in FarmKind.values()) {
                val n = k.node(f)
                val r = n?.firstReadyEpoch
                sb.append(String.format("%-9s %s\n", k.label, when {
                    r == null -> noDataText(n)
                    r <= now -> "Ready! (${n.readyCount(now)}/${n.total})"
                    else -> "${(r - now) / 3600}h ${(r - now) / 60 % 60}m  ${fmt.format(Date(r * 1000))}"
                }))
            }
            sb.append("EUR/USD  ${f.eurusd?.let { String.format(Locale.US, "%.4f", it) } ?: "--"}\n")
            sb.append("FLOWER   ${f.flowerUsd?.let { String.format(Locale.US, "%.4f", it) } ?: "--"}")
        }
        out.text = sb.toString()
    }
}
