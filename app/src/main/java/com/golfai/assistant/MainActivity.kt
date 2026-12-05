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
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
    private var latestLocation: Location? = null
    private val prefs by lazy { getSharedPreferences("golf_ai", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        buildUi()
        refreshUi()
        if (!hasLocationPermission()) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 100)
        } else startParkingLocationUpdates()
    }

    override fun onResume() {
        super.onResume()
        if (::tripText.isInitialized) refreshUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 34, 36, 28)
            setBackgroundColor(0xFFF3F5F7.toInt())
        }
        fun label(value: String, size: Float, color: Int = 0xFF17212B.toInt()) =
            TextView(this).apply { text = value; textSize = size; setTextColor(color); setPadding(0, 9, 0, 9) }
        status = label("Golf AI · 本地行程管家", 18f)
        root.addView(status)
        root.addView(label("我的高尔夫", 28f))
        root.addView(label("行程记录 · 导航辅助 · 停车管理", 14f, 0xFF526170.toInt()))
        tripText = label("", 17f)
        root.addView(tripText)
        addButton(root, "开始后台记录行程") { startTrip() }
        addButton(root, "结束行程并保存") { stopTrip() }
        addButton(root, "查看行程历史") { showHistory() }
        parkingText = label("", 15f)
        root.addView(parkingText)
        addButton(root, "保存当前位置为停车位置") { saveParking() }
        addButton(root, "导航到停车位置") { navigateToParking() }
        addButton(root, "定位权限设置") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        root.addView(label("后台记录期间，通知栏会显示 Golf AI。GPS 距离会过滤低精度和异常跳点。自动识别车辆启动/结束仍在开发中。", 13f, 0xFF65717D.toInt()))
        setContentView(root)
    }

    private fun addButton(root: LinearLayout, title: String, action: () -> Unit) {
        root.addView(Button(this).apply { text = title; setOnClickListener { action() } },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun hasLocationPermission() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun startParkingLocationUpdates() {
        if (!hasLocationPermission()) return
        try {
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { latestLocation = it }
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000L, 5f, this)
            status.text = "Golf AI · GPS 已就绪"
        } catch (_: SecurityException) {
            status.text = "Golf AI · 定位权限不足"
        } catch (_: Exception) {
            status.text = "Golf AI · 请开启手机 GPS"
        }
    }

    override fun onLocationChanged(location: Location) {
        if (!location.hasAccuracy() || location.accuracy <= 50f) latestLocation = location
    }

    private fun startTrip() {
        if (!hasLocationPermission()) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 100)
            return
        }
        if (prefs.getBoolean("tracking", false)) {
            toast("行程已经在后台记录")
            refreshUi()
            return
        }
        val intent = Intent(this, TripTrackingService::class.java).setAction(TripTrackingService.ACTION_START)
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
            toast("后台行程记录已启动，请留意通知栏")
        } catch (e: Exception) {
            toast("启动失败：请检查定位权限和系统后台限制")
        }
        refreshUi()
    }

    private fun stopTrip() {
        if (!prefs.getBoolean("tracking", false)) {
            toast("当前没有正在记录的行程")
            return
        }
        startService(Intent(this, TripTrackingService::class.java).setAction(TripTrackingService.ACTION_STOP))
        refreshUi()
        tripText.postDelayed({ refreshUi() }, 500)
        toast("正在结束并保存行程")
    }

    private fun refreshUi() {
        val tracking = prefs.getBoolean("tracking", false)
        val km = prefs.getFloat("trip_meters", 0f) / 1000f
        tripText.text = if (tracking) "行程状态：后台记录中 · %.2f 公里".format(Locale.CHINA, km)
            else "行程状态：未记录"
        val lat = prefs.getString("park_lat", null)
        val lon = prefs.getString("park_lon", null)
        val time = prefs.getString("park_time", "")
        parkingText.text = if (lat != null && lon != null) "最近停车：$time\n坐标：$lat, $lon"
            else "最近停车：暂无记录"
    }

    private fun saveParking() {
        val location = latestLocation
        if (location == null) {
            toast("还没有可靠 GPS 定位，请在室外等待定位后再保存")
            return
        }
        prefs.edit().putString("park_lat", location.latitude.toString())
            .putString("park_lon", location.longitude.toString())
            .putString("park_time", formatTime(System.currentTimeMillis())).apply()
        refreshUi()
        toast("停车位置已保存在本机")
    }

    private fun navigateToParking() {
        val lat = prefs.getString("park_lat", null)
        val lon = prefs.getString("park_lon", null)
        if (lat == null || lon == null) {
            toast("请先保存停车位置")
            return
        }
        val geo = Uri.parse("geo:$lat,$lon?q=$lat,$lon(我的停车位置)")
        try { startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, geo), "选择地图导航")) }
        catch (_: Exception) { toast("手机没有可用的地图应用") }
    }

    private fun showHistory() {
        val records = prefs.getString("trips", "")?.takeIf { it.isNotBlank() } ?: "还没有保存过行程"
        android.app.AlertDialog.Builder(this).setTitle("行程历史").setMessage(records)
            .setPositiveButton("关闭", null).show()
    }

    private fun formatTime(time: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(time))
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) startParkingLocationUpdates()
        else status.text = "Golf AI · 未获得定位权限"
    }

    override fun onDestroy() {
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}
        super.onDestroy()
    }
}
