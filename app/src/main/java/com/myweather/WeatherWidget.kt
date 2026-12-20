package com.myweather

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class WeatherWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val temp = WeatherCache.getString(context, WeatherCacheKeys.TEMP) ?: "--"
        val pty = WeatherCache.getString(context, WeatherCacheKeys.PTY) ?: "강수 없음 ☀️"
        val dongName = WeatherCache.getString(context, WeatherCacheKeys.DONG_NAME) ?: "내 위치"

        val now = LocalDateTime.now()
        val isDay = now.hour in 6..17
        val dateText = now.format(DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN))
        val timeText = now.format(DateTimeFormatter.ofPattern("h:mm"))

        provideContent {
            WeatherWidgetContent(
                temp = temp,
                pty = pty,
                dongName = dongName,
                dateText = dateText,
                timeText = timeText,
                isDay = isDay
            )
        }
    }
}

@Composable
private fun WeatherWidgetContent(
    temp: String,
    pty: String,
    dongName: String,
    dateText: String,
    timeText: String,
    isDay: Boolean
) {
    val bgProvider = ImageProvider(
        if (isDay) R.drawable.widget_bg_day else R.drawable.widget_bg_night
    )
    val weatherEmoji = ptyToEmoji(pty, isDay)

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(bgProvider)
            .clickable(actionStartActivity<MainActivity>())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = GlanceModifier.fillMaxSize()
        ) {
            // 1. 상단: 왼쪽 (기온 + 실제 동네 이름) / 오른쪽 (큰 날씨 아이콘)
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = "${temp}°",
                        style = TextStyle(
                            color = ColorProvider(Color.White),
                            fontSize = 50.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = "📍 $dongName",
                        style = TextStyle(
                            color = ColorProvider(Color.White.copy(alpha = 0.92f)),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }

                Spacer(modifier = GlanceModifier.defaultWeight())

                Text(
                    text = weatherEmoji,
                    style = TextStyle(fontSize = 40.sp)
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            // 2. 하단 오른쪽 정렬: 날짜 + 큰 시간 (3:56)
            Column(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = dateText,
                    style = TextStyle(
                        color = ColorProvider(Color.White.copy(alpha = 0.95f)),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Text(
                    text = timeText,
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }
}

private fun ptyToEmoji(pty: String, isDay: Boolean): String = when {
    pty.contains("비/눈") || pty.contains("빗방울/눈") -> "🌨️"
    pty.contains("눈") -> "❄️"
    pty.contains("비") -> "🌧️"
    isDay -> "☀️"
    else -> "🌙"
}