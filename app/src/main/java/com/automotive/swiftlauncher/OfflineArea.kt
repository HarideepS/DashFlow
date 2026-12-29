package com.automotive.swiftlauncher

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos

internal data class OfflineArea(val lat: Double, val lon: Double, val widthKm: Double) {
    private val dy = widthKm / 221.2
    private val dx = dy / cos(Math.toRadians(lat))
    init {
        require(lat.isFinite() && lon.isFinite() && abs(lat) + dy < 85 &&
            abs(lon) + dx < 180 && widthKm in 0.5..2.0) { "Choose a center within the supported map bounds." }
    }
    val label = String.format(Locale.US, "%.4f, %.4f · %.1f km square", lat, lon, widthKm)
    val url = URL("https://api.openstreetmap.org/api/0.6/map.json?bbox=" +
        String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f", lon-dx, lat-dy, lon+dx, lat+dy))

    fun connection(method: String) = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 12000
        readTimeout = 45000
        setRequestProperty("User-Agent", "DashFlow-MapPreview/1 (github.com/HarideepS/DashFlow)")
        setRequestProperty("Accept-Encoding", "identity")
    }

    fun makePack(data: JSONObject): String {
        val coords = HashMap<Long, JSONArray>()
        val elements = data.getJSONArray("elements")
        val indices = HashMap<Long, Int>()
        val vertices = JSONArray()
        val roads = JSONArray()
        val ways = JSONArray()
        val restrictions = JSONArray()
        val classes = setOf("motorway","trunk","primary","secondary","tertiary","unclassified",
            "motorway_link","trunk_link","primary_link","secondary_link","tertiary_link","living_street","residential","service")
        var sample: JSONArray? = null
        var closest = Double.MAX_VALUE
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            if (e.getString("type") == "node") {
                val x = e.getDouble("lon")
                val y = e.getDouble("lat")
                if (abs(x-lon)<=dx && abs(y-lat)<=dy) coords[e.getLong("id")] = JSONArray(listOf(x,y))
            }
        }
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            if (e.getString("type") != "way") continue
            val t = e.optJSONObject("tags") ?: continue
            val kind = t.optString("highway")
            if (kind !in classes) continue
            val access = t.optString("motorcar", t.optString("motor_vehicle",t.optString("vehicle",t.optString("access","yes"))))
            if (access !in setOf("yes","permissive","designated")) continue
            val direction = when(t.optString("oneway",if(kind=="motorway" || t.optString("junction")=="roundabout") "yes" else "no")) {
                "-1" -> -1
                "yes","true","1" -> 1
                else -> 0
            }
            val refs = e.getJSONArray("nodes")
            var ids = JSONArray()
            var points = JSONArray()
            fun finish() {
                if (ids.length()>1) {
                    ways.put(JSONArray(listOf(e.getString("id"),t.optString("name"),direction,ids)))
                    roads.put(JSONArray(listOf(kind,points)))
                    val p = points.getJSONArray(0)
                    val score = abs(p.getDouble(0)-lon)/dx + abs(p.getDouble(1)-lat)/dy
                    if (score<closest) {
                        closest=score
                        sample=if(direction<0) JSONArray((points.length()-1 downTo 0).map { points.getJSONArray(it) }) else points
                    }
                }
                ids=JSONArray()
                points=JSONArray()
            }
            for(j in 0 until refs.length()) {
                val id=refs.getLong(j)
                val point=coords[id]
                if(point==null) { finish(); continue }
                ids.put(indices.getOrPut(id){vertices.put(point);vertices.length()-1})
                points.put(point)
            }
            finish()
        }
        for(i in 0 until elements.length()) {
            val e=elements.getJSONObject(i)
            if(e.optString("type")!="relation")continue
            val tags=e.optJSONObject("tags") ?: continue
            if(tags.optString("type")!="restriction")continue
            val members=e.getJSONArray("members")
            val roles=(0 until members.length()).map { members.getJSONObject(it) }.associateBy { it.optString("role") }
            val via=roles["via"] ?: continue
            if(via.optString("type")!="node")continue
            val vertex=indices[via.getLong("ref")] ?: continue
            restrictions.put(JSONArray(listOf(vertex,roles["from"]?.optString("ref"),roles["to"]?.optString("ref"),tags.optString("restriction"))))
        }
        val seed=requireNotNull(sample) { "No connected driving roads found. Try a different center." }
        val steps=JSONArray().put(JSONObject().put("kind","depart").put("road","").put("direction","").put("points",seed))
            .put(JSONObject().put("kind","arrive").put("road","").put("direction","").put("points",JSONArray().put(seed.getJSONArray(seed.length()-1))))
        return "const network=" + JSONArray(listOf(vertices,ways,restrictions)) + ";const roads=" + roads +
            ";const steps=" + steps + ";const savedArea=" + JSONArray(listOf(lon,lat,dx*2,dy*2,label)) + ";"
    }
}
