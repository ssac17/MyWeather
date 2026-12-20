package com.myweather

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// 중기예보 JSON 맵 타입 별칭 (꺾쇠 중첩 방지)
typealias MidForecastMap = Map<String, Any>

// --- 공통 헤더 ---
data class KmaHeader(
    val resultCode: String,
    val resultMsg: String
)

// --- 1. 초단기실황 응답 DTO ---
data class KmaWeatherResponse(
    val response: KmaResponseBody
)

data class KmaResponseBody(
    val header: KmaHeader,
    val body: KmaBody?
)

data class KmaBody(
    val items: KmaItems?
)

data class KmaItems(
    val item: List<KmaItem>
)

data class KmaItem(
    val category: String,
    val obsrValue: String
)

// --- 2. 초단기예보 & 단기예보 응답 DTO ---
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
    val category: String,   // T1H/TMP(기온), SKY(하늘상태), PTY(강수형태), RN1(강수량), POP(강수확률), REH(습도)
    val fcstDate: String,   // 예보 일자 (yyyyMMdd)
    val fcstTime: String,   // 예보 시각 (HH00)
    val fcstValue: String   // 예보 값
)

// --- 3. 중기예보 응답 DTO ---
data class MidTaResponse(
    val response: MidTaResponseBody
)

data class MidTaResponseBody(
    val header: KmaHeader,
    val body: MidTaBody?
)

data class MidTaBody(
    val items: MidTaItems?
)

data class MidTaItems(
    val item: List<MidForecastMap>?
)

data class MidLandResponse(
    val response: MidLandResponseBody
)

data class MidLandResponseBody(
    val header: KmaHeader,
    val body: MidLandBody?
)

data class MidLandBody(
    val items: MidLandItems?
)

data class MidLandItems(
    val item: List<MidForecastMap>?
)

// --- UI용 정리 모델 ---
data class HourlyForecast(
    val time: String,
    val temp: String,
    val skyText: String,
    val rain: String
)

data class DailyForecast(
    val dateLabel: String, // "오늘", "내일", "모레", "24일(목)" 등
    val minTemp: String,
    val maxTemp: String,
    val skyText: String,
    val pop: String,
    val humidity: String = ""
)

// --- Retrofit API 인터페이스 ---
interface KmaWeatherApiService {
    // 1. 초단기실황조회 (서울 중화동 격자: nx=61, ny=128)
    @GET("1360000/VilageFcstInfoService_2.0/getUltraSrtNcst")
    suspend fun getUltraSrtNcst(
        @Query("serviceKey", encoded = true) serviceKey: String = BuildConfig.KMA_API_KEY,
        @Query("numOfRows") numOfRows: Int = 10,
        @Query("pageNo") pageNo: Int = 1,
        @Query("dataType") dataType: String = "JSON",
        @Query("base_date") baseDate: String,
        @Query("base_time") baseTime: String,
        @Query("nx") nx: Int = 61,
        @Query("ny") ny: Int = 128
    ): KmaWeatherResponse

    // 2. 초단기예보조회
    @GET("1360000/VilageFcstInfoService_2.0/getUltraSrtFcst")
    suspend fun getUltraSrtFcst(
        @Query("serviceKey", encoded = true) serviceKey: String = BuildConfig.KMA_API_KEY,
        @Query("numOfRows") numOfRows: Int = 60,
        @Query("pageNo") pageNo: Int = 1,
        @Query("dataType") dataType: String = "JSON",
        @Query("base_date") baseDate: String,
        @Query("base_time") baseTime: String,
        @Query("nx") nx: Int = 61,
        @Query("ny") ny: Int = 128
    ): KmaFcstResponse

    // 3. 단기예보조회 (48시간 그래프 + 오늘~모레)
    @GET("1360000/VilageFcstInfoService_2.0/getVilageFcst")
    suspend fun getVilageFcst(
        @Query("serviceKey", encoded = true) serviceKey: String = BuildConfig.KMA_API_KEY,
        @Query("numOfRows") numOfRows: Int = 1000,
        @Query("pageNo") pageNo: Int = 1,
        @Query("dataType") dataType: String = "JSON",
        @Query("base_date") baseDate: String,
        @Query("base_time") baseTime: String,
        @Query("nx") nx: Int = 61,
        @Query("ny") ny: Int = 128
    ): KmaFcstResponse

