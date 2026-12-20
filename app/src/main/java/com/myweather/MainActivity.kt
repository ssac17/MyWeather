package com.myweather

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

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
    // remember + mutableStateOf: 값이 바뀌면 화면(UI)이 자동으로 다시 그려지는 상태 변수
    var weather by remember { mutableStateOf<WeatherResponse?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // 버튼 클릭 같은 이벤트 안에서 비동기(코루틴) API 호출을 실행하기 위한 스코프
    val scope = rememberCoroutineScope()

    fun fetchWeather() {
        isLoading = true
        errorMessage = null
        scope.launch {
            try {
                // WeatherApi.kt에서 만든 싱글톤 클라이언트로 API 호출
                weather = WeatherClient.api.getForecast()
            } catch (e: Exception) {
                errorMessage = "불러오기 실패: ${e.message}"
            } finally {
                isLoading = false
            }
        }
    }

    // 앱 화면이 처음 뜰 때 딱 한 번 자동으로 날씨 불러오기
    LaunchedEffect(Unit) {
        fetchWeather()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("중화동 날씨", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))

        when {
            isLoading -> CircularProgressIndicator() // 로딩 중 스피너
            errorMessage != null -> Text(errorMessage ?: "", color = MaterialTheme.colorScheme.error)
            weather != null -> {
                val cur = weather!!.current
                Text("${cur.temperature}°C", fontSize = 56.sp, fontWeight = FontWeight.ExtraBold)
                Text(weatherCodeToText(cur.weatherCode), fontSize = 20.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Text("체감 ${cur.apparentTemp}°C · 습도 ${cur.humidity}%", fontSize = 16.sp)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = { fetchWeather() }) {
            Text("새로고침")
        }
    }
}