package ca.voiditswarranty.roadtripradar.model

import androidx.annotation.StringRes
import ca.voiditswarranty.roadtripradar.R
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.maplibre.spatialk.geojson.Feature
import org.maplibre.spatialk.geojson.FeatureCollection
import org.maplibre.spatialk.geojson.LineString
import org.maplibre.spatialk.geojson.Point
import org.maplibre.spatialk.geojson.Position
import org.maplibre.spatialk.turf.transformation.circle
import org.maplibre.spatialk.units.Length
import org.maplibre.spatialk.units.extensions.inKilometers
import org.maplibre.spatialk.units.extensions.inMeters
import org.maplibre.spatialk.units.extensions.inMiles
import org.maplibre.spatialk.units.extensions.kilometers
import org.maplibre.spatialk.units.extensions.meters

enum class MapStyle {
    LIBERTY, DARK, COLOR_DARK, CUSTOM_LIGHT, CUSTOM_DARK, AUTO;

    val styleUri get() = when (this) {
        LIBERTY -> "https://tiles.openfreemap.org/styles/liberty"
        DARK -> "asset://dark.json"
        COLOR_DARK -> "asset://dark_small_roads.json"
        CUSTOM_LIGHT, CUSTOM_DARK -> error("$name requires Context — use resolvedStyleUri(context)")
        AUTO -> error("AUTO requires Context — use resolvedStyleUri(context)")
    }

    val displayName get() = when (this) {
        LIBERTY -> "Liberty"
        DARK -> "Dark"
        COLOR_DARK -> "Dark (Small Roads)"
        CUSTOM_LIGHT -> "Custom Light"
        CUSTOM_DARK -> "Custom Dark"
        AUTO -> "Auto"
    }

    @get:StringRes
    val displayNameRes get() = when (this) {
        LIBERTY -> R.string.style_liberty
        DARK -> R.string.style_dark
        COLOR_DARK -> R.string.style_dark_small_roads
        CUSTOM_LIGHT -> R.string.style_custom_light
        CUSTOM_DARK -> R.string.style_custom_dark
        AUTO -> R.string.style_auto
    }

    val isCustom get() = this == CUSTOM_LIGHT || this == CUSTOM_DARK

    /** True if this style is inherently a dark-map variant (ignoring AUTO). */
    val intrinsicallyDark get() = this == DARK || this == COLOR_DARK || this == CUSTOM_DARK

    /** Maputnik editor URL for built-in themes, null for custom/auto. */
    val maputnikUrl: String? get() = when (this) {
        LIBERTY -> "https://maplibre.org/maputnik/?style=https://tiles.openfreemap.org/styles/liberty"
        DARK -> "https://maplibre.org/maputnik/?style=https://raw.githubusercontent.com/digiexchris/RoadTripRadar/main/app/src/main/assets/dark.json"
        COLOR_DARK -> "https://maplibre.org/maputnik/?style=https://raw.githubusercontent.com/digiexchris/RoadTripRadar/main/app/src/main/assets/dark_small_roads.json"
        else -> null
    }
}

enum class WeatherMode { OFF, ON, PLAYING }

enum class WindSpeedUnit { KMH, MPH, KNOTS }

enum class TemperatureUnit { CELSIUS, FAHRENHEIT, KELVIN }

enum class NetworkTransport { WIFI, CELLULAR }

data class NetworkStatus(
    val transport: NetworkTransport? = null,
    val validated: Boolean = false,
    val connected: Boolean = false,
)

data class SearchResult(
    val name: String,
    val subtitle: String,
    val position: Position,
    val distance: Length? = null,
)

data class PoiCategory(@param:StringRes val labelRes: Int, val query: String, val iconName: String)

