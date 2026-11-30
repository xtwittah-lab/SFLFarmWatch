package dev.sflwatch.farm

import android.app.Activity
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import com.google.android.gms.wearable.Wearable

/**
 * v1.6 tap target of the Wood/Gold/Iron/Crimstone complications. Invisible: short haptic + "↻" toast, then
 * asks the phone (MessageClient "/refresh", body "farm") for a fresh farm + EUR/USD read and finishes at once.
 * The phone answers through the Data Layer (/farm) -> PhoneListener stores it and updates ALL farm + FX sources.
 * Phone not reachable: nothing is lost, the last data stays and the watch keeps counting down by itself.
 */
class RefreshActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val app = applicationContext
        try {
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) { }
        Toast.makeText(app, "↻", Toast.LENGTH_SHORT).show()
        val unreachable = { Toast.makeText(app, "↻ phone not reachable", Toast.LENGTH_SHORT).show() }
        try {
            val mc = Wearable.getMessageClient(app)
            Wearable.getNodeClient(app).connectedNodes
                .addOnSuccessListener { nodes ->
                    if (nodes.isEmpty()) unreachable()
                    else nodes.forEach { n -> mc.sendMessage(n.id, "/refresh", "farm".toByteArray()).addOnFailureListener { unreachable() } }
                }
                .addOnFailureListener { unreachable() }
        } catch (_: Exception) { unreachable() }
        FarmRepo.requestUpdateAll(app)   // re-render now from the cached data (all 4 farm sources + both FX)
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
