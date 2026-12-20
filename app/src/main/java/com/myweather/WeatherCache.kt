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
    private val Context.weatherDataStore by preferencesDataStore(name = "weather_cache")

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

    //중기예보 키
    const val MID_TM_FC = "mid_tm_fc"
    const val MID_REG_ID = "mid_reg_id"
    const val MID_DAILY_RAW = "mid_daily_raw"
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
    suspend fun saveMidForecast(
        context: Context,
        tmFc: String,
        regId: String,
        dailyList: List<DailyForecast>
    ) {
        if (dailyList.isEmpty()) return
        val serialized = dailyList.joinToString(";;") { d ->
            listOf(
                d.dateLabel,
                d.minTemp,
                d.maxTemp,
                d.skyText,
                d.pop,
                d.humidity
            ).joinToString("|")
        }
        context.weatherDataStore.edit { prefs ->
            prefs[stringPreferencesKey(WeatherCacheKeys.MID_TM_FC)] = tmFc
            prefs[stringPreferencesKey(WeatherCacheKeys.MID_REG_ID)] = regId
            prefs[stringPreferencesKey(WeatherCacheKeys.MID_DAILY_RAW)] = serialized
        }
    }

    suspend fun getMidForecast(context: Context): CachedMidForecast? {
        val prefs = context.weatherDataStore.data.first()
        val tmFc = prefs[stringPreferencesKey(WeatherCacheKeys.MID_TM_FC)].orEmpty()
        val regId = prefs[stringPreferencesKey(WeatherCacheKeys.MID_REG_ID)].orEmpty()
        val raw = prefs[stringPreferencesKey(WeatherCacheKeys.MID_DAILY_RAW)].orEmpty()
        if (tmFc.isBlank() || raw.isBlank()) return null

        val list = raw.split(";;").mapNotNull { row ->
            val parts = row.split("|")
            if (parts.size < 5) return@mapNotNull null
            DailyForecast(
                dateLabel = parts[0],
                minTemp = parts[1],
                maxTemp = parts[2],
                skyText = parts[3],
                pop = parts[4],
                humidity = parts.getOrElse(5) { "" }
            )
        }
        return if (list.isNotEmpty()) CachedMidForecast(tmFc, regId, list) else null
    }
}

data class CachedMidForecast(
    val tmFc: String,
    val regId: String,
    val dailyList: List<DailyForecast>
)



fun expectedMidTmFc(
    now: java.time.LocalDateTime = java.time.LocalDateTime.now(),
    bufferMinutes: Long = 15
): String {
    val fmt = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd")
    val effective = now.minusMinutes(bufferMinutes)
    val dateStr = effective.format(fmt)

    return when {
        effective.hour >= 18 -> "${dateStr}1800"
        effective.hour >= 6 -> "${dateStr}0600"
        else -> "${effective.toLocalDate().minusDays(1).format(fmt)}1800"
    }
}

fun isMidCacheValid(
    cached: CachedMidForecast?,
    expectedTmFc: String,
    expectedRegId: String
): Boolean {
    if (cached == null || cached.dailyList.isEmpty()) return false
    return cached.tmFc == expectedTmFc && cached.regId == expectedRegId
}