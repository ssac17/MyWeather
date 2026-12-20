package com.myweather

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

// 화면에 뿌려줄 정리된 상태 데이터
data class WeatherUiState(
    val temp: String = "--",
    val humidity: String = "--",
    val windSpeed: String = "--",
    val pty: String = "알 수 없음",
    val pm10Value: String = "--",
    val pm10Grade: String = "정보없음",
    val pm25Value: String = "--",
    val pm25Grade: String = "정보없음",
    val baseDateTime: String = "",
    val dustTime: String = "",
    val hourlyList: List<HourlyForecast> = emptyList()
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WeatherScreen()
                }
            }
        }
    }
}

@Composable
fun WeatherScreen() {
    var uiState by remember { mutableStateOf(WeatherUiState()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    fun fetchAll() {
        isLoading = true
        errorMessage = null
        scope.launch {
            try {
                val (baseDate, baseTime) = getKmaBaseDateTime()
                val (fcstDate, fcstTime) = getKmaFcstBaseDateTime()

                // 코루틴 async로 3개 API를 병렬(동시) 호출
                val kmaDeferred = async {
                    KmaWeatherClient.api.getUltraSrtNcst(
                        baseDate = baseDate,
                        baseTime = baseTime
                    )
                }
                val fcstDeferred = async {
                    KmaWeatherClient.api.getUltraSrtFcst(
                        baseDate = fcstDate,
                        baseTime = fcstTime
                    )
                }
                val airDeferred = async {
                    AirKoreaClient.api.getAirQuality()
                }

                val kmaRes = kmaDeferred.await()
                val fcstRes = fcstDeferred.await()
                val airRes = airDeferred.await()

                // 기상청 resultCode 체크 ("00"이 정상)
                if (kmaRes.response.header.resultCode != "00") {
                    throw Exception("기상청 실황 에러: ${kmaRes.response.header.resultMsg}")
                }
                if (fcstRes.response.header.resultCode != "00") {
                    throw Exception("기상청 예보 에러: ${fcstRes.response.header.resultMsg}")
                }

                // 1. 초단기실황: category -> obsrValue 맵으로 변환
                val items = kmaRes.response.body?.items?.item.orEmpty()
                val map = items.associate { it.category to it.obsrValue }

                // 2. 초단기예보: 시간(fcstDate + fcstTime)별로 묶어서 변환
                val fcstItems = fcstRes.response.body?.items?.item.orEmpty()
                val hourlyList = fcstItems
                    .groupBy { it.fcstDate + it.fcstTime }
                    .toSortedMap()
                    .map { (dateTimeKey, group) ->
                        val catMap = group.associate { it.category to it.fcstValue }
                        val hour = dateTimeKey.substring(8, 10)
                        HourlyForecast(
                            time = "${hour}시",
                            temp = catMap["T1H"] ?: "--",
                            skyText = skyAndPtyToText(catMap["SKY"], catMap["PTY"]),
                            rain = catMap["RN1"] ?: "강수없음"
                        )
                    }

                // 3. 에어코리아 첫 번째 측정 데이터
                val dust = airRes.response.body?.items?.firstOrNull()

                uiState = WeatherUiState(
                    temp = map["T1H"] ?: "--",
                    humidity = map["REH"] ?: "--",
                    windSpeed = map["WSD"] ?: "--",
                    pty = ptyCodeToText(map["PTY"]),
                    pm10Value = dust?.pm10Value ?: "--",
                    pm10Grade = dustGradeToText(dust?.pm10Grade),
                    pm25Value = dust?.pm25Value ?: "--",
                    pm25Grade = dustGradeToText(dust?.pm25Grade),
                    baseDateTime = "$baseDate $baseTime",
                    dustTime = dust?.dataTime ?: "",
                    hourlyList = hourlyList
                )
            } catch (e: Exception) {
                errorMessage = "불러오기 실패: ${e.message}"
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        fetchAll()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("중화동 날씨 & 미세먼지", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))

        when {
            isLoading -> CircularProgressIndicator()
            errorMessage != null -> Text(
                text = errorMessage ?: "",
                color = MaterialTheme.colorScheme.error
            )
            else -> {
                Text("${uiState.temp}°C", fontSize = 56.sp, fontWeight = FontWeight.ExtraBold)
                Text(uiState.pty, fontSize = 20.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Text("습도 ${uiState.humidity}% · 풍속 ${uiState.windSpeed}m/s", fontSize = 16.sp)

                Spacer(modifier = Modifier.height(20.dp))
                Divider()
                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    "미세먼지(PM10): ${uiState.pm10Value}㎍/㎥ (${uiState.pm10Grade})",
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "초미세먼지(PM2.5): ${uiState.pm25Value}㎍/㎥ (${uiState.pm25Grade})",
                    fontSize = 16.sp
                )

                Spacer(modifier = Modifier.height(20.dp))
                Divider()
                Spacer(modifier = Modifier.height(16.dp))
                Text("향후 6시간 예보", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    items(uiState.hourlyList) { item ->
                        Card {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(item.time, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(item.skyText, fontSize = 14.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("${item.temp}°", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("기상청 기준: ${uiState.baseDateTime}", fontSize = 12.sp)
                if (uiState.dustTime.isNotEmpty()) {
                    Text("에어코리아 기준: ${uiState.dustTime}", fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = { fetchAll() }) {
            Text("새로고침")
        }
    }
}

// 기상청 강수형태(PTY) 코드 -> 한글 변환
fun ptyCodeToText(code: String?): String = when (code) {
    "0" -> "강수 없음 ☀️"
    "1" -> "비 🌧️"
    "2" -> "비/눈 🌨️"
    "3" -> "눈 ❄️"
    "5" -> "빗방울 🌦️"
    "6" -> "빗방울/눈날림 🌨️"
    "7" -> "눈날림 ❄️"
    else -> "정보 없음"
}