package com.myweather

import com.google.gson.annotations.SerializedName
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

// Open-Meteo API가 내려주는 최상위 JSON 응답을 담는 데이터 클래스 (Spring의 Response DTO 역할)
data class WeatherResponse(
    val current: CurrentWeather,   // 현재 날씨 정보
    val hourly: HourlyWeather,     // 시간별 예보 정보
    val daily: DailyWeather        // 일별(주간) 예보 정보
)

// 현재 날씨 상세 정보
data class CurrentWeather(
    // @SerializedName: JSON의 키 이름(스네이크 케이스)을 코틀린 변수명(카멜 케이스)과 매핑
    @SerializedName("temperature_2m") val temperature: Double,       // 현재 기온 (지상 2m 기준, °C)
    @SerializedName("relative_humidity_2m") val humidity: Int,       // 현재 습도 (%)
    @SerializedName("apparent_temperature") val apparentTemp: Double,// 체감 온도 (°C)
    @SerializedName("weather_code") val weatherCode: Int             // WMO 날씨 상태 코드 (아래 헬퍼 함수로 한글 변환)
)

// 시간별 예보 정보 (각 리스트의 같은 인덱스끼리 하나의 시간대 데이터)
data class HourlyWeather(
    val time: List<String>,                                              // 시각 목록 (예: "2026-12-20T11:00")
    @SerializedName("temperature_2m") val temperatures: List<Double>,    // 시간별 기온 (°C)
    @SerializedName("precipitation_probability") val rainProbs: List<Int>// 시간별 강수 확률 (%)
)

// 일별(주간) 예보 정보 (각 리스트의 같은 인덱스끼리 하루치 데이터)
data class DailyWeather(
    val time: List<String>,                                                      // 날짜 목록 (예: "2026-12-20")
    @SerializedName("weather_code") val weatherCodes: List<Int>,                 // 일별 대표 날씨 코드
    @SerializedName("temperature_2m_max") val maxTemps: List<Double>,            // 최고 기온 (°C)
    @SerializedName("temperature_2m_min") val minTemps: List<Double>,            // 최저 기온 (°C)
    @SerializedName("precipitation_probability_max") val maxRainProbs: List<Int> // 하루 중 최대 강수 확률 (%)
)

// Retrofit API 인터페이스 (실제 호출할 HTTP 요청)
interface WeatherApiService {

    @GET("v1/forecast")
    //suspend: 코루틴 안에서 비동기로 실행되도록 지정(메인 스레드 멈춤 방지)
    suspend fun getForecast(
        @Query("latitude") lat: Double = 37.6015,     // 기본 위도: 중화동
        @Query("longitude") lon: Double = 127.0815,   // 기본 경도: 중화동
        @Query("current") current: String = "temperature_2m,relative_humidity_2m,apparent_temperature,weather_code",
        @Query("hourly") hourly: String = "temperature_2m,precipitation_probability",
        @Query("daily") daily: String = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max",
        @Query("timezone") timezone: String = "Asia/Seoul" // 한국 시간 기준으로 응답받기
    ) : WeatherResponse
}

// 싱글톤 Retrofit 클라이언트 (앱 전체에서 객체를 딱 한번만 만들어 재사용)
object WeatherClient {
    // by lazy: 실제 api가 처음 호출되는 시점에 객체를 생성(초기화)
    val api: WeatherApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")              // 기본 서버 주소
            .addConverterFactory(GsonConverterFactory.create())  // JSON 응답을 data class로 자동 변환
            .build()
            .create(WeatherApiService::class.java)               // 인터페이스 구현체 생성
    }
}

// Open-Meteo가 내려주는 WMO 숫자 코드를 사람이 읽기 좋은 한글 텍스트로 변환
fun weatherCodeToText(code: Int): String = when (code) {
    0 -> "맑음 ☀️"
    1, 2, 3 -> "구름 조금/흐림 ⛅"
    45, 48 -> "안개 🌫️"
    51, 53, 55, 61, 63, 65 -> "비 🌧️"
    71, 73, 75 -> "눈 ❄️"
    80, 81, 82 -> "소나기 🌦️"
    95, 96, 99 -> "천둥번개 ⛈️"
    else -> "흐림 ($code)"
}