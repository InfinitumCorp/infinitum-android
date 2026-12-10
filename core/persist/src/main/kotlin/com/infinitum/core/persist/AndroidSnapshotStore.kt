package com.infinitum.core.persist

import android.content.Context

/**
 * App-private SharedPreferences snapshot store. The apps exclude all their data from cloud backup
 * and device transfer, so the snapshot stays on this device.
 */
class AndroidSnapshotStore(context: Context, prefsName: String = DEFAULT_PREFS) : SnapshotStore {

    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun read(): Snapshot? = try {
        val owner = prefs.getString(KEY_OWNER, null)
        val data = prefs.getString(KEY_DATA, null)
        if (owner == null || data == null) null else Snapshot(owner, data)
    } catch (_: ClassCastException) {
        clear()
        null
    }

    override fun write(snapshot: Snapshot) {
        prefs.edit().putString(KEY_OWNER, snapshot.owner).putString(KEY_DATA, snapshot.data).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val DEFAULT_PREFS = "user_data"
        private const val KEY_OWNER = "owner"
        private const val KEY_DATA = "data"
    }
}
