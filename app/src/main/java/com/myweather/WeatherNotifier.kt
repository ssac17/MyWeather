package com.myweather

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

object WeatherNotifier {
    private const val CHANNEL_ID = "dust_alert_channel"
    const val NOTIF_ID_DUST = 1001
    const val NOTIF_ID_RAIN = 1002

    fun sendDustAlert(
        context: Context,
        title: String,
        message: String,
        notifId: Int = NOTIF_ID_DUST
    ) {
        // Android 13+ 알림 권한 체크
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // 알림 채널 생성
        val channel = NotificationChannel(
            CHANNEL_ID,
            "날씨 및 대기질 알림",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "미세먼지 등급 변화 및 비/눈 시작·종료를 알립니다."
        }
        manager.createNotificationChannel(channel)

        // 알림 탭하면 앱 열기
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify(notifId, notification)
    }
}