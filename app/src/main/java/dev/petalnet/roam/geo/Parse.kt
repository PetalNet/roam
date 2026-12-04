package dev.petalnet.roam.geo

import java.io.InputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

object Coordinates {
    private val number = """[-+]?\d{1,3}(?:\.\d+)?"""
    private val pair = Regex("""($number)\s*[,; ]\s*($number)""")
    private val hemi = Regex("""(\d{1,3}(?:\.\d+)?)\s*°?\s*([NS])\s*[, ]?\s*(\d{1,3}(?:\.\d+)?)\s*°?\s*([EW])""", RegexOption.IGNORE_CASE)

    /**
     * Reads a pasted position: "41.88, -87.63", "41.88 -87.63", "geo:41.88,-87.63?z=12",
     * "41.88° N, 87.63° W", or a map link containing "@41.88,-87.63", "q=41.88,-87.63",
     * "mlat=41.88&mlon=-87.63" or "#map=12/41.88/-87.63". Returns null for anything else.
     */
    fun parse(text: String): LatLon? {
        val s = text.trim()
        Regex("""mlat=($number).*?mlon=($number)""").find(s)?.let { return make(it.groupValues[1], it.groupValues[2]) }
        Regex("""#map=\d+/($number)/($number)""").find(s)?.let { return make(it.groupValues[1], it.groupValues[2]) }
        Regex("""@($number),($number)""").find(s)?.let { return make(it.groupValues[1], it.groupValues[2]) }
        hemi.find(s)?.let { m ->
            val lat = m.groupValues[1].toDouble() * if (m.groupValues[2].equals("S", true)) -1 else 1
            val lon = m.groupValues[3].toDouble() * if (m.groupValues[4].equals("W", true)) -1 else 1
            return runCatching { LatLon(lat, lon) }.getOrNull()
        }
        val body = s.removePrefix("geo:").substringAfter("q=").substringBefore('?').substringBefore('&')
        val m = pair.matchEntire(body.trim()) ?: return null
        return make(m.groupValues[1], m.groupValues[2])
    }

    private fun make(lat: String, lon: String) = runCatching { LatLon(lat.toDouble(), lon.toDouble()) }.getOrNull()
}

object Gpx {
    /**
     * Reads the points of a GPX file in document order: track points if there are any, else
     * route points, else waypoints. Elevation and time are ignored; Roam replays at a set speed.
     */
    fun parse(input: InputStream): List<LatLon> {
        val found = mapOf("trkpt" to mutableListOf<LatLon>(), "rtept" to mutableListOf(), "wpt" to mutableListOf())
        val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
        // GPX never needs a DTD; refuse external entities.
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        factory.newSAXParser().parse(input, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                val name = localName?.takeIf { it.isNotEmpty() } ?: qName?.substringAfter(':') ?: return
                val list = found[name] ?: return
                val lat = attributes.getValue("lat")?.toDoubleOrNull() ?: return
                val lon = attributes.getValue("lon")?.toDoubleOrNull() ?: return
                runCatching { LatLon(lat, lon) }.onSuccess(list::add)
            }
        })
        return found.values.firstOrNull { it.isNotEmpty() }.orEmpty()
    }
}
