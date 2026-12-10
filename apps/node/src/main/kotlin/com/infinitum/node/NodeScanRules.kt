package com.infinitum.node

/** One access point as Android reports it. Pure data, so the mapping is unit-tested on the JVM. */
data class RawScan(
    val ssid: String?,
    val frequencyMhz: Int,
    val level: Int,
    val capabilities: String,
)

/** Pure rules that turn raw Wi-Fi scan results into community networks. */
object WifiScanRules {

    /** Android's placeholder for a hidden network name. */
    private const val UNKNOWN_SSID = "<unknown ssid>"

    private val SECURITY_MARKERS = listOf("WEP", "WPA", "SAE", "EAP")

    fun bandFor(frequencyMhz: Int): String = when (frequencyMhz) {
        in 2400..2500 -> "2.4 GHz"
        in 4900..5900 -> "5 GHz"
        in 5925..7125 -> "6 GHz"
        else -> "Other band"
    }

    /** Secured when the capability string names a password-based scheme. Open networks show only [ESS]. */
    fun isSecured(capabilities: String): Boolean {
        val upper = capabilities.uppercase()
        return SECURITY_MARKERS.any { upper.contains(it) }
    }

    /**
     * Any neighbour chooses their own network name, so control and invisible format characters
     * (bidi overrides that make a name read backwards, zero-width spaces that make two names look
     * alike) are removed before the name is shown or used to group access points. Trimmed after.
     */
    fun cleanSsid(raw: String): String =
        raw.filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }.trim()

    /**
     * Hidden and blank names are dropped. Access points that share a name are shown once, with the
     * strongest signal (and that access point's band and security).
     */
    fun toNetworks(raw: List<RawScan>): List<CommunityNetwork> =
        raw.mapNotNull { scan ->
            val name = scan.ssid?.let(::cleanSsid)
            if (name.isNullOrEmpty() || name == UNKNOWN_SSID) null else name to scan
        }
            .groupBy({ it.first }, { it.second })
            .map { (name, group) ->
                val best = group.maxBy { it.level }
                CommunityNetwork(
                    id = "ssid:$name",
                    name = name,
                    band = bandFor(best.frequencyMhz),
                    signalDbm = best.level,
                    secured = isSecured(best.capabilities),
                )
            }
}