    // 4. 중기기온조회 (서울 regId: 11B10101) -> MID_KMA_API_KEY 사용
    @GET("1360000/MidFcstInfoService/getMidTa")
    suspend fun getMidTa(
        @Query("serviceKey", encoded = true) serviceKey: String = BuildConfig.MID_KMA_API_KEY,
        @Query("numOfRows") numOfRows: Int = 10,
        @Query("pageNo") pageNo: Int = 1,
        @Query("dataType") dataType: String = "JSON",
        @Query("regId") regId: String = "11B10101",
        @Query("tmFc") tmFc: String
    ): MidTaResponse

    // 5. 중기육상예보조회 (서울·인천·경기도 regId: 11B00000) -> MID_KMA_API_KEY 사용
    @GET("1360000/MidFcstInfoService/getMidLandFcst")
    suspend fun getMidLandFcst(
        @Query("serviceKey", encoded = true) serviceKey: String = BuildConfig.MID_KMA_API_KEY,
        @Query("numOfRows") numOfRows: Int = 10,
        @Query("pageNo") pageNo: Int = 1,
        @Query("dataType") dataType: String = "JSON",
        @Query("regId") regId: String = "11B00000",
        @Query("tmFc") tmFc: String
    ): MidLandResponse
}

// --- Retrofit 클라이언트 싱글톤 ---
object KmaWeatherClient {
    private const val BASE_URL = "https://apis.data.go.kr/"

    val api: KmaWeatherApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(KmaWeatherApiService::class.java)
    }
}

// --- 발표 시각 계산 함수들 ---

// 1. 초단기실황 발표 시각 계산 (매시 정각, 40분 이후 조회 가능)
fun getKmaBaseDateTime(): Pair<String, String> {
    var now = LocalDateTime.now()
    if (now.minute < 40) {
        now = now.minusHours(1)
    }
    val date = now.format(DateTimeFormatter.ofPattern("yyyyMMdd"))
    val time = now.format(DateTimeFormatter.ofPattern("HH00"))
    return date to time
}

// 2. 초단기예보 발표 시각 계산 (매시 30분 발표, 45분 이후 조회 가능)
fun getKmaFcstBaseDateTime(): Pair<String, String> {
    var now = LocalDateTime.now()
    if (now.minute < 45) {
        now = now.minusHours(1)
    }
    val date = now.format(DateTimeFormatter.ofPattern("yyyyMMdd"))
    val time = now.format(DateTimeFormatter.ofPattern("HH30"))
    return date to time
}

// 3. 단기예보 발표 시각 계산 (02, 05, 08, 11, 14, 17, 20, 23시 + 15분 이후 조회 가능)
fun getVilageBaseDateTime(): Pair<String, String> {
    val now = LocalDateTime.now()
    val baseHours = listOf(2, 5, 8, 11, 14, 17, 20, 23)
    var targetDate = now.toLocalDate()
    var targetHour = baseHours.lastOrNull { hour ->
        hour < now.hour || (hour == now.hour && now.minute >= 15)
    }

    if (targetHour == null) {
        targetDate = targetDate.minusDays(1)
        targetHour = 23
    }

    val dateStr = targetDate.format(DateTimeFormatter.ofPattern("yyyyMMdd"))
    val timeStr = String.format("%02d00", targetHour)
    return dateStr to timeStr
}

// 4. 중기예보 발표 시각 계산 (매일 06시, 18시 발표 + 10분 버퍼 적용)
fun getMidTmFc(): String {
    val now = LocalDateTime.now()
    val fmt = DateTimeFormatter.ofPattern("yyyyMMdd")
    val after0610 = now.hour > 6 || (now.hour == 6 && now.minute >= 10)
    val after1810 = now.hour > 18 || (now.hour == 18 && now.minute >= 10)

    return when {
        after1810 -> "${now.format(fmt)}1800"
        after0610 -> "${now.format(fmt)}0600"
        else -> "${now.minusDays(1).format(fmt)}1800"
    }
}

// 하늘상태(SKY) + 강수형태(PTY) 조합 텍스트
fun skyAndPtyToText(sky: String?, pty: String?): String {
    if (pty != null && pty != "0") {
        return ptyCodeToText(pty)
    }
    return when (sky) {
        "1" -> "맑음 ☀️"
        "3" -> "구름많음 ⛅"
        "4" -> "흐림 ☁️"
        else -> "알 수 없음"
    }
}