package com.myweather

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

val Context.weatherDataStore: DataStore<Preferences> by preferencesDataStore(name = "weather_cache")

object WeatherCacheKeys {
    // 마지막으로 성공적으로 가져온 발표 시각 (중복 호출 방지용)
    val LAST_NCST_KEY = stringPreferencesKey("last_ncst_key")
    val LAST_AIR_KEY = stringPreferencesKey("last_air_key")
    val LAST_VILAGE_KEY = stringPreferencesKey("last_vilage_key")
    val LAST_MID_KEY = stringPreferencesKey("last_mid_key")

    // 위치 캐시 (GPS)
    val NX = stringPreferencesKey("nx")
    val NY = stringPreferencesKey("ny")
    val DONG_NAME = stringPreferencesKey("dong_name")

    // 위젯/앱에서 바로 꺼내 쓸 요약 캐시 데이터
    val TEMP = stringPreferencesKey("temp")
    val HUMIDITY = stringPreferencesKey("humidity")
    val WIND_SPEED = stringPreferencesKey("wind_speed")
    val PTY = stringPreferencesKey("pty")
    val PM10_VALUE = stringPreferencesKey("pm10_value")
    val PM10_GRADE = stringPreferencesKey("pm10_grade")
    val PM25_VALUE = stringPreferencesKey("pm25_value")
    val PM25_GRADE = stringPreferencesKey("pm25_grade")
    val DUST_TIME = stringPreferencesKey("dust_time")
    val UPDATED_AT = stringPreferencesKey("updated_at")
}

object WeatherCache {
    suspend fun read(context: Context): Map<Preferences.Key<*>, Any> {
        return context.weatherDataStore.data.first().asMap()
    }

    suspend fun getString(context: Context, key: Preferences.Key<String>): String? {
        return context.weatherDataStore.data.first()[key]
    }

    suspend fun saveLocation(
        context: Context,
        nx: Int,
        ny: Int,
        dongName: String
    ) {
        context.weatherDataStore.edit { prefs ->
            prefs[WeatherCacheKeys.NX] = nx.toString()
            prefs[WeatherCacheKeys.NY] = ny.toString()
            prefs[WeatherCacheKeys.DONG_NAME] = dongName
        }
    }

    suspend fun saveNcst(
        context: Context,
        ncstKey: String,
        temp: String,
        humidity: String,
        windSpeed: String,
        pty: String
    ) {
        context.weatherDataStore.edit { prefs ->
            prefs[WeatherCacheKeys.LAST_NCST_KEY] = ncstKey
            prefs[WeatherCacheKeys.TEMP] = temp
            prefs[WeatherCacheKeys.HUMIDITY] = humidity
            prefs[WeatherCacheKeys.WIND_SPEED] = windSpeed
            prefs[WeatherCacheKeys.PTY] = pty
            prefs[WeatherCacheKeys.UPDATED_AT] = System.currentTimeMillis().toString()
        }
    }

    suspend fun saveAir(
        context: Context,
        airKey: String,
        pm10Value: String,
        pm10Grade: String,
        pm25Value: String,
        pm25Grade: String,
        dustTime: String
    ) {
        context.weatherDataStore.edit { prefs ->
            prefs[WeatherCacheKeys.LAST_AIR_KEY] = airKey
            prefs[WeatherCacheKeys.PM10_VALUE] = pm10Value
            prefs[WeatherCacheKeys.PM10_GRADE] = pm10Grade
            prefs[WeatherCacheKeys.PM25_VALUE] = pm25Value
            prefs[WeatherCacheKeys.PM25_GRADE] = pm25Grade
            prefs[WeatherCacheKeys.DUST_TIME] = dustTime
            prefs[WeatherCacheKeys.UPDATED_AT] = System.currentTimeMillis().toString()
        }
    }

    suspend fun saveVilageKey(context: Context, vilageKey: String) {
        context.weatherDataStore.edit { prefs ->
            prefs[WeatherCacheKeys.LAST_VILAGE_KEY] = vilageKey
        }
    }

    suspend fun saveMidKey(context: Context, midKey: String) {
        context.weatherDataStore.edit { prefs ->
            prefs[WeatherCacheKeys.LAST_MID_KEY] = midKey
        }
    }
}