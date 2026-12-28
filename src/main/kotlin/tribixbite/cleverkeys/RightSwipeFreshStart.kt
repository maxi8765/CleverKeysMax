package tribixbite.cleverkeys

import android.content.Context
import android.os.Build
import android.preference.PreferenceManager
import android.util.Log

/**
 * RightSwipe fresh build (plan, 28 Dec 2026): the first run of this build installed over an
 * earlier RightSwipe wipes everything the earlier one stored (settings, learned words, swipe
 * memory, statistics), so the fresh app starts from its own defaults. Runs once, before any
 * preference is read, from the keyboard service and the Settings screen.
 */
object RightSwipeFreshStart {
    private const val FLAG = "rs_fresh_build_v1"
    private const val TAG = "RightSwipeFreshStart"

    @Synchronized
    fun runOnce(context: Context) {
        val app = context.applicationContext ?: context
        val protectedCtx = if (Build.VERSION.SDK_INT >= 24) app.createDeviceProtectedStorageContext() else app
        val flagPrefs = protectedCtx.getSharedPreferences("rightswipe_fresh", Context.MODE_PRIVATE)
        if (flagPrefs.getBoolean(FLAG, false)) return
        try {
            @Suppress("DEPRECATION")
            PreferenceManager.getDefaultSharedPreferences(app).edit().clear().commit()
            DirectBootAwarePreferences.get_shared_preferences(app).edit().clear().commit()
            for (ctx in listOf(app, protectedCtx).distinct()) {
                for (db in ctx.databaseList()) ctx.deleteDatabase(db)
                ctx.filesDir?.listFiles()?.forEach { it.deleteRecursively() }
                ctx.noBackupFilesDir?.listFiles()?.forEach { it.deleteRecursively() }
            }
            Log.i(TAG, "Earlier RightSwipe data wiped for the fresh build")
        } catch (e: Exception) {
            Log.w(TAG, "Fresh-start wipe failed", e)
        }
        flagPrefs.edit().putBoolean(FLAG, true).commit()
    }
}
