package dev.sflwatch.farm

import com.google.android.gms.wearable.*

/** Receives the JSON the phone app pushes through the Data Layer and refreshes every complication. */
class PhoneListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        for (e in events) if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == "/farm") {
            val json = DataMapItem.fromDataItem(e.dataItem).dataMap.getString("json") ?: continue
            FarmRepo.store(applicationContext, json); FarmRepo.requestUpdateAll(applicationContext)
        }
    }
}
