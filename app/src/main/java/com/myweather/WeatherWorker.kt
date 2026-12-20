package com.myweather

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class WeatherWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val (baseDate, baseTime) = getKmaBaseDateTime()
            val ncstKey = "$baseDate $baseTime"

            val (vilageDate, vilageTime) = getVilageBaseDateTime()
            val vilageKey = "$vilageDate $vilageTime"

            val midTmFc = getMidTmFc()
            val airKey = getAirKoreaBaseKey()

            val lastNcst = WeatherCache.getString(applicationContext, WeatherCacheKeys.LAST_NCST_KEY)
            val lastAir = WeatherCache.getString(applicationContext, WeatherCacheKeys.LAST_AIR_TIME)
            val lastVilage = WeatherCache.getString(applicationContext, WeatherCacheKeys.LAST_VILAGE_KEY)
            val lastMid = WeatherCache.getString(applicationContext, WeatherCacheKeys.LAST_MID_KEY)

            // 1. 초단기실황 (매시 40분 이후 새 발표 시각일 때만 호출)
            if (lastNcst != ncstKey) {
                val kmaRes = KmaWeatherClient.api.getUltraSrtNcst(
                    baseDate = baseDate,
                    baseTime = baseTime
                )
                if (kmaRes.response.header.resultCode == "00") {
                    val items = kmaRes.response.body?.items?.item.orEmpty()
                    val map = items.associate { it.category to it.obsrValue }

                    WeatherCache.saveNcst(
                        context = applicationContext,
                        ncstKey = ncstKey,
                        temp = map["T1H"] ?: "--",
                        humidity = map["REH"] ?: "--",
                        windSpeed = map["WSD"] ?: "--",
                        pty = ptyCodeToText(map["PTY"])
                    )
                    Log.d("WeatherWorker", "초단기실황 갱신 완료 ($ncstKey)")
                }
            } else {
                Log.d("WeatherWorker", "초단기실황 스킵 (이미 최신: $ncstKey)")
            }

            // 2. 에어코리아 미세먼지 (매시 20분 이후 새 시각일 때만 별도 호출)
            if (lastAir != airKey) {
                val airRes = AirKoreaClient.api.getAirQuality()
                val dust = airRes.response.body?.items?.firstOrNull()
                if (dust != null) {
                    WeatherCache.saveAir(
                        context = applicationContext,
                        airKey = airKey,
                        pm10Value = dust.pm10Value ?: "--",
                        pm10Grade = dustGradeToText(dust.pm10Grade),
                        pm25Value = dust.pm25Value ?: "--",
                        pm25Grade = dustGradeToText(dust.pm25Grade),
                        dustTime = dust.dataTime ?: ""
                    )
                    Log.d("WeatherWorker", "미세먼지 갱신 완료 ($airKey)")
                }
            } else {
                Log.d("WeatherWorker", "미세먼지 스킵 (이미 최신: $airKey)")
            }

            // 3. 단기예보 (02, 05, 08, 11, 14, 17, 20, 23시 + 15분 이후 새 시각일 때만)
            if (lastVilage != vilageKey) {
                val vilageRes = KmaWeatherClient.api.getVilageFcst(
                    baseDate = vilageDate,
                    baseTime = vilageTime
                )
                if (vilageRes.response.header.resultCode == "00") {
                    WeatherCache.saveVilageKey(applicationContext, vilageKey)
                    Log.d("WeatherWorker", "단기예보 갱신 완료 ($vilageKey)")
                }
            } else {
                Log.d("WeatherWorker", "단기예보 스킵 (이미 최신: $vilageKey)")
            }

            // 4. 중기예보 (06시, 18시 + 10분 이후 새 발표 시각일 때만, NO_DATA면 직전 시각 재시도)
            if (lastMid != midTmFc) {
                val fmt = DateTimeFormatter.ofPattern("yyyyMMdd")
                val today = LocalDate.now()
                val candidates = listOf(
                    midTmFc,
                    "${today.minusDays(1).format(fmt)}1800",
                    "${today.minusDays(1).format(fmt)}0600"
                ).distinct()

                for (cand in candidates) {
                    val ta = KmaWeatherClient.api.getMidTa(tmFc = cand)
                    val land = KmaWeatherClient.api.getMidLandFcst(tmFc = cand)
                    if (ta.response.header.resultCode == "00" && land.response.header.resultCode == "00") {
                        WeatherCache.saveMidKey(applicationContext, cand)
                        Log.d("WeatherWorker", "중기예보 갱신 완료 (tmFc=$cand)")
                        break
                    }
                }
            } else {
                Log.d("WeatherWorker", "중기예보 스킵 (이미 최신: $midTmFc)")
            }

            Result.success()
        } catch (e: Exception) {
            Log.e("WeatherWorker", "백그라운드 갱신 실패, 재시도 예정", e)
            Result.retry()
        }
    }
}