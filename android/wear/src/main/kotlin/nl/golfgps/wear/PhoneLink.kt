package nl.golfgps.wear

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import nl.golfgps.core.Packet

/**
 * Wisselt rondes uit met de telefoon, en neemt tas, handicap en vlag over. Valt de verbinding weg, dan bewaart Android het laatste
 * bericht en komt dat later aan. Zonder telefoon gebeurt er niets.
 */
class PhoneLink(context: Context, private val model: Model) : DataClient.OnDataChangedListener {
    private val client = Wearable.getDataClient(context)
    private var sent: Packet? = null

    fun start() {
        client.addListener(this)
        // Wat er binnenkwam terwijl de app dicht was.
        client.getDataItems(Uri.parse("wear://*$FROM_PHONE")).addOnSuccessListener { items ->
            items.forEach(::receive)
            items.release()
        }
    }

    fun stop() {
        client.removeListener(this)
    }

    /** Stuurt alleen als er iets veranderd is. */
    fun send() {
        val packet = Packet(rounds = model.rounds)
        if (packet == sent) return
        sent = packet
        client.putDataItem(PutDataRequest.create(TO_PHONE).setData(Model.json.encodeToString(packet).toByteArray()).setUrgent())
            .addOnFailureListener { sent = null }
    }

    override fun onDataChanged(events: DataEventBuffer) = events.filter { it.type == DataEvent.TYPE_CHANGED }.forEach { receive(it.dataItem) }

    private fun receive(item: DataItem) {
        if (item.uri.path != FROM_PHONE) return
        val text = item.data?.decodeToString() ?: return
        // Een telefoon met een andere versie kan iets onleesbaars sturen: dan blijft alles zoals het is.
        val packet = try { Model.json.decodeFromString<Packet>(text) } catch (_: IllegalArgumentException) { return }
        model.receive(packet)
    }

    companion object {
        const val FROM_PHONE = "/phone"
        const val TO_PHONE = "/watch"
    }
}
