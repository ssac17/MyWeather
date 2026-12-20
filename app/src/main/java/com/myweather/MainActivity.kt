package com.myweather

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

// 화면에 뿌려줄 정리된 상태 데이터
data class WeatherUiState(
    val dongName: String = "내 위치",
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
    val hourlyList: List<HourlyForecast> = emptyList(),
    val dailyList: List<DailyForecast> = emptyList()
)

// 그래프용 시간별 예보 (강수확률 + 습도 + 날짜 바뀜 구분)
data class GraphHourlyItem(
    val timeLabel: String,        // "14시" 또는 "21일(월)\n00시"
    val temp: Int,                // 기온(숫자)
    val skyText: String,          // "맑음 ☀️"
    val pop: String,              // 강수확률 ("20%")
    val humidity: String,         // 습도 ("55%")
    val isNewDay: Boolean = false // 날짜 바뀜 여부
)

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // 백그라운드 1시간 주기 날씨 갱신 예약
        scheduleWeatherWorker()

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WeatherScreen()
                }
            }
        }
    }

    private fun scheduleWeatherWorker() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workRequest = PeriodicWorkRequestBuilder<WeatherWorker>(1, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "MyWeatherSync",
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherScreen() {
    var uiState by remember { mutableStateOf(WeatherUiState()) }
    var graphHourlyList by remember { mutableStateOf<List<GraphHourlyItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var currentHour by remember { mutableStateOf(LocalTime.now().hour) }

    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val context = LocalContext.current

    fun fetchAll(fromRefresh: Boolean = false) {
        if (fromRefresh) {
            isRefreshing = true
        } else {
            isLoading = true
        }
        errorMessage = null
        currentHour = LocalTime.now().hour
        scope.launch {
            try {
                // 0. GPS 현재 위치 획득 (유효 격자 범위 밖이거나 실패하면 캐시 -> 기본값 61/128)
                val cachedDong = WeatherCache.getString(context, WeatherCacheKeys.DONG_NAME)
                if (!cachedDong.isNullOrBlank()) {
                    uiState = uiState.copy(dongName = cachedDong)
                }

                val hasFine = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val hasCoarse = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                val currentLoc = if (hasFine || hasCoarse) {
                    try {
                        LocationHelper.getCurrentLocation(context)
                    } catch (e: Exception) {
                        null
                    }
                } else {
                    null
                }

                val isValidGrid = currentLoc != null &&
                        currentLoc.nx in 1..149 &&
                        currentLoc.ny in 1..253

                if (isValidGrid && currentLoc != null) {
                    WeatherCache.saveLocation(
                        context = context,
                        nx = currentLoc.nx,
                        ny = currentLoc.ny,
                        dongName = currentLoc.dongName
                    )
                }

                val nx = if (isValidGrid) {
                    currentLoc!!.nx
                } else {
                    WeatherCache.getString(context, WeatherCacheKeys.NX)
                        ?.toIntOrNull()
                        ?.takeIf { it in 1..149 }
                        ?: 61
                }
                val ny = if (isValidGrid) {
                    currentLoc!!.ny
                } else {
                    WeatherCache.getString(context, WeatherCacheKeys.NY)
                        ?.toIntOrNull()
                        ?.takeIf { it in 1..253 }
                        ?: 128
                }
                val dongName = if (isValidGrid) {
                    currentLoc!!.dongName
                } else {
                    cachedDong ?: "서울 중랑구"
                }

                val (baseDate, baseTime) = getKmaBaseDateTime()
                val (vilageDate, vilageTime) = getVilageBaseDateTime()
                val tmFc = getMidTmFc()
                val fmt = DateTimeFormatter.ofPattern("yyyyMMdd")
                val today = LocalDate.now()

                // 중기예보 캐시 슬롯 체크 (06:15 / 18:15 버퍼 기준)
                val midRegIdTa = "11B10101"
                val midRegIdLand = "11B00000"
                val expectedTmFc = expectedMidTmFc()
                val cachedMid = WeatherCache.getMidForecast(context)

                val candidateTmFcs = listOf(
                    expectedTmFc,
                    tmFc,
                    "${today.format(fmt)}1800",
                    "${today.format(fmt)}0600",
                    "${today.minusDays(1).format(fmt)}1800",
                    "${today.minusDays(1).format(fmt)}0600"
                ).distinct()

                val (kmaRes, vilageRes, airRes, midDailyList) = coroutineScope {
                    val kmaDeferred = async {
                        KmaWeatherClient.api.getUltraSrtNcst(
                            baseDate = baseDate,
                            baseTime = baseTime,
                            nx = nx,
                            ny = ny
                        )
                    }
                    val vilageDeferred = async {
                        KmaWeatherClient.api.getVilageFcst(
                            baseDate = vilageDate,
                            baseTime = vilageTime,
                            nx = nx,
                            ny = ny
                        )
                    }
                    val airDeferred = async {
                        runCatching { AirKoreaClient.api.getAirQuality() }.getOrNull()
                    }
                    val midDeferred = async {
                        if (isMidCacheValid(cachedMid, expectedTmFc, midRegIdLand)) {
                            android.util.Log.d("MyWeather", "중기예보 캐시 히트 (tmFc=$expectedTmFc)")
                            return@async cachedMid!!.dailyList
                        }

                        try {
                            val results = candidateTmFcs.map { cand ->
                                async {
                                    val taDef = async {
                                        KmaWeatherClient.api.getMidTa(
                                            regId = midRegIdTa,
                                            tmFc = cand
                                        )
                                    }
                                    val landDef = async {
                                        KmaWeatherClient.api.getMidLandFcst(
                                            regId = midRegIdLand,
                                            tmFc = cand
                                        )
                                    }
                                    Triple(cand, taDef.await(), landDef.await())
                                }
                            }.map { it.await() }

                            results.forEach { (cand, ta, land) ->
                                android.util.Log.d(
                                    "MyWeather",
                                    "mid cand=$cand ta=${ta.response.header.resultCode}:${ta.response.header.resultMsg} " +
                                            "land=${land.response.header.resultCode}:${land.response.header.resultMsg}"
                                )
                            }

                            val best = results.firstOrNull { (_, ta, land) ->
                                ta.response.header.resultCode == "00" &&
                                        land.response.header.resultCode == "00"
                            }

                            val taItem = best?.second?.response?.body?.items?.item?.firstOrNull()
                            val landItem = best?.third?.response?.body?.items?.item?.firstOrNull()

                            if (best != null && taItem != null && landItem != null) {
                                val parsed = (4..10).mapNotNull { dayOffset ->
                                    val rawMin = taItem["taMin$dayOffset"]?.toString()?.toDoubleOrNull()?.toInt()
                                    val rawMax = taItem["taMax$dayOffset"]?.toString()?.toDoubleOrNull()?.toInt()
                                    if (rawMin == null && rawMax == null) return@mapNotNull null

                                    val date = today.plusDays(dayOffset.toLong())
                                    val dayOfWeek = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)

                                    val rnAm = landItem["rnSt${dayOffset}Am"]?.toString()?.toDoubleOrNull()?.toInt() ?: 0
                                    val rnPm = landItem["rnSt${dayOffset}Pm"]?.toString()?.toDoubleOrNull()?.toInt() ?: 0
                                    val maxPop = maxOf(rnAm, rnPm)

                                    val rawWf = landItem["wf${dayOffset}Pm"]?.toString()
                                        ?: landItem["wf${dayOffset}Am"]?.toString()
                                        ?: landItem["wf$dayOffset"]?.toString()
                                        ?: "정보 없음"

                                    DailyForecast(
                                        dateLabel = "${date.dayOfMonth}일($dayOfWeek)",
                                        minTemp = rawMin?.toString() ?: "--",
                                        maxTemp = rawMax?.toString() ?: "--",
                                        skyText = midWfToTextWithEmoji(rawWf),
                                        pop = "${maxPop}%",
                                        humidity = ""
                                    )
                                }.take(7)

                                if (parsed.isNotEmpty()) {
                                    android.util.Log.d(
                                        "MyWeather",
                                        "중기예보 병렬 성공 & 캐시 저장 (tmFc=${best.first})"
                                    )
                                    WeatherCache.saveMidForecast(
                                        context = context,
                                        tmFc = best.first,
                                        regId = midRegIdLand,
                                        dailyList = parsed
                                    )
                                    parsed
                                } else {
                                    cachedMid?.dailyList.orEmpty()
                                }
                            } else {
                                android.util.Log.e(
                                    "MyWeather",
                                    "중기예보 후보 tmFc 모두 NO_DATA: $candidateTmFcs"
                                )
                                cachedMid?.dailyList.orEmpty()
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("MyWeather", "중기예보 파싱/호출 실패", e)
                            cachedMid?.dailyList.orEmpty()
                        }
                    }

                    Quadruple(
                        kmaDeferred.await(),
                        vilageDeferred.await(),
                        airDeferred.await(),
                        midDeferred.await()
                    )
                }

                if (kmaRes.response.header.resultCode != "00") {
                    throw Exception("기상청 실황 에러: ${kmaRes.response.header.resultMsg}")
                }
                if (vilageRes.response.header.resultCode != "00") {
                    throw Exception("기상청 단기예보 에러: ${vilageRes.response.header.resultMsg}")
                }

                // 1. 초단기실황 (현재 날씨)
                val items = kmaRes.response.body?.items?.item.orEmpty()
                val map = items.associate { it.category to it.obsrValue }

                // 2. 향후 2일(48시간) 그래프 - 단기예보 전용
                val vilageItems = vilageRes.response.body?.items?.item.orEmpty()
                val graphList = vilageItems
                    .groupBy { it.fcstDate + it.fcstTime }
                    .toSortedMap()
                    .entries
                    .take(48)
                    .mapNotNull { (dateTimeKey, group) ->
                        val catMap = group.associate { it.category to it.fcstValue }
                        val tempVal = catMap["TMP"]?.toIntOrNull() ?: return@mapNotNull null
                        val datePart = dateTimeKey.substring(0, 8)
                        val hour = dateTimeKey.substring(8, 10)
                        val day = dateTimeKey.substring(6, 8)
                        val isNewDay = (hour == "00")
                        val label = if (isNewDay) {
                            val localDate = LocalDate.parse(datePart, fmt)
                            val dayOfWeek = localDate.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)
                            "${day}일($dayOfWeek)\n00시"
                        } else {
                            "${hour}시"
                        }
                        GraphHourlyItem(
                            timeLabel = label,
                            temp = tempVal,
                            skyText = skyAndPtyToText(catMap["SKY"], catMap["PTY"]),
                            pop = "${catMap["POP"] ?: "0"}%",
                            humidity = "${catMap["REH"] ?: "--"}%",
                            isNewDay = isNewDay
                        )
                    }

                // 3. 에어코리아 (수치 기준 등급 계산으로 통일)
                val dust = airRes?.response?.body?.items?.firstOrNull()

                val roundedTemp = map["T1H"]?.toDoubleOrNull()?.roundToInt()?.toString() ?: "--"
                val humidity = map["REH"] ?: "--"
                val windSpeed = map["WSD"] ?: "--"
                val pty = ptyCodeToText(map["PTY"])
                val pm10Value = dust?.pm10Value ?: "--"
                val pm10Grade = pm10ValueToGrade(dust?.pm10Value)
                val pm25Value = dust?.pm25Value ?: "--"
                val pm25Grade = pm25ValueToGrade(dust?.pm25Value)
                val dustTime = dust?.dataTime ?: ""

                graphHourlyList = graphList
                uiState = WeatherUiState(
                    dongName = dongName,
                    temp = roundedTemp,
                    humidity = humidity,
                    windSpeed = windSpeed,
                    pty = pty,
                    pm10Value = pm10Value,
                    pm10Grade = pm10Grade,
                    pm25Value = pm25Value,
                    pm25Grade = pm25Grade,
                    baseDateTime = "$baseDate $baseTime",
                    dustTime = dustTime,
                    dailyList = midDailyList
                )

                // DataStore 저장 + 홈 화면 위젯 갱신 (실패해도 화면 날씨 유지)
                WeatherCache.saveNcst(
                    context = context,
                    ncstKey = "$baseDate $baseTime ($nx,$ny)",
                    temp = roundedTemp,
                    humidity = humidity,
                    windSpeed = windSpeed,
                    pty = pty
                )
                if (dust != null) {
                    WeatherCache.saveAir(
                        context = context,
                        airKey = getAirKoreaBaseKey(),
                        pm10Value = pm10Value,
                        pm10Grade = pm10Grade,
                        pm25Value = pm25Value,
                        pm25Grade = pm25Grade,
                        dustTime = dustTime
                    )
                }
                runCatching {
                    WeatherWidget().updateAll(context)
                }.onFailure { e ->
                    android.util.Log.e("MyWeather", "위젯 갱신 실패", e)
                }
            } catch (e: Exception) {
                errorMessage = "불러오기 실패: ${e.message}"
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    // 1) 알림 권한 요청 런처 (위치 권한 끝난 뒤에 실행)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // 허용/거부 여부와 무관하게 날씨는 이미 불러오는 중
    }

    // 2) 위치 권한 요청 런처
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        fetchAll(fromRefresh = false)

        // 위치 팝업이 닫힌 뒤에 알림 권한이 아직 없으면 이어서 요청
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasNotif) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (hasFine || hasCoarse) {
            fetchAll(fromRefresh = false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val hasNotif = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasNotif) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    val backgroundBrush = getDynamicBackgroundBrush(currentHour)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { fetchAll(fromRefresh = true) },
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "📍 ${uiState.dongName}",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(20.dp))

                when {
                    isLoading && uiState.temp == "--" -> {
                        Spacer(modifier = Modifier.height(140.dp))
                        CircularProgressIndicator(color = Color.White)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("날씨 정보를 불러오는 중...", color = Color.White.copy(alpha = 0.8f))
                    }

                    errorMessage != null -> {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = errorMessage ?: "",
                                    color = Color(0xFFFFD1D1),
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }

                    else -> {
                        // 1. 메인 기온
                        Text(
                            text = "${uiState.temp}°",
                            fontSize = 86.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            lineHeight = 90.sp
                        )
                        Text(
                            text = uiState.pty,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.95f)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "💧 습도 ${uiState.humidity}%",
                                fontSize = 14.sp,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                            Text(
                                text = "💨 풍속 ${uiState.windSpeed}m/s",
                                fontSize = 14.sp,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // 2. 향후 2일(48시간) 기온 그래프 (단기예보)
                        if (graphHourlyList.isNotEmpty()) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(vertical = 16.dp)) {
                                    Text(
                                        text = "향후 2일 시간별 예보",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    HourlyTempGraph(items = graphHourlyList)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // 3. 통합 미세먼지 가로 막대 그래프 카드
                        CombinedDustBarCard(
                            pm10Value = uiState.pm10Value,
                            pm10Grade = uiState.pm10Grade,
                            pm25Value = uiState.pm25Value,
                            pm25Grade = uiState.pm25Grade
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // 4. 주간 예보 (7일 - 중기예보 전용, NO_DATA 폴백 표시)
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "중기 예보 (7일)",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                if (uiState.dailyList.isNotEmpty()) {
                                    uiState.dailyList.forEachIndexed { index, daily ->
                                        DailyForecastRow(daily)
                                        if (index < uiState.dailyList.lastIndex) {
                                            HorizontalDivider(
                                                color = Color.White.copy(alpha = 0.15f),
                                                modifier = Modifier.padding(vertical = 8.dp)
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "기상청 중기예보 서버 응답 없음 (NO_DATA)",
                                        fontSize = 13.sp,
                                        color = Color.White.copy(alpha = 0.75f)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // 5. 기준 시각 안내
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "기상청 기준: ${formatKmaDateTime(uiState.baseDateTime)}",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                            if (uiState.dustTime.isNotEmpty()) {
                                Text(
                                    text = "에어코리아 기준: ${uiState.dustTime}",
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = { fetchAll(fromRefresh = true) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.25f),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(50.dp),
                    modifier = Modifier.height(46.dp)
                ) {
                    Text(
                        text = "🔄 새로고침",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }
            }
        }
    }
}

// 미세먼지(위) + 초미세먼지(아래) 가로 막대 그래프 통합 카드
@Composable
fun CombinedDustBarCard(
    pm10Value: String,
    pm10Grade: String,
    pm25Value: String,
    pm25Grade: String
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "대기질 현황",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(14.dp))
            DustBarRow(
                title = "미세먼지 (PM10)",
                value = pm10Value,
                grade = pm10Grade,
                maxScale = 150f
            )
            Spacer(modifier = Modifier.height(14.dp))
            DustBarRow(
                title = "초미세먼지 (PM2.5)",
                value = pm25Value,
                grade = pm25Grade,
                maxScale = 75f
            )
        }
    }
}

@Composable
fun DustBarRow(
    title: String,
    value: String,
    grade: String,
    maxScale: Float
) {
    val numeric = value.toFloatOrNull() ?: 0f
    val progress = (numeric / maxScale).coerceIn(0f, 1f)
    val barColor = dustGradeColor(grade)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.9f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "$value ㎍/㎥",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(barColor)
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = grade,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(50.dp))
                .background(Color.White.copy(alpha = 0.2f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50.dp))
                    .background(barColor)
            )
        }
    }
}

@Composable
fun HourlyTempGraph(items: List<GraphHourlyItem>) {
    val itemWidth = 60.dp
    val graphHeight = 76.dp
    val hScroll = rememberScrollState()

    val minTemp = items.minOf { it.temp }
    val maxTemp = items.maxOf { it.temp }
    val tempRange = (maxTemp - minTemp).coerceAtLeast(1)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(hScroll)
            .padding(horizontal = 8.dp)
    ) {
        Column {
            // 1. 기온 숫자 (그래프 위)
            Row {
                items.forEach { item ->
                    Box(
                        modifier = Modifier.width(itemWidth),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${item.temp}°",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // 2. 꺾은선 그래프 + 날짜 바뀜 세로 점선
            Canvas(
                modifier = Modifier
                    .width(itemWidth * items.size)
                    .height(graphHeight)
            ) {
                val stepX = itemWidth.toPx()
                val topPad = 14.dp.toPx()
                val bottomPad = 14.dp.toPx()
                val usableHeight = size.height - topPad - bottomPad

                val points = items.mapIndexed { index, item ->
                    val x = stepX * index + stepX / 2f
                    val ratio = (item.temp - minTemp).toFloat() / tempRange.toFloat()
                    val y = size.height - bottomPad - (ratio * usableHeight)
                    Offset(x, y)
                }

                items.forEachIndexed { index, item ->
                    if (item.isNewDay && index > 0) {
                        val dividerX = stepX * index
                        drawLine(
                            color = Color.White.copy(alpha = 0.45f),
                            start = Offset(dividerX, 0f),
                            end = Offset(dividerX, size.height),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(8f, 6f), 0f
                            )
                        )
                    }
                }

                if (points.size >= 2) {
                    val fillPath = Path().apply {
                        moveTo(points.first().x, size.height)
                        points.forEach { lineTo(it.x, it.y) }
                        lineTo(points.last().x, size.height)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.25f),
                                Color.Transparent
                            )
                        )
                    )
                }

                val linePath = Path().apply {
                    points.forEachIndexed { index, pt ->
                        if (index == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                    }
                }
                drawPath(
                    path = linePath,
                    color = Color.White.copy(alpha = 0.9f),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )

                points.forEach { pt ->
                    drawCircle(
                        color = Color.White,
                        radius = 4.dp.toPx(),
                        center = pt
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 3. 날씨 아이콘 / 강수확률(☔) / 습도(💧) / 시각(요일 포함)
            Row {
                items.forEach { item ->
                    Column(
                        modifier = Modifier.width(itemWidth),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = item.skyText.substringAfterLast(" "),
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "☔${item.pop}",
                            fontSize = 10.sp,
                            color = Color(0xFF90CAF9)
                        )
                        Text(
                            text = "💧${item.humidity}",
                            fontSize = 10.sp,
                            color = Color(0xFFB3E5FC)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = item.timeLabel,
                            fontSize = 11.sp,
                            fontWeight = if (item.isNewDay) FontWeight.Bold else FontWeight.Normal,
                            color = if (item.isNewDay) Color(0xFFFFE082) else Color.White.copy(alpha = 0.8f),
                            textAlign = TextAlign.Center,
                            lineHeight = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.16f)),
        content = content
    )
}

// 주간 예보 한 줄 - 습도 제외, 강수확률만 표시
@Composable
fun DailyForecastRow(daily: DailyForecast) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = daily.dateLabel,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.width(64.dp)
        )
        Text(
            text = "☔ ${daily.pop}",
            fontSize = 13.sp,
            color = Color(0xFFB3E5FC),
            modifier = Modifier.width(58.dp)
        )
        Text(
            text = daily.skyText,
            fontSize = 14.sp,
            color = Color.White,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${daily.minTemp}° / ${daily.maxTemp}°",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

fun getDynamicBackgroundBrush(hour: Int): Brush {
    val colors = when (hour) {
        in 5..7 -> listOf(
            Color(0xFF2C3E50),
            Color(0xFF4CA1AF),
            Color(0xFFC4717A)
        )
        in 8..16 -> listOf(
            Color(0xFF1E3C72),
            Color(0xFF2A5298),
            Color(0xFF4F81BD)
        )
        in 17..18 -> listOf(
            Color(0xFF2B2D42),
            Color(0xFF8D5B4C),
            Color(0xFFE07A5F)
        )
        else -> listOf(
            Color(0xFF0B1021),
            Color(0xFF16213E),
            Color(0xFF1A2A4A)
        )
    }
    return Brush.verticalGradient(colors = colors)
}

fun dustGradeColor(grade: String): Color = when (grade) {
    "좋음" -> Color(0xFF3B82F6)
    "보통" -> Color(0xFF22C55E)
    "나쁨" -> Color(0xFFF97316)
    "매우나쁨" -> Color(0xFFEF4444)
    else -> Color(0xFF6B7280)
}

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

// 중기예보 날씨 텍스트에 이모지 매핑
fun midWfToTextWithEmoji(wf: String): String = when {
    wf.contains("비/눈") || wf.contains("눈/비") -> "$wf 🌨️"
    wf.contains("눈") -> "$wf ❄️"
    wf.contains("비") || wf.contains("소나기") -> "$wf 🌧️"
    wf.contains("흐림") || wf.contains("흐리고") -> "$wf ☁️"
    wf.contains("구름많음") || wf.contains("구름많고") -> "$wf ⛅"
    wf.contains("맑음") -> "$wf ☀️"
    else -> wf
}

// "20261220 1500" -> "2026-12-20 15:00" 통일 포맷
fun formatKmaDateTime(raw: String): String {
    val parts = raw.trim().split(" ")
    if (parts.size != 2 || parts[0].length != 8 || parts[1].length != 4) return raw
    val d = parts[0]
    val t = parts[1]
    return "${d.substring(0, 4)}-${d.substring(4, 6)}-${d.substring(6, 8)} ${t.substring(0, 2)}:${t.substring(2, 4)}"
}