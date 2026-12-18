package dev.lighthome

import android.content.ComponentName
import android.content.Context
import android.content.Intent

data class AppEntry(val key: String, val label: String, val component: ComponentName)

/** Reads launchable apps and persists the user's order and hidden set. */
class AppRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("lighthome", Context.MODE_PRIVATE)

    fun loadInstalled(): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                val cn = ComponentName(it.activityInfo.packageName, it.activityInfo.name)
                AppEntry(cn.flattenToString(), it.loadLabel(pm).toString(), cn)
            }
            .sortedBy { it.label.lowercase() }
    }

    /** Saved order first; apps not seen before are appended alphabetically. */
    fun applyOrder(installed: List<AppEntry>): List<AppEntry> {
        val byKey = installed.associateBy { it.key }
        val saved = prefs.getString(KEY_ORDER, "").orEmpty().split('\n').filter { it.isNotEmpty() }
        val known = saved.mapNotNull { byKey[it] }
        val knownKeys = known.mapTo(HashSet()) { it.key }
        return known + installed.filter { it.key !in knownKeys }
    }

    fun hidden(): Set<String> = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().toSet()

    fun saveOrder(order: List<AppEntry>) {
        prefs.edit().putString(KEY_ORDER, order.joinToString("\n") { it.key }).apply()
    }

    fun saveHidden(hidden: Set<String>) {
        prefs.edit().putStringSet(KEY_HIDDEN, hidden).apply()
    }

    fun dotsEnabled(): Boolean = prefs.getBoolean(KEY_DOTS, true)

    fun saveDotsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DOTS, enabled).apply()
    }

    private companion object {
        const val KEY_DOTS = "dots"
        const val KEY_ORDER = "order"
        const val KEY_HIDDEN = "hidden"
    }
}
