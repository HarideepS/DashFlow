package com.automotive.swiftlauncher

import android.app.AlertDialog
import android.content.Context
import android.location.Location
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

internal class AreaDownloader(private val activity: AppCompatActivity) {
    val pack = File(activity.filesDir, "offline-road-area.js")
    private var busy=false
    private val limit = 12 * 1024 * 1024
    fun choose(location: Location?, onSaved: () -> Unit) {
        if(busy) { toast("A map request is already running"); return }
        val previous=activity.getSharedPreferences("map_area", Context.MODE_PRIVATE)
        val panel=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL;setPadding(32,8,32,0) }
        val center=EditText(activity).apply {
            isSingleLine=true;hint="Place or latitude, longitude"
            setText(previous.getString("center","17.4016, 78.5594"))
        }
        panel.addView(TextView(activity).apply { text="Center · search a place, paste coordinates, or use GPS" })
        panel.addView(center)
        panel.addView(Button(activity).apply {
            text="Use current location";setOnClickListener {
                if(location==null) toast("No location fix. Enter the coordinates of your area.")
                else center.setText(String.format(Locale.US,"%.5f, %.5f",location.latitude,location.longitude))
            }
        })
        val widths=listOf(0.5,1.0,2.0)
        val width=Spinner(activity).apply {
            adapter=ArrayAdapter(activity,android.R.layout.simple_spinner_dropdown_item,widths.map { "$it × $it km" })
            setSelection(1)
        }
        panel.addView(width)
        val dialog=AlertDialog.Builder(activity).setTitle("Choose offline area").setView(android.widget.ScrollView(activity).apply{addView(panel)})
            .setNegativeButton("Cancel",null).setPositiveButton("Check size",null).create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val pair=center.text.toString().trim().split(Regex("[,\\s]+"))
            val area=runCatching {
                require(pair.size==2)
                OfflineArea(pair[0].toDouble(),pair[1].toDouble(),widths[width.selectedItemPosition])
            }.getOrNull()
            if(area==null) {
                val search=center.text.toString().trim()
                if(search.none { it.isLetter() } || !android.location.Geocoder.isPresent()) {
                    center.error="Enter valid latitude and longitude";return@setOnClickListener
                }
                val button=dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                button.isEnabled=false
                activity.lifecycleScope.launch {
                    val place=withContext(Dispatchers.IO) {
                        runCatching { android.location.Geocoder(activity).getFromLocationName(search,1)?.firstOrNull() }.getOrNull()
                    }
                    if(!dialog.isShowing)return@launch
                    button.isEnabled=true
                    if(place==null)center.error="Place unavailable. Paste coordinates instead."
                    else {
                        center.setText(String.format(Locale.US,"%.5f, %.5f",place.latitude,place.longitude))
                        toast(place.getAddressLine(0) ?: "Center found. Tap Check size.")
                    }
                }
                return@setOnClickListener
            }
            dialog.dismiss()
            estimate(area) {
                previous.edit().putString("center","${area.lat}, ${area.lon}").apply()
                onSaved()
            }
        }
    }
    private fun estimate(area: OfflineArea,onSaved:()->Unit) {
        busy=true
        val waiting=AlertDialog.Builder(activity).setMessage("Checking download size…").create()
        waiting.show()
        activity.lifecycleScope.launch {
            try {
                val bytes=withContext(Dispatchers.IO) {
                    val conn=area.connection("HEAD")
                    try { if(conn.responseCode==200) conn.contentLengthLong else -1L }
                    catch(_:java.io.IOException){ -1L } finally {conn.disconnect()}
                }
                if(bytes>limit){toast("Area exceeds 12 MiB. Choose a smaller square.");return@launch}
                val size=if(bytes>0) String.format(Locale.US,"Download: %.2f MiB",bytes/1048576.0)
                    else String.format(Locale.US,"Estimated download: ~%.1f MiB. Actual size varies with map density.",1.8*area.widthKm*area.widthKm)
                AlertDialog.Builder(activity).setTitle("Download this area?")
                    .setMessage("${area.label}\n\n$size\nTransfer limit: 12 MiB. A successful download replaces your previous DashFlow area.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Download"){_,_->download(area,onSaved)}.show()
            } finally { busy=false;if(!activity.isDestroyed)waiting.dismiss() }
        }
    }
    private fun download(area:OfflineArea,onSaved:()->Unit) {
        busy=true
        val progress=AlertDialog.Builder(activity).setMessage("Downloading roads…").setCancelable(false).create()
        progress.show()
        activity.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val conn=area.connection("GET")
                    val raw=try {
                        require(conn.responseCode==200) { "Map service returned ${conn.responseCode}. Try a smaller area or retry later." }
                        conn.inputStream.use { input ->
                            val out=ByteArrayOutputStream()
                            val buffer=ByteArray(32768)
                            while(true){
                                val count=input.read(buffer)
                                if(count<0)break
                                ensureActive()
                                require(out.size()+count<=limit){"Area exceeds 12 MiB. Choose a smaller square."}
                                out.write(buffer,0,count)
                            }
                            out.toString("UTF-8")
                        }
                    } finally {conn.disconnect()}
                    val content=area.makePack(JSONObject(raw))
                    ensureActive()
                    val temp=File.createTempFile("offline-", ".tmp",activity.filesDir)
                    try {
                        temp.writeText(content)
                        Files.move(temp.toPath(),pack.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
                    } finally {temp.delete()}
                }
                onSaved()
            } catch(e:CancellationException){throw e}
            catch(e:Exception){toast(e.localizedMessage ?: "Download failed. Please retry.")}
            finally {busy=false;if(!activity.isDestroyed)progress.dismiss()}
        }
    }
    private fun toast(message:String){Toast.makeText(activity,message,Toast.LENGTH_LONG).show()}
}
