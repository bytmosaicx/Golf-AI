package com.golfai.assistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), LocationListener {
    private lateinit var status: TextView
    private lateinit var tripText: TextView
    private lateinit var parkingText: TextView
    private lateinit var locationManager: LocationManager
    private var lastLocation: Location? = null
    private var tripStart: Long = 0L
    private var tripMeters = 0f
    private var tracking = false

    private val prefs by lazy { getSharedPreferences("golf_ai", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        buildUi()
        restoreParking()
        updateTripUi()
        if (hasLocationPermission()) startLocationUpdates() else requestPermissions(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 100
        )
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 42, 36, 28)
            setBackgroundColor(0xFFF3F5F7.toInt())
        }
        fun text(value: String, size: Float, color: Int = 0xFF17212B.toInt()): TextView =
            TextView(this).apply { text = value; textSize = size; setTextColor(color); setPadding(0, 10, 0, 10) }
        status = text("Golf AI · 正在检查定位权限", 18f)
        root.addView(status)
        root.addView(text("我的高尔夫", 28f))
        root.addView(text("行程记录 · 导航辅助 · 停车管理", 14f, 0xFF526170.toInt()))
        tripText = text("本次行程：尚未开始", 18f)
        root.addView(tripText)
        val start = Button(this).apply { text = "开始记录行程"; setOnClickListener { startTrip() } }
        root.addView(start, match())
        val stop = Button(this).apply { text = "结束行程并保存"; setOnClickListener { stopTrip() } }
        root.addView(stop, match())
        parkingText = text("最近停车：暂无记录", 16f)
        root.addView(parkingText)
        val park = Button(this).apply { text = "保存当前位置为停车位置"; setOnClickListener { saveParking() } }
        root.addView(park, match())
        val amap = Button(this).apply { text = "打开高德地图"; setOnClickListener { openMap("amapuri://") } }
        root.addView(amap, match())
        val baidu = Button(this).apply { text = "打开百度地图"; setOnClickListener { openMap("bdapp://") } }
        root.addView(baidu, match())
        val settings = Button(this).apply { text = "定位权限设置"; setOnClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } }
        root.addView(settings, match())
        root.addView(text("提示：首版使用手机 GPS。蓝牙连接不等于车辆正在行驶；自动行程识别和后台持续记录将在后续版本完善。", 13f, 0xFF65717D.toInt()))
        setContentView(root)
    }

    private fun match() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun hasLocationPermission(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun startLocationUpdates() {
        if (!hasLocationPermission()) return
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000L, 5f, this)
                status.text = "Golf AI · GPS 定位已启动"
            } else status.text = "Golf AI · 请开启手机 GPS"
        } catch (_: SecurityException) {
            status.text = "Golf AI · 缺少定位权限"
        }
    }

    override fun onLocationChanged(location: Location) {
        lastLocation?.let { previous ->
            if (tracking) {
                val delta = previous.distanceTo(location)
                if (delta in 0f..500f) tripMeters += delta
            }
        }
        lastLocation = location
        if (tracking) updateTripUi()
    }

    private fun startTrip() {
        if (!hasLocationPermission()) {
            Toast.makeText(this, "请先授权定位权限", Toast.LENGTH_LONG).show()
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 100)
            return
        }
        tripStart = System.currentTimeMillis()
        tripMeters = 0f
        tracking = true
        updateTripUi()
        Toast.makeText(this, "已开始手动记录行程", Toast.LENGTH_SHORT).show()
    }

    private fun stopTrip() {
        if (!tracking) {
            Toast.makeText(this, "当前没有进行中的行程", Toast.LENGTH_SHORT).show()
            return
        }
        tracking = false
        val elapsed = (System.currentTimeMillis() - tripStart) / 1000
        val record = "${formatTime(tripStart)} - ${formatTime(System.currentTimeMillis())} | ${"%.2f".format(tripMeters / 1000f)} km | ${elapsed / 60} min"
        val old = prefs.getString("trips", "") ?: ""
        prefs.edit().putString("trips", (record + "\n" + old).take(12000)).apply()
        tripText.text = "已保存：${"%.2f".format(tripMeters / 1000f)} km，${elapsed / 60} 分钟"
        Toast.makeText(this, "行程已保存在手机本地", Toast.LENGTH_SHORT).show()
    }

    private fun updateTripUi() {
        if (!tracking) return
        val seconds = (System.currentTimeMillis() - tripStart) / 1000
        tripText.text = "正在记录：${"%.2f".format(tripMeters / 1000f)} km · ${seconds / 60} 分钟"
    }

    private fun saveParking() {
        val loc = lastLocation
        if (loc == null) {
            Toast.makeText(this, "暂时没有定位，请到室外等待 GPS 定位", Toast.LENGTH_LONG).show()
            return
        }
        prefs.edit().putString("park_lat", loc.latitude.toString())
            .putString("park_lon", loc.longitude.toString())
            .putString("park_time", formatTime(System.currentTimeMillis())).apply()
        restoreParking()
    }

    private fun restoreParking() {
        val lat = prefs.getString("park_lat", null)
        val lon = prefs.getString("park_lon", null)
        val time = prefs.getString("park_time", "")
        parkingText.text = if (lat != null && lon != null) "最近停车：$time\n坐标：$lat, $lon" else "最近停车：暂无记录"
    }

    private fun openMap(uri: String) {
        val intent = if (uri == "amapuri://") Intent(Intent.ACTION_VIEW, Uri.parse("androidamap://"))
        else Intent(Intent.ACTION_VIEW, Uri.parse("bdapp://map/"))
        try { startActivity(intent) }
        catch (_: Exception) { Toast.makeText(this, "未检测到对应地图，请先安装高德或百度地图", Toast.LENGTH_LONG).show() }
    }

    private fun formatTime(time: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(time))

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) startLocationUpdates()
        else status.text = "Golf AI · 未获得定位权限，行程定位功能不可用"
    }

    override fun onDestroy() {
        super.onDestroy()
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}
    }
}
