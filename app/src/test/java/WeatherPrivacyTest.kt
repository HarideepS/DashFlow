package com.automotive.swiftlauncher

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27])
class WeatherPrivacyTest {
    @Test fun upgradeRetainsSettingsAndDiscardsLegacyCoordinates() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = PreferenceHelper(context)
        val data = context.getSharedPreferences("swift_launcher_prefs", Context.MODE_PRIVATE)
        data.edit().putFloat("pref_cached_lat", 43.456f).putFloat("pref_cached_lon", 77.123f)
            .putString("pref_geocoded_city", "Test").putString("pref_license_plate", "TEST")
            .putString("pref_obd_address", "sample").putStringSet("drawer_hidden_packages", setOf("sample"))
            .putString("pref_tile_1_label", "Custom").putBoolean("leftDrive", true).commit()
        WeatherService(context)
        assertFalse(data.contains("pref_cached_lat"))
        assertFalse(data.contains("pref_cached_lon"))
        assertFalse(data.contains("pref_geocoded_city"))
        assertEquals("TEST", prefs.licensePlate)
        assertEquals("Custom", prefs.getTileConfig(1).label)
        assertEquals("sample", prefs.obdDeviceAddress)
        assertEquals(setOf("sample"), data.getStringSet("drawer_hidden_packages", null))
        assertTrue(data.getBoolean("leftDrive", false))
        assertEquals(WeatherMode.CITY, prefs.weatherMode)
    }

    @Test fun onlyExplicitNearbyModeCanSendRoundedCoordinates() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val prefs = PreferenceHelper(context)
        val calls = mutableListOf<String>()
        val service = WeatherService(context) { url -> calls.add(url); null }
        service.fetchWeather(43.45678, -77.12345)
        assertTrue(calls.single().contains("latitude=17.385"))
        prefs.weatherMode = WeatherMode.NEARBY
        service.fetchWeather(43.45678, -77.12345)
        assertTrue(calls.last().contains("latitude=43.5&longitude=-77.1&"))
        prefs.weatherMode = WeatherMode.OFF
        service.fetchWeather(43.45678, -77.12345)
        assertEquals(2, calls.size)
        prefs.weatherMode = WeatherMode.CITY
        prefs.cityName = "Test City"
        service.fetchWeather(43.45678, -77.12345)
        assertEquals(3, calls.size)
        assertTrue(calls.last().contains("name=Test+City"))
        assertTrue(calls.all { it.startsWith("https://") && !it.contains("43.45678") })
    }
}