val POI_CATEGORIES = listOf(
    PoiCategory(R.string.poi_gas_station, "fuel", "fuel"),
    PoiCategory(R.string.poi_ev_charging, "charging_station", "charging-station"),
    PoiCategory(R.string.poi_restaurant, "restaurant", "restaurant"),
    PoiCategory(R.string.poi_fast_food, "fast_food", "fast-food"),
    PoiCategory(R.string.poi_cafe, "cafe", "cafe"),
    PoiCategory(R.string.poi_bar, "pub", "beer"),
    PoiCategory(R.string.poi_supermarket, "supermarket", "grocery"),
    PoiCategory(R.string.poi_convenience, "convenience", "convenience"),
    PoiCategory(R.string.poi_pharmacy, "pharmacy", "pharmacy"),
    PoiCategory(R.string.poi_hospital, "hospital", "hospital"),
    PoiCategory(R.string.poi_hotel, "hotel", "lodging"),
    PoiCategory(R.string.poi_motel, "motel", "lodging"),
    PoiCategory(R.string.poi_campsite, "camp_site", "campsite"),
    PoiCategory(R.string.poi_parking, "parking", "parking"),
    PoiCategory(R.string.poi_rest_area, "rest_area", "highway-rest-area"),
    PoiCategory(R.string.poi_atm, "atm", "bank"),
    PoiCategory(R.string.poi_bank, "bank", "bank"),
    PoiCategory(R.string.poi_post_office, "post_office", "post"),
    PoiCategory(R.string.poi_car_repair, "car_repair", "car-repair"),
    PoiCategory(R.string.poi_car_wash, "car_wash", "car"),
    PoiCategory(R.string.poi_laundry, "laundry", "laundry"),
    PoiCategory(R.string.poi_toilets, "toilets", "toilet"),
    PoiCategory(R.string.poi_police, "police", "police"),
    PoiCategory(R.string.poi_fire_station, "fire_station", "fire-station"),
    PoiCategory(R.string.poi_library, "library", "library"),
    PoiCategory(R.string.poi_park, "park", "park"),
    PoiCategory(R.string.poi_viewpoint, "viewpoint", "viewpoint"),
    PoiCategory(R.string.poi_museum, "museum", "museum"),
    PoiCategory(R.string.poi_tourist_info, "information", "information"),
)

const val MAX_POI_CATEGORIES = 5

data class NearbyPoi(
    val name: String,
    val subtitle: String,
    val position: Position,
    val categoryQuery: String,
)

object PrefsDefaults {
    const val ZOOM_LEVEL = 9.0f
    // The car surface keeps its own zoom, independent of the phone (a driver typically runs the
    // car map more zoomed-in than the phone). Default matches the car's INITIAL_ZOOM.
    const val CAR_ZOOM_LEVEL = 14.0f
    const val MAP_CENTER_OFFSET_FRACTION = 0.30f
    const val MAP_CENTER_OFFSET_PORTRAIT_FRACTION = 0.30f
    const val MAP_CENTER_OFFSET_LANDSCAPE_FRACTION = 0.30f
    // The car surface keeps its own user-location center offset, independent of the phone's
    // portrait/landscape settings. 0.25 keeps the puck in the lower quarter of the visible area
    // — a touch below the phone's 0.30 default to keep more road visible ahead.
    const val MAP_CENTER_OFFSET_CAR_FRACTION = 0.25f
    const val RADAR_OPACITY = 0.6f
    const val USE_METRIC = true
    const val WEATHER_MODE = "ON"
    const val SHOW_LEGEND = true
    const val SHOW_TIMELINE = true
    const val SPEED_SIZE = 64f
    const val NAV_WIDGET_SIZE = 60f
    const val WEATHER_WIDGET_SIZE = 60f
    const val COMPASS_WIDGET_SIZE = 72f
    const val POI_ICON_OPACITY = 0.66f
    const val RING_OPACITY = 0.7f
    const val KEEP_SCREEN_ON = true
    const val AUTOSTART_POI_LOADING_ON_LAUNCH = true
    const val USE_GPS = true
    const val GPS_ICON_OPACITY = 0.5f
    const val LAST_KNOWN_LAT = 45.4215
    const val LAST_KNOWN_LON = -75.6972
    const val WIND_ENABLED = true
    val WIND_SPEED_UNIT = WindSpeedUnit.KMH.name
    val TEMPERATURE_UNIT = TemperatureUnit.CELSIUS.name
    const val PREFS_VERSION = 11
    const val CUSTOM_LIGHT_AUTO_ENABLED = false
    const val CUSTOM_DARK_AUTO_ENABLED = false
    const val TERMS_VERSION = 1
    const val SAFETY_VERSION = 1
    const val AUTO_ADVANCE_ENABLED = true
    const val AUTO_ADVANCE_THRESHOLD_M = 100
}

