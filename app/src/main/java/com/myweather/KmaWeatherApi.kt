package com.myweather

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// 기상청 초단기실황 응답 DTO
data class KmaResponse(
    val response: KmaResponseBody
)

data class KmaResponseBody(
    val header: KmaHeader,
    val body: KmaBody?
)

data class KmaHeader(
    val resultCode: String,
    val resultMsg: String
)

data class KmaBody(
    val items: KmaItems?
)

data class KmaItems(
    val item: List<KmaItem>
)

data class KmaItem(
    val category: String,   // T1H(기온), REH(습도), PTY(강수형태), WSD(풍속) 등
    val obsrValue: String   // 실황 값
)

// Retrofit API 인터페이스
interface KmaWeatherApiService {
    @GET("1360000/VilageFcstInfoService_2.0/getUltraSrtNcst")
    suspend fun getUltraSrtNcst(
        // Encoding 키를 그대로 쓰므로 encoded = true 필수!
        @Query("serviceKey", encoded = true) serviceKey: String = BuildConfig.KMA_API_KEY,
        @Query("numOfRows") numOfRows: Int = 20,
        @Query("pageNo") pageNo: Int = 1,
        @Query("dataType") dataType: String = "JSON",
        @Query("base_date") baseDate: String,
        @Query("base_time") baseTime: String,
        @Query("nx") nx: Int = 61,   // 중화동 격자 X
        @Query("ny") ny: Int = 128   // 중화동 격자 Y
    ): KmaResponse

    @GET("1360000/VilageFcstInfoService_2.0/getUltraSrtFcst")
    suspend fun getUltraSrtFcst(
        @Query("serviceKey", encoded = true) serviceKey: String = BuildConfig.KMA_API_KEY,
        @Query("numOfRows") numOfRows: Int = 60, // 6시간 * 항목 10개 = 60개
        @Query("pageNo") pageNo: Int = 1,
        @Query("dataType") dataType: String = "JSON",
        @Query("base_date") baseDate: String,
        @Query("base_time") baseTime: String,
        @Query("nx") nx: Int = 61,
        @Query("ny") ny: Int = 128
    ): KmaFcstResponse
}

// 싱글톤 클라이언트
object KmaWeatherClient {
    val api: KmaWeatherApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://apis.data.go.kr/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(KmaWeatherApiService::class.java)
    }
}

// 기상청 초단기실황 발표 시각 계산 (매시 40분 이후에 해당 정시 데이터 제공)
fun getKmaBaseDateTime(): Pair<String, String> {
    var now = LocalDateTime.now()
    if (now.minute < 40) {
        now = now.minusHours(1)
    }
    val date = now.format(DateTimeFormatter.ofPattern("yyyyMMdd"))
    val time = now.format(DateTimeFormatter.ofPattern("HH00"))
    return date to time
}

// --- 초단기예보 응답 DTO (기존 파일 아래에 추가) ---
data class KmaFcstResponse(
    val response: KmaFcstResponseBody
)

data class KmaFcstResponseBody(
    val header: KmaHeader,
    val body: KmaFcstBody?
)

data class KmaFcstBody(
    val items: KmaFcstItems?
)

data class KmaFcstItems(
    val item: List<KmaFcstItem>
)

data class KmaFcstItem(
    val category: String,   // T1H(기온), SKY(하늘상태), PTY(강수형태), RN1(1시간 강수량)
    val fcstDate: String,   // 예보 일자 (yyyyMMdd)
    val fcstTime: String,   // 예보 시각 (HH00)
    val fcstValue: String   // 예보 값
)

// 시간별 예보를 UI에서 쓰기 편하게 묶어둔 모델
data class HourlyForecast(
    val time: String,       // "14시"
    val temp: String,       // "5"
    val skyText: String,    // "맑음 ☀️"
    val rain: String        // "강수없음" 또는 "1mm"
)

// 기상청 초단기예보 발표 시각 계산 (매시 30분 발표, 45분 이후 조회 가능)
fun getKmaFcstBaseDateTime(): Pair<String, String> {
    var now = LocalDateTime.now()
    if (now.minute < 45) {
        now = now.minusHours(1)
    }
    val date = now.format(DateTimeFormatter.ofPattern("yyyyMMdd"))
    val time = now.format(DateTimeFormatter.ofPattern("HH30"))
    return date to time
}

// 하늘상태(SKY) + 강수형태(PTY) 조합 텍스트
fun skyAndPtyToText(sky: String?, pty: String?): String {
    if (pty != null && pty != "0") {
        return ptyCodeToText(pty) // 비/눈 등이 있으면 강수형태 우선 표시
    }
    return when (sky) {
        "1" -> "맑음 ☀️"
        "3" -> "구름많음 ⛅"
        "4" -> "흐림 ☁️"
        else -> "알 수 없음"
    }
}