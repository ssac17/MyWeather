package com.myweather

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.math.roundToInt

class WeatherWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            // 0. 현재 위치 가져오기 (유효 격자 범위 밖이거나 실패하면 캐시 -> 기본값 서울 중랑구 61/128)
            val currentLoc = try {
                LocationHelper.getCurrentLocation(applicationContext)
            } catch (e: Exception) {
                null
            }

            val isValidGrid = currentLoc != null &&
                    currentLoc.nx in 1..149 &&
                    currentLoc.ny in 1..253

            if (isValidGrid && currentLoc != null) {
                WeatherCache.saveLocation(
                    context = applicationContext,
                    nx = currentLoc.nx,
                    ny = currentLoc.ny,
                    dongName = currentLoc.dongName
                )
            }

            val nx = if (isValidGrid) {
                currentLoc!!.nx
            } else {
                WeatherCache.getString(applicationContext, WeatherCacheKeys.NX)
                    ?.toIntOrNull()
                    ?.takeIf { it in 1..149 }
                    ?: 61
            }

            val ny = if (isValidGrid) {
                currentLoc!!.ny
            } else {
                WeatherCache.getString(applicationContext, WeatherCacheKeys.NY)
                    ?.toIntOrNull()
                    ?.takeIf { it in 1..253 }
                    ?: 128
            }

            val dongName = if (isValidGrid) {
                currentLoc!!.dongName
            } else {
                WeatherCache.getString(applicationContext, WeatherCacheKeys.DONG_NAME)
                    ?: "서울 중랑구"
            }

            val (baseDate, baseTime) = getKmaBaseDateTime()
            val ncstKey = "$baseDate $baseTime ($nx,$ny)"
            val airKey = getAirKoreaBaseKey()

            val lastNcstKey = WeatherCache.getString(applicationContext, WeatherCacheKeys.LAST_NCST_KEY)
            val lastAirKey = WeatherCache.getString(applicationContext, WeatherCacheKeys.LAST_AIR_KEY)

            val needNcst = lastNcstKey != ncstKey
            val needAir = lastAirKey != airKey

            // 1. 기상청 초단기실황 & 에어코리아 미세먼지 병렬 호출
            val (kmaRes, airRes) = coroutineScope {
                val ncstDeferred = if (needNcst) {
                    async {
                        runCatching {
                            KmaWeatherClient.api.getUltraSrtNcst(
                                baseDate = baseDate,
                                baseTime = baseTime,
                                nx = nx,
                                ny = ny
                            )
                        }.getOrNull()
                    }
                } else null

                val airDeferred = if (needAir) {
                    async {
                        runCatching {
                            AirKoreaClient.api.getAirQuality()
                        }.getOrNull()
                    }
                } else null

                ncstDeferred?.await() to airDeferred?.await()
            }

            // 2. 기상청 초단기실황 결과 처리
            if (kmaRes != null && kmaRes.response.header.resultCode == "00") {
                val items = kmaRes.response.body?.items?.item.orEmpty()
                val map = items.associate { it.category to it.obsrValue }

                val prevPty = WeatherCache.getString(applicationContext, WeatherCacheKeys.PTY) ?: "강수 없음 ☀️"
                val newPty = ptyCodeToText(map["PTY"])

                val wasRaining = !prevPty.startsWith("강수 없음") && prevPty != "정보 없음"
                val isRaining = !newPty.startsWith("강수 없음") && newPty != "정보 없음"

                if (!wasRaining && isRaining) {
                    WeatherNotifier.sendDustAlert(
                        context = applicationContext,
                        title = "☔ 강수 알림",
                        message = "현재 $dongName: $newPty",
                        notifId = WeatherNotifier.NOTIF_ID_RAIN
                    )
                } else if (wasRaining && !isRaining) {
                    WeatherNotifier.sendDustAlert(
                        context = applicationContext,
                        title = "☀️ 강수 종료 알림",
                        message = "$dongName: 비/눈이 그쳤습니다.",
                        notifId = WeatherNotifier.NOTIF_ID_RAIN
                    )
                }

                WeatherCache.saveNcst(
                    context = applicationContext,
                    ncstKey = ncstKey,
                    temp = map["T1H"]?.toDoubleOrNull()?.roundToInt()?.toString() ?: "--",
                    humidity = map["REH"] ?: "--",
                    windSpeed = map["WSD"] ?: "--",
                    pty = newPty
                )
                Log.d("WeatherWorker", "실황 갱신 완료 ($dongName / $ncstKey)")
            }

            // 3. 에어코리아 미세먼지 결과 처리
            val dust = airRes?.response?.body?.items?.firstOrNull()
            if (dust != null) {
                val prevPm10 = WeatherCache.getString(applicationContext, WeatherCacheKeys.PM10_GRADE) ?: "좋음"
                val prevPm25 = WeatherCache.getString(applicationContext, WeatherCacheKeys.PM25_GRADE) ?: "좋음"

                val newPm10 = pm10ValueToGrade(dust.pm10Value)
                val newPm25 = pm25ValueToGrade(dust.pm25Value)

                val badGrades = setOf("나쁨", "매우나쁨")
                val pm10Worsened = prevPm10 !in badGrades && newPm10 in badGrades
                val pm25Worsened = prevPm25 !in badGrades && newPm25 in badGrades
                val pm10Improved = prevPm10 in badGrades && newPm10 == "좋음"
                val pm25Improved = prevPm25 in badGrades && newPm25 == "좋음"

                when {
                    pm10Worsened || pm25Worsened -> {
                        WeatherNotifier.sendDustAlert(
                            context = applicationContext,
                            title = "😷 대기질 악화 알림",
                            message = "미세먼지: $newPm10 (${dust.pm10Value}) · 초미세먼지: $newPm25 (${dust.pm25Value})"
                        )
                    }
                    pm10Improved || pm25Improved -> {
                        WeatherNotifier.sendDustAlert(
                            context = applicationContext,
                            title = "🌿 대기질 개선 알림",
                            message = "미세먼지: $newPm10 (${dust.pm10Value}) · 초미세먼지: $newPm25 (${dust.pm25Value})"
                        )
                    }
                }

                WeatherCache.saveAir(
                    context = applicationContext,
                    airKey = airKey,
                    pm10Value = dust.pm10Value ?: "--",
                    pm10Grade = newPm10,
                    pm25Value = dust.pm25Value ?: "--",
                    pm25Grade = newPm25,
                    dustTime = dust.dataTime ?: ""
                )
                Log.d("WeatherWorker", "미세먼지 갱신 완료 ($airKey)")
            }

            // 4. 홈 화면 위젯 최신 캐시로 새로고침
            WeatherWidget().updateAll(applicationContext)

            Result.success()
        } catch (e: Exception) {
            Log.e("WeatherWorker", "백그라운드 갱신 실패", e)
            Result.retry()
        }
    }
}

// 수치 기준 등급 계산 (에어코리아 실시간 기준)
fun pm10ValueToGrade(value: String?): String {
    val v = value?.toIntOrNull() ?: return "정보없음"
    return when {
        v <= 30 -> "좋음"
        v <= 80 -> "보통"
        v <= 150 -> "나쁨"
        else -> "매우나쁨"
    }
}

fun pm25ValueToGrade(value: String?): String {
    val v = value?.toIntOrNull() ?: return "정보없음"
    return when {
        v <= 15 -> "좋음"
        v <= 35 -> "보통"
        v <= 75 -> "나쁨"
        else -> "매우나쁨"
    }
}