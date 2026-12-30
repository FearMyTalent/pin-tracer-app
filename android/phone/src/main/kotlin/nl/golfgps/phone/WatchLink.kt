package nl.golfgps.phone

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import nl.golfgps.core.Packet

/**
 * Wisselt rondes, tas, handicap en vlag uit met het horloge. Valt de verbinding weg, dan bewaart Android het laatste bericht
 * en komt dat later aan. Zonder horloge gebeurt er niets.
 */
class WatchLink(context: Context, private val model: AppModel) : DataClient.OnDataChangedListener {
    private val client = Wearable.getDataClient(context)
    private var sent: Packet? = null
    private var waitUntil = 0L

    fun start() {
        client.addListener(this)
        // Wat er binnenkwam terwijl de app dicht was.
        client.getDataItems(Uri.parse("wear://*$FROM_WATCH")).addOnSuccessListener { items ->
            items.forEach(::receive)
            items.release()
        }
    }

    fun stop() {
        client.removeListener(this)
    }

    /** Stuurt alleen als er iets veranderd is. */
    fun send() {
        val packet = model.packet()
        if (packet == sent || SystemClock.elapsedRealtime() < waitUntil) return
        sent = packet
        client.putDataItem(PutDataRequest.create(TO_WATCH).setData(packet.encode()).setUrgent())
            // Mislukt: na een minuut opnieuw. Vaker heeft geen zin, want een telefoon zonder horloge-diensten weigert altijd.
            .addOnFailureListener {
                sent = null
                waitUntil = SystemClock.elapsedRealtime() + 60_000
            }
    }

    override fun onDataChanged(events: DataEventBuffer) = events.filter { it.type == DataEvent.TYPE_CHANGED }.forEach { receive(it.dataItem) }

    private fun receive(item: DataItem) {
        if (item.uri.path != FROM_WATCH) return
        val bytes = item.data ?: return
        // Een horloge met een andere versie kan iets onleesbaars sturen: dan blijft alles zoals het is.
        val packet = try { Packet.decode(bytes) } catch (_: IllegalArgumentException) { return }
        model.receive(packet)
    }

    private companion object {
        const val TO_WATCH = "/phone"
        const val FROM_WATCH = "/watch"
    }
}
