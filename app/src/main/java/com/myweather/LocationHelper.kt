package com.myweather

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.os.Build
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.*

data class UserLocation(
    val lat: Double,
    val lon: Double,
    val nx: Int,
    val ny: Int,
    val dongName: String // 예: "중화동", "상봉동"
)

object LocationHelper {

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): UserLocation? {
        val client = LocationServices.getFusedLocationProviderClient(context)

        // 1. 최근 캐시된 위치 먼저 시도 (가장 빠름)
        val lastLoc = suspendCancellableCoroutine { cont ->
            client.lastLocation
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        }

        // 2. 캐시된 위치가 없으면 현재 위치 새로 요청
        val location = lastLoc ?: suspendCancellableCoroutine { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }

            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        } ?: return null

        val lat = location.latitude
        val lon = location.longitude
        val (nx, ny) = convertLatLonToGrid(lat, lon)
        val dongName = getDongName(context, lat, lon)

        return UserLocation(
            lat = lat,
            lon = lon,
            nx = nx,
            ny = ny,
            dongName = dongName
        )
    }

    // 위경도 -> 동네 이름 추출 ("상봉동", "중화동" 등)
    // 위경도 -> 동네 이름 추출 ("상봉동", "중화동" 등) / 3초 타임아웃 적용
    private suspend fun getDongName(context: Context, lat: Double, lon: Double): String =
        withContext(Dispatchers.IO) {
            try {
                val result = withTimeoutOrNull(3000L) {
                    val geocoder = Geocoder(context, Locale.KOREAN)
                    val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        suspendCancellableCoroutine { cont ->
                            geocoder.getFromLocation(lat, lon, 1) { addresses ->
                                cont.resume(addresses.firstOrNull())
                            }
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
                    }

                    address?.subLocality
                        ?: address?.thoroughfare
                        ?: address?.locality
                }
                result ?: "내 위치"
            } catch (e: Exception) {
                "내 위치"
            }
        }

    // 기상청 공식 LCC DFS 좌표 변환 (위도/경도 -> 격자 nx, ny)
    fun convertLatLonToGrid(lat: Double, lon: Double): Pair<Int, Int> {
        val RE = 6371.00877     // 지구 반경 (km)
        val GRID = 5.0          // 격자 간격 (km)
        val SLAT1 = 30.0        // 투영 위도1 (degree)
        val SLAT2 = 60.0        // 투영 위도2 (degree)
        val OLON = 126.0        // 기준점 경도 (degree)
        val OLAT = 38.0         // 기준점 위도 (degree)
        val XO = 43.0           // 기준점 X좌표 (GRID)
        val YO = 136.0          // 기준점 Y좌표 (GRID)

        val DEGRAD = PI / 180.0
        val re = RE / GRID
        val slat1 = SLAT1 * DEGRAD
        val slat2 = SLAT2 * DEGRAD
        val olon = OLON * DEGRAD
        val olat = OLAT * DEGRAD

        var sn = tan(PI * 0.25 + slat2 * 0.5) / tan(PI * 0.25 + slat1 * 0.5)
        sn = ln(cos(slat1) / cos(slat2)) / ln(sn)
        var sf = tan(PI * 0.25 + slat1 * 0.5)
        sf = sf.pow(sn) * cos(slat1) / sn
        var ro = tan(PI * 0.25 + olat * 0.5)
        ro = re * sf / ro.pow(sn)

        var ra = tan(PI * 0.25 + lat * DEGRAD * 0.5)
        ra = re * sf / ra.pow(sn)
        var theta = lon * DEGRAD - olon
        if (theta > PI) theta -= 2.0 * PI
        if (theta < -PI) theta += 2.0 * PI
        theta *= sn

        val nx = floor(ra * sin(theta) + XO + 0.5).toInt()
        val ny = floor(ro - ra * cos(theta) + YO + 0.5).toInt()
        return Pair(nx, ny)
    }
}