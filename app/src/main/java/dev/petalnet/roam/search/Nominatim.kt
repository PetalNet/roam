package dev.petalnet.roam.search

import dev.petalnet.roam.BuildConfig
import dev.petalnet.roam.geo.LatLon
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class SearchResult(val name: String, val point: LatLon)

/**
 * OpenStreetMap's Nominatim geocoder. Its usage policy asks for an identifying User-Agent and
 * at most one request per second; Roam searches only when the user submits a query.
 */
object Nominatim {
    const val USER_AGENT = "Roam/${BuildConfig.VERSION_NAME} (dev.petalnet.roam; personal fake-GPS app)"

    suspend fun search(query: String, near: LatLon?): List<SearchResult> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query, "UTF-8")
        // Prefer results near the map's centre without excluding the rest of the world.
        val box = near?.let { "&viewbox=${it.lon - 1},${it.lat + 1},${it.lon + 1},${it.lat - 1}" } ?: ""
        val conn = URL("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8&q=$q$box").openConnection() as HttpURLConnection
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept-Language", java.util.Locale.getDefault().toLanguageTag())
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        try {
            if (conn.responseCode != 200) error("search failed: HTTP ${conn.responseCode}")
            val arr = JSONArray(conn.inputStream.bufferedReader().readText())
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                SearchResult(o.getString("display_name"), LatLon(o.getString("lat").toDouble(), o.getString("lon").toDouble()))
            }
        } finally {
            conn.disconnect()
        }
    }
}
