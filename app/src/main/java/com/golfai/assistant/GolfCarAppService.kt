package com.golfai.assistant

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.validation.HostValidator

class GolfCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator {
        return if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }
    }

    override fun onCreateSession(sessionInfo: SessionInfo): Session = GolfCarSession()
}

class GolfCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = GolfCarHomeScreen(carContext)
}

class GolfCarHomeScreen(carContext: CarContext) : Screen(carContext) {
    private val prefs = carContext.getSharedPreferences("golf_ai", android.content.Context.MODE_PRIVATE)

    override fun onGetTemplate(): androidx.car.app.model.Template {
        val tracking = prefs.getBoolean("tracking", false)
        val km = prefs.getFloat("trip_meters", 0f) / 1000f
        val parkingLat = prefs.getString("park_lat", null)
        val parkingLon = prefs.getString("park_lon", null)
        val parkingTime = prefs.getString("park_time", "未记录")

        val items = ItemList.Builder()
            .addItem(Row.Builder()
                .setTitle(if (tracking) "行程正在记录" else "当前没有记录行程")
                .addText(if (tracking) "本次已记录 %.2f 公里".format(java.util.Locale.CHINA, km) else "点击下方开始记录")
                .build())
            .addItem(Row.Builder()
                .setTitle(if (tracking) "结束并保存行程" else "开始行程记录")
                .addText("使用手机 GPS 在后台记录里程")
                .setOnClickListener { toggleTrip(!tracking) }
                .build())
            .addItem(Row.Builder()
                .setTitle("最近停车位置")
                .addText(if (parkingLat != null && parkingLon != null) "$parkingTime · $parkingLat, $parkingLon" else "尚未保存停车位置")
                .build())
            .addItem(Row.Builder()
                .setTitle("导航回停车位置")
                .addText("调用手机已安装的地图应用")
                .setOnClickListener { navigateToParking(parkingLat, parkingLon) }
                .build())
            .addItem(Row.Builder()
                .setTitle("打开手机端 Golf AI")
                .addText("在手机上保存停车位置、查看完整行程历史")
                .setOnClickListener {
                    val launch = carContext.packageManager.getLaunchIntentForPackage(carContext.packageName)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        carContext.startActivity(launch)
                    }
                }
                .build())
            .build()

        return ListTemplate.Builder()
            .setSingleList(items)
            .setTitle("Golf AI 车载助手")
            .build()
    }

    private fun toggleTrip(start: Boolean) {
        val action = if (start) TripTrackingService.ACTION_START else TripTrackingService.ACTION_STOP
        val serviceIntent = Intent(carContext, TripTrackingService::class.java).setAction(action)
        try {
            if (start && Build.VERSION.SDK_INT >= 26) carContext.startForegroundService(serviceIntent)
            else carContext.startService(serviceIntent)
            invalidate()
        } catch (_: Exception) {
            val launch = carContext.packageManager.getLaunchIntentForPackage(carContext.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                carContext.startActivity(launch)
            }
        }
    }

    private fun navigateToParking(lat: String?, lon: String?) {
        if (lat == null || lon == null) return
        val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(Golf AI 停车位置)")
        try {
            carContext.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            val launch = carContext.packageManager.getLaunchIntentForPackage(carContext.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                carContext.startActivity(launch)
            }
        }
    }
}
