package com.myweather

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// 에어코리아 실시간 측정정보 응답 DTO
data class AirKoreaResponse(
    val response: AirKoreaResponseBody
)

data class AirKoreaResponseBody(
    val header: AirKoreaHeader,
    val body: AirKoreaBody?
)

data class AirKoreaHeader(
    val resultCode: String,
    val resultMsg: String
)

data class AirKoreaBody(
    val items: List<AirKoreaItem>?
)

data class AirKoreaItem(
    val dataTime: String?,   // 측정 일시
    val pm10Value: String?,  // 미세먼지(PM10) 농도
    val pm25Value: String?,  // 초미세먼지(PM2.5) 농도
    val pm10Grade: String?,  // 미세먼지 등급 (1:좋음, 2:보통, 3:나쁨, 4:매우나쁨)
    val pm25Grade: String?   // 초미세먼지 등급
)

// Retrofit API 인터페이스
interface AirKoreaApiService {
    @GET("B552584/ArpltnInforInqireSvc/getMsrstnAcctoRltmMesureDnsty")
    suspend fun getAirQuality(
        @Query("serviceKey", encoded = true) serviceKey: String = BuildConfig.AIRKOREA_API_KEY,
        @Query("returnType") returnType: String = "json",
        @Query("numOfRows") numOfRows: Int = 1,
        @Query("pageNo") pageNo: Int = 1,
        @Query("stationName") stationName: String = "중랑구",
        @Query("dataTerm") dataTerm: String = "DAILY",
        @Query("ver") ver: String = "1.0"
    ): AirKoreaResponse
}

// 싱글톤 클라이언트
object AirKoreaClient {
    val api: AirKoreaApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://apis.data.go.kr/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AirKoreaApiService::class.java)
    }
}

// 에어코리아 등급 숫자 -> 한글 변환
fun dustGradeToText(grade: String?): String = when (grade) {
    "1" -> "좋음"
    "2" -> "보통"
    "3" -> "나쁨"
    "4" -> "매우나쁨"
    else -> "정보없음"
}

// 5. 에어코리아 기준 시각 계산 (매시 정각 측정, 20분 버퍼 적용)
fun getAirKoreaBaseKey(): String {
    var now = LocalDateTime.now()
    if (now.minute < 20) {
        now = now.minusHours(1)
    }
    return now.format(DateTimeFormatter.ofPattern("yyyyMMdd HH00"))
}