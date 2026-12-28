package com.automotive.swiftlauncher

import android.content.Context

class DrawerVisibility(context: Context) {
    private val prefs = context.getSharedPreferences("swift_launcher_prefs", Context.MODE_PRIVATE)
    private val key = "drawer_hidden_packages"

    private fun hidden(): Set<String> = prefs.getStringSet(key, emptySet()).orEmpty()

    fun setHidden(pkg: String, hide: Boolean) {
        val next = hidden().toMutableSet()
        if (hide) next.add(pkg) else next.remove(pkg)
        prefs.edit().putStringSet(key, next).apply()
    }

    fun filter(apps: List<AppInfo>, hiddenTab: Boolean, query: String): List<AppInfo> {
        val packages = hidden()
        val term = query.trim()
        return apps.filter {
            (it.packageName in packages) == hiddenTab &&
                (it.label.contains(term, true) || it.packageName.contains(term, true))
        }
    }
}
