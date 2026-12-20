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