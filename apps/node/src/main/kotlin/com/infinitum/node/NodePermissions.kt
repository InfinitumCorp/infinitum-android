package com.infinitum.node

/**
 * Runtime permissions for a Nearby Wi-Fi scan. Pure rules, so they are unit-tested on the JVM.
 *
 * Consent comes first: no permission is requested until the person has allowed Nearby Wi-Fi.
 * Android 13+ uses NEARBY_WIFI_DEVICES (declared neverForLocation); Android 8-12 needs fine location
 * for a Wi-Fi scan. Android 12 ignores a request for fine location that does not also ask for coarse
 * location, so on Android 8-12 both are requested together (fine is still what the scan needs).
 */
object NodePermissions {

    const val FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"
    const val COARSE_LOCATION = "android.permission.ACCESS_COARSE_LOCATION"
    const val NEARBY_WIFI_DEVICES = "android.permission.NEARBY_WIFI_DEVICES"

    /** Android 13 (API 33) introduced NEARBY_WIFI_DEVICES. */
    const val NEARBY_WIFI_MIN_SDK = 33

    /** The permissions a Wi-Fi scan needs on this Android version. */
    fun scanPermissions(sdkInt: Int): List<String> =
        if (sdkInt >= NEARBY_WIFI_MIN_SDK) listOf(NEARBY_WIFI_DEVICES) else listOf(FINE_LOCATION)

    /** What to put in one permission request when a needed permission is missing. */
    fun requestPermissions(sdkInt: Int): List<String> =
        if (sdkInt >= NEARBY_WIFI_MIN_SDK) listOf(NEARBY_WIFI_DEVICES) else listOf(FINE_LOCATION, COARSE_LOCATION)

    /**
     * Permissions still to ask for. Empty unless Nearby Wi-Fi is allowed, so no prompt is shown
     * before consent, and empty once every permission the scan needs is granted. Otherwise the full
     * request set: Android 12 only shows the fine-location prompt (including the upgrade from
     * approximate to precise) when coarse location is asked for in the same request.
     */
    fun missingForScan(sdkInt: Int, granted: Set<String>, answers: NodeAnswers): List<String> {
        if (!NodeRules.isAllowed(NodeScope.NearbyWifi, answers)) return emptyList()
        if (scanPermissions(sdkInt).all { it in granted }) return emptyList()
        return requestPermissions(sdkInt)
    }

    /** True when a scan may run: consent is allowed and every needed permission is granted. */
    fun scanReady(sdkInt: Int, granted: Set<String>, answers: NodeAnswers): Boolean =
        NodeRules.isAllowed(NodeScope.NearbyWifi, answers) && missingForScan(sdkInt, granted, answers).isEmpty()
}