const val LEGAL_DISCLAIMER_TEXT = """
Legal Disclaimer

Last updated: 2026-02-23

By using RoadTripRadar ("the App"), you agree to the following terms. If you do not agree, you must decline and discontinue use of the App immediately.

1. Accuracy of Information

The information displayed by this App — including but not limited to weather radar imagery, navigation directions, distances, points of interest, and location data — may be inaccurate, incomplete, outdated, or unavailable. You should always verify information with trusted and authoritative sources before making decisions based on data shown in this App.

2. Third-Party Data Sources

This App relies on data provided by third-party services. The authors of this App have no control over the accuracy, reliability, or availability of third-party data and accept no responsibility for errors or omissions originating from these sources.

3. No Warranty

This App is provided "as is" and "as available" without warranties of any kind, whether express or implied, including but not limited to the implied warranties of merchantability, fitness for a particular purpose, and non-infringement.

4. Limitation of Liability

To the fullest extent permitted by applicable law, the authors and contributors of this App shall not be liable for any direct, indirect, incidental, special, consequential, or punitive damages, or any loss of data, use, or profits, arising out of or in connection with your use of or inability to use this App.

5. Acceptance

By tapping "Accept," you acknowledge that you have read, understood, and agree to be bound by this Legal Disclaimer.
"""

const val SAFETY_NOTICE_TEXT = """
Safety Notice

Do NOT operate or interact with this App while driving, cycling, or in any situation where doing so could compromise your safety or the safety of others. The App is intended for use by passengers or while the vehicle is safely parked. You accept full responsibility for ensuring that your use of the App does not create a dangerous situation.
"""

data class RadarRingsData(
    val ringsFeatures: FeatureCollection<LineString, JsonObject>,
    val labelsFeatures: FeatureCollection<Point, JsonObject>,
)

fun ringDistancesForZoom(zoom: Double): List<Length> = when {
    zoom >= 16 -> listOf(250.meters, 500.meters, 1.kilometers, 2.kilometers)
    zoom >= 14 -> listOf(500.meters, 1.kilometers, 2.kilometers, 5.kilometers)
    zoom >= 12 -> listOf(1.kilometers, 2.kilometers, 5.kilometers, 10.kilometers)
    zoom >= 10 -> listOf(2.kilometers, 5.kilometers, 10.kilometers, 25.kilometers)
    zoom >= 8 -> listOf(10.kilometers, 25.kilometers, 50.kilometers)
    zoom >= 6 -> listOf(25.kilometers, 50.kilometers, 100.kilometers, 200.kilometers)
    zoom >= 4 -> listOf(100.kilometers, 250.kilometers, 500.kilometers, 1000.kilometers)
    else -> listOf(200.kilometers, 500.kilometers, 1000.kilometers)
}

/**
 * Opacity for the range-ring distance labels, given the ring-line opacity setting. Labels are
 * fully opaque at the default ring opacity and above (for legibility), and fade out with the
 * lines below it, so 0 hides both.
 */
fun ringLabelOpacity(ringOpacity: Float): Float =
    (ringOpacity / PrefsDefaults.RING_OPACITY).coerceIn(0f, 1f)

fun formatDistanceLabel(distance: Length, useMetric: Boolean): String {
    return if (useMetric) {
        val km = distance.inKilometers
        if (km < 1.0) "${distance.inMeters.toInt()} m" else "${km.cleanString()} km"
    } else {
        "${distance.inMiles.cleanString()} mi"
    }
}

fun Double.cleanString(): String =
    if (this % 1.0 == 0.0) toInt().toString() else String.format("%.1f", this)

fun buildRadarRingsData(
    center: Position,
    distances: List<Length>,
    bearing: Double,
    useMetric: Boolean,
): RadarRingsData {
    val ringFeatures = mutableListOf<Feature<LineString, JsonObject>>()
    val labelFeatures = mutableListOf<Feature<Point, JsonObject>>()

    for (distance in distances) {
        val polygon = circle(center, distance, steps = 72)
        val exteriorRing = polygon.coordinates[0]

        ringFeatures.add(Feature(
            geometry = LineString(exteriorRing),
            properties = buildJsonObject {
                put("distance", distance.inMeters)
            }
        ))

        val targetBearingRad = Math.toRadians(bearing)
        val cosLat = Math.cos(Math.toRadians(center.latitude))
        val labelPoint = exteriorRing.minBy { pos ->
            val pointBearingRad = Math.atan2(
                (pos.longitude - center.longitude) * cosLat,
                pos.latitude - center.latitude
            )
            Math.abs(Math.atan2(
                Math.sin(pointBearingRad - targetBearingRad),
                Math.cos(pointBearingRad - targetBearingRad),
            ))
        }
        labelFeatures.add(Feature(
            geometry = Point(labelPoint),
            properties = buildJsonObject {
                put("label", formatDistanceLabel(distance, useMetric))
            }
        ))
    }

    return RadarRingsData(
        ringsFeatures = FeatureCollection(ringFeatures),
        labelsFeatures = FeatureCollection(labelFeatures),
    )
}
