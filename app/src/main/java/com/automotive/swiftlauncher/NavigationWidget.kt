package com.automotive.swiftlauncher

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class NavigationWidget(private val activity: AppCompatActivity, state: Bundle?, private val changeApp: () -> Unit) {
    private val manager = AppWidgetManager.getInstance(activity)
    private val host = AppWidgetHost(activity, 6201)
    private val prefs = activity.getSharedPreferences("navigation_widget", Activity.MODE_PRIVATE)
    private var pending = state?.getInt("pendingWidget", -1) ?: -1
    private var frame: FrameLayout? = null
    private var pkg: String? = null
    private var label = ""
    private val configure = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finish(it.resultCode == Activity.RESULT_OK)
    }
    private val bind = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) configureOrFinish() else finish(false)
    }

    fun save(state: Bundle) = state.putInt("pendingWidget",pending)
    private var visible = false
    private var resumed = false
    fun start() { resumed = true; host.startListening(); if(visible) render() }
    fun stop() { resumed = false; MediaNotificationListener.observeRoute(null,null); host.stopListening() }
    fun hide() { visible = false; MediaNotificationListener.observeRoute(null,null) }

    private fun finish(success: Boolean) {
        if (pending < 0) return
        if (success && manager.getAppWidgetInfo(pending)?.provider?.packageName == pkg) {
            val old = prefs.getInt("id",-1)
            prefs.edit().putInt("id",pending).apply()
            if (old >= 0 && old != pending) host.deleteAppWidgetId(old)
        } else host.deleteAppWidgetId(pending)
        pending = -1
        render()
    }

    private fun configureOrFinish() {
        val info = manager.getAppWidgetInfo(pending)
        if (info == null) { finish(false); return }
        if (info.configure == null) finish(true)
        else try {
            configure.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setComponent(info.configure)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,pending))
        } catch (_: RuntimeException) { finish(false) }
    }

    fun show(container: FrameLayout, packageName: String?, displayName: String) {
        visible = true
        frame = container
        pkg = packageName
        label = displayName
        render()
    }

    private fun providers() = manager.installedProviders.filter { it.provider.packageName == pkg &&
        (it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0 }

    private fun render() {
        val container = frame ?: return
        MediaNotificationListener.observeRoute(null,null)
        container.removeAllViews()
        val id = prefs.getInt("id",-1)
        val info = if(id >= 0) manager.getAppWidgetInfo(id) else null
        val turns = pkg != null && prefs.getString("turnsPackage",null) == pkg
        if(!turns && info != null && info.provider.packageName == pkg) {
            val view = host.createView(activity,id,info)
            container.addView(view,FrameLayout.LayoutParams(-1,-1))
            view.addOnLayoutChangeListener { _,l,t,r,b,ol,ot,oright,ob ->
                if(r-l != oright-ol || b-t != ob-ot) {
                    val density=activity.resources.displayMetrics.density
                    val w=((r-l)/density).toInt()
                    val h=((b-t)/density).toInt()
                    if(w>0 && h>0) view.updateAppWidgetSize(null,w,h,w,h)
                }
            }
            return
        }
        val options = providers()
        val column = LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER;setPadding(18,8,18,8) }
        fun line(text:String, size:Float, action:(()->Unit)?=null) {
            column.addView(TextView(activity).apply {
                this.text=text;textSize=size;gravity=Gravity.CENTER;setTextColor(if(action==null) 0xffc0ccdb.toInt() else 0xffe2edf8.toInt())
                setPadding(6,10,6,10)
                if(action!=null){isFocusable=true;setOnClickListener { action() }}
            })
        }
        if(turns) {
            line(label,17f)
            if(androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName)) {
                val instructions = TextView(activity).apply {
                    textSize=19f;gravity=Gravity.CENTER;setTextColor(android.graphics.Color.WHITE)
                    text="Start a route in $label, then return to DashFlow."
                }
                column.addView(instructions)
                if(resumed && visible) MediaNotificationListener.observeRoute(pkg) { summary ->
                    instructions.text=summary ?: "Waiting for $label to share turn instructions"
                }
            } else line("Allow notification access for turn instructions",15f) {
                activity.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            line("Widget options",14f) { prefs.edit().remove("turnsPackage").apply();render() }
        } else when {
            pkg==null -> line("Choose navigation app",18f,changeApp)
            options.isEmpty() -> {line(label,20f);line("No home-screen widget available",15f);line("Change app",15f,changeApp)}
            else -> {line(label,20f);line("Choose a widget",16f) {
                AlertDialog.Builder(activity).setTitle(label).setItems(options.map { it.loadLabel(activity.packageManager) }.toTypedArray()) { _,i ->
                    request(options[i])
                }.show()
            }}
        }
        if(pkg!=null && !turns) line("Show active route instructions",15f) {
            prefs.edit().putString("turnsPackage",pkg).apply()
            render()
        }
        container.addView(column,FrameLayout.LayoutParams(-1,-1))
    }

    private fun request(info:AppWidgetProviderInfo) {
        if(pending>=0)return
        pending=host.allocateAppWidgetId()
        try {
            if(manager.bindAppWidgetIdIfAllowed(pending,info.provider)) configureOrFinish()
            else bind.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,pending))
        } catch (_:RuntimeException){finish(false)}
    }
}
