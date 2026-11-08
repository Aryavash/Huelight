package dev.beam.lights.ble

/**
 * The QR code printed on Hue bulbs: "HUE:" followed by space-separated KEY:VALUE fields,
 * e.g. `HUE:Z:<install code> M:<zigbee EUI-64> D:<...> A:<...>`.
 * Only M (the Zigbee MAC) matters for Bluetooth: bulbs advertise a fragment of it.
 */
data class HueQr(val raw: String, val fields: Map<String, String>) {
    /** 16 hex digits, uppercase, or null if the code carries no usable MAC. */
    val zigbeeMac: String? = fields["M"]
        ?.filter { it.isLetterOrDigit() }
        ?.uppercase()
        ?.takeIf { it.length == 16 && it.all { c -> c in '0'..'9' || c in 'A'..'F' } }

    /** Last three bytes of the MAC, which identify the individual bulb. */
    val macTail: String? = zigbeeMac?.takeLast(6)

    val prettyTail: String? = macTail?.chunked(2)?.joinToString(":")

    companion object {
        fun parse(text: String): HueQr? {
            val t = text.trim()
            // Also accept a bare 16-digit MAC typed by hand.
            val bare = t.filter { it.isLetterOrDigit() }
            if (!t.startsWith("HUE:", ignoreCase = true)) {
                return if (bare.length == 16 && bare.all { it.isDigit() || it.uppercaseChar() in 'A'..'F' }) {
                    HueQr(t, mapOf("M" to bare))
                } else null
            }
            val fields = t.substring(4).split(Regex("\\s+"))
                .mapNotNull { tok ->
                    val i = tok.indexOf(':')
                    if (i <= 0) null else tok.substring(0, i).uppercase() to tok.substring(i + 1)
                }
                .toMap()
            return HueQr(t, fields)
        }
    }
}

private fun ByteArray.indexOfSub(sub: ByteArray): Int {
    if (sub.isEmpty() || sub.size > size) return -1
    outer@ for (i in 0..size - sub.size) {
        for (j in sub.indices) if (this[i + j] != sub[j]) continue@outer
        return i
    }
    return -1
}

/**
 * True if this scanned bulb looks like the one on the QR code: its Bluetooth address ends with
 * the MAC tail, or its advertisement payload contains the tail (either byte order).
 */
fun FoundLight.matches(qr: HueQr): Boolean {
    val tail = qr.macTail ?: return false
    if (address.replace(":", "").takeLast(6).equals(tail, ignoreCase = true)) return true
    val bytes = tail.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    val reversed = bytes.reversedArray()
    return adPayloads.any { it.indexOfSub(bytes) >= 0 || it.indexOfSub(reversed) >= 0 }
}
