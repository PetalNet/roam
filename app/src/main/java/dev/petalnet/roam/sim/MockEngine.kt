package dev.petalnet.roam.sim

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import dev.petalnet.roam.geo.LatLon

/**
 * Pushes mock fixes through Android's standard mock-location API: LocationManager test
 * providers for GPS, network and (Android 12+) the platform's fused provider. Play services'
 * fused provider builds its fixes from the GPS provider, so apps that use it see the mock too,
 * without Roam linking any proprietary library. Fixes are marked as mock, as Android intends.
 */
class MockEngine(private val context: Context) {
    private val lm = context.getSystemService(LocationManager::class.java)
    private val providers = buildList {
        add(LocationManager.GPS_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        // A GPS-only mock leaks the real position to apps that ask the platform's fused provider.
        if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
    }
    private val active = mutableListOf<String>()

    /** Registers the providers. Throws SecurityException if Roam isn't the mock location app. */
    @SuppressLint("MissingPermission")
    fun start() {
        for (name in providers) {
            try {
                runCatching { lm.removeTestProvider(name) } // a stale registration from a crash
                addProvider(name)
                lm.setTestProviderEnabled(name, true)
                active += name
            } catch (e: SecurityException) {
                if (name == LocationManager.GPS_PROVIDER) throw e
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "provider $name refused", e) // some ROMs refuse extra providers; GPS still works
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun push(point: LatLon, bearing: Double, speed: Double) {
        for (name in active) {
            runCatching { lm.setTestProviderLocation(name, fix(name, point, bearing, speed)) }
                .onFailure { Log.w(TAG, "push to $name failed", it) }
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        for (name in active) runCatching { lm.removeTestProvider(name) }
        active.clear()
    }

    private fun fix(provider: String, p: LatLon, bearing: Double, speed: Double) = Location(provider).apply {
        latitude = p.lat
        longitude = p.lon
        altitude = 0.0
        accuracy = if (provider == LocationManager.NETWORK_PROVIDER) 12f else 3f
        this.bearing = bearing.toFloat()
        this.speed = speed.toFloat()
        bearingAccuracyDegrees = 10f
        speedAccuracyMetersPerSecond = 0.5f
        verticalAccuracyMeters = 5f
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }

    private fun addProvider(name: String) {
        val gps = name == LocationManager.GPS_PROVIDER
        if (Build.VERSION.SDK_INT >= 31) {
            lm.addTestProvider(
                name,
                ProviderProperties.Builder()
                    .setHasSatelliteRequirement(gps)
                    .setHasAltitudeSupport(true)
                    .setHasSpeedSupport(true)
                    .setHasBearingSupport(true)
                    .setPowerUsage(if (gps) ProviderProperties.POWER_USAGE_HIGH else ProviderProperties.POWER_USAGE_LOW)
                    .setAccuracy(if (gps) ProviderProperties.ACCURACY_FINE else ProviderProperties.ACCURACY_COARSE)
                    .build(),
            )
        } else {
            @Suppress("DEPRECATION")
            // The old overload takes the same power and accuracy values that ProviderProperties names.
            lm.addTestProvider(
                name, !gps, gps, false, false, true, true, true,
                if (gps) ProviderProperties.POWER_USAGE_HIGH else ProviderProperties.POWER_USAGE_LOW,
                if (gps) ProviderProperties.ACCURACY_FINE else ProviderProperties.ACCURACY_COARSE,
            )
        }
    }

    companion object {
        private const val TAG = "RoamMock"

        /** Whether Roam is the app selected under Developer options → Select mock location app. */
        fun isMockApp(context: Context): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
        }
    }
}
