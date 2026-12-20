package com.myweather

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlin.math.roundToInt

class WeatherWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val (baseDate, baseTime) = getKmaBaseDateTime()
            val ncstKey = "$baseDate $baseTime"
            val airKey = getAirKoreaBaseKey()

            // 1. 기상청 초단기실황 갱신
            val lastNcstKey = WeatherCache.getString(applicationContext, WeatherCacheKeys.LAST_NCST_KEY)
            if (lastNcstKey != ncstKey) {
                val kmaRes = KmaWeatherClient.api.getUltraSrtNcst(
                    baseDate = baseDate,
                    baseTime = baseTime
                )
                if (kmaRes.response.header.resultCode == "00") {
                    val items = kmaRes.response.body?.items?.item.orEmpty()
                    val map = items.associate { it.category to it.obsrValue }

                    val prevPty = WeatherCache.getString(applicationContext, WeatherCacheKeys.PTY) ?: "강수 없음 ☀️"
                    val newPty = ptyCodeToText(map["PTY"])

                    val wasRaining = !prevPty.startsWith("강수 없음") && prevPty != "정보 없음"
                    val isRaining = !newPty.startsWith("강수 없음") && newPty != "정보 없음"

                    // 1. 비/눈 시작 알림 (강수 없음 -> 비/눈)
                    if (!wasRaining && isRaining) {
                        WeatherNotifier.sendDustAlert(
                            context = applicationContext,
                            title = "☔ 강수 알림",
                            message = "현재 서울 중화동: $newPty",
                            notifId = WeatherNotifier.NOTIF_ID_RAIN
                        )
                    }
                    //2. 그쳤을 때
                    else if (wasRaining && !isRaining) {
                        WeatherNotifier.sendDustAlert(
                            context = applicationContext,
                            title = "☀️ 강수 종료 알림",
                            message = "비/눈이 그쳤습니다.",
                            notifId = WeatherNotifier.NOTIF_ID_RAIN
                        )
                    }
                    WeatherCache.saveNcst(
                        context = applicationContext,
                        ncstKey = ncstKey,
                        temp = map["T1H"]?.toDoubleOrNull()?.roundToInt()?.toString() ?: "--",
                        humidity = map["REH"] ?: "--",
                        windSpeed = map["WSD"] ?: "--",
                        pty = ptyCodeToText(map["PTY"])
                    )
                    Log.d("WeatherWorker", "실황 갱신 완료 ($ncstKey)")
                }
            }

            // 2. 에어코리아 미세먼지 갱신 + 등급 변화 알림
            val lastAirKey = WeatherCache.getString(applicationContext, WeatherCacheKeys.LAST_AIR_KEY)
            if (lastAirKey != airKey) {
                val airRes = AirKoreaClient.api.getAirQuality()
                val dust = airRes.response.body?.items?.firstOrNull()

                if (dust != null) {
                    // 저장하기 전에 이전 등급 먼저 꺼내기
                    val prevPm10 = WeatherCache.getString(applicationContext, WeatherCacheKeys.PM10_GRADE) ?: "좋음"
                    val prevPm25 = WeatherCache.getString(applicationContext, WeatherCacheKeys.PM25_GRADE) ?: "좋음"

                    // 수치 기준으로 직접 등급 계산 (API 24시간 이동평균 오차 방지)
                    val newPm10 = pm10ValueToGrade(dust.pm10Value)
                    val newPm25 = pm25ValueToGrade(dust.pm25Value)

                    val badGrades = setOf("나쁨", "매우나쁨")

                    // 악화 감지 (좋음/보통 -> 나쁨/매우나쁨)
                    val pm10Worsened = prevPm10 !in badGrades && newPm10 in badGrades
                    val pm25Worsened = prevPm25 !in badGrades && newPm25 in badGrades

                    // 호전 감지 (나쁨/매우나쁨 -> 좋음)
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

                    // 비교 끝났으니 새 값 저장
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
            }

            // 3. 홈 화면 위젯 최신 캐시로 새로고침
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