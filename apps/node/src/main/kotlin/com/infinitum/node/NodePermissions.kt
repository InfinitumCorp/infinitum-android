package com.infinitum.node

/**
 * Runtime permissions for a Nearby Wi-Fi scan. Pure rules, so they are unit-tested on the JVM.
 *
 * Consent comes first: no permission is requested until the person has allowed Nearby Wi-Fi.
 * Android 13+ uses NEARBY_WIFI_DEVICES (declared neverForLocation); Android 8-12 needs fine location
 * for a Wi-Fi scan.
 */
object NodePermissions {

    const val FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"
    const val NEARBY_WIFI_DEVICES = "android.permission.NEARBY_WIFI_DEVICES"

    /** Android 13 (API 33) introduced NEARBY_WIFI_DEVICES. */
    const val NEARBY_WIFI_MIN_SDK = 33

    /** The permissions a Wi-Fi scan needs on this Android version. */
    fun scanPermissions(sdkInt: Int): List<String> =
        if (sdkInt >= NEARBY_WIFI_MIN_SDK) listOf(NEARBY_WIFI_DEVICES) else listOf(FINE_LOCATION)

    /**
     * Permissions still to ask for. Empty unless Nearby Wi-Fi is allowed, so no prompt is shown
     * before consent. Returns only what is not already granted.
     */
    fun missingForScan(sdkInt: Int, granted: Set<String>, answers: NodeAnswers): List<String> {
        if (!NodeRules.isAllowed(NodeScope.NearbyWifi, answers)) return emptyList()
        return scanPermissions(sdkInt).filterNot { it in granted }
    }

    /** True when a scan may run: consent is allowed and every needed permission is granted. */
    fun scanReady(sdkInt: Int, granted: Set<String>, answers: NodeAnswers): Boolean =
        NodeRules.isAllowed(NodeScope.NearbyWifi, answers) && missingForScan(sdkInt, granted, answers).isEmpty()
}
