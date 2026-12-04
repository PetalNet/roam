package dev.petalnet.roam.data

import android.content.Context
import dev.petalnet.roam.geo.LatLon
import dev.petalnet.roam.geo.RouteMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class Place(val name: String, val point: LatLon)

data class SavedRoute(val name: String, val points: List<LatLon>, val speed: Double, val mode: RouteMode)

data class Saved(val places: List<Place>, val routes: List<SavedRoute>, val history: List<LatLon>)

/** Favourites, saved routes and recent points, kept on the device in one preferences file. */
class Store private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("roam", Context.MODE_PRIVATE)
    private val _saved = MutableStateFlow(load())
    val saved: StateFlow<Saved> = _saved

    fun place(name: String) = saved.value.places.firstOrNull { it.name.equals(name, ignoreCase = true) }
    fun route(name: String) = saved.value.routes.firstOrNull { it.name.equals(name, ignoreCase = true) }

    fun savePlace(p: Place) = update { it.copy(places = listOf(p) + it.places.filterNot { o -> o.name.equals(p.name, true) }) }
    fun deletePlace(name: String) = update { it.copy(places = it.places.filterNot { o -> o.name == name }) }
    fun saveRoute(r: SavedRoute) = update { it.copy(routes = listOf(r) + it.routes.filterNot { o -> o.name.equals(r.name, true) }) }
    fun deleteRoute(name: String) = update { it.copy(routes = it.routes.filterNot { o -> o.name == name }) }
    fun addHistory(p: LatLon) = update { s -> s.copy(history = (listOf(p) + s.history.filterNot { it == p }).take(HISTORY)) }
    fun clearHistory() = update { it.copy(history = emptyList()) }

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) = prefs.edit().putBoolean("onboarded", v).apply()

    var joystickMaxSpeed: Double
        get() = prefs.getFloat("joystickSpeed", 5f / 3.6f).toDouble()
        set(v) = prefs.edit().putFloat("joystickSpeed", v.toFloat()).apply()

    @Synchronized
    private fun update(f: (Saved) -> Saved) {
        val next = f(_saved.value)
        _saved.value = next
        prefs.edit()
            .putString("places", JSONArray(next.places.map { JSONObject().put("name", it.name).put("p", point(it.point)) }).toString())
            .putString("routes", JSONArray(next.routes.map {
                JSONObject().put("name", it.name).put("speed", it.speed).put("mode", it.mode.name)
                    .put("points", JSONArray(it.points.map(::point)))
            }).toString())
            .putString("history", JSONArray(next.history.map(::point)).toString())
            .apply()
    }

    private fun load(): Saved {
        fun arr(key: String) = JSONArray(prefs.getString(key, "[]"))
        fun <T> JSONArray.map(f: (Int) -> T) = (0 until length()).map(f)
        return Saved(
            places = arr("places").let { a -> a.map { val o = a.getJSONObject(it); Place(o.getString("name"), latLon(o.getJSONArray("p"))) } },
            routes = arr("routes").let { a ->
                a.map { i ->
                    val o = a.getJSONObject(i)
                    val pts = o.getJSONArray("points")
                    SavedRoute(o.getString("name"), pts.map { latLon(pts.getJSONArray(it)) }, o.getDouble("speed"), RouteMode.valueOf(o.getString("mode")))
                }
            },
            history = arr("history").let { a -> a.map { latLon(a.getJSONArray(it)) } },
        )
    }

    private fun point(p: LatLon) = JSONArray().put(p.lat).put(p.lon)
    private fun latLon(a: JSONArray) = LatLon(a.getDouble(0), a.getDouble(1))

    companion object {
        private const val HISTORY = 25

        @Volatile
        private var instance: Store? = null
        fun get(context: Context) = instance ?: synchronized(this) { instance ?: Store(context.applicationContext).also { instance = it } }
    }
}
