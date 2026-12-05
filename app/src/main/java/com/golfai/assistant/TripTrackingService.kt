package com.golfai.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TripTrackingService : Service(), LocationListener {
    private lateinit var locationManager: LocationManager
    private val prefs by lazy { getSharedPreferences("golf_ai", Context.MODE_PRIVATE) }
    private var previous: Location? = null

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                finishTrip()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> beginTrip()
        }
        return START_STICKY
    }

    private fun beginTrip() {
        if (prefs.getBoolean("tracking", false)) {
            startForeground(NOTIFICATION_ID, notification("行程记录正在后台运行"))
            return
        }
        val now = System.currentTimeMillis()
        prefs.edit().putBoolean("tracking", true)
            .putLong("trip_start", now)
            .putFloat("trip_meters", 0f)
            .apply()
        startForeground(NOTIFICATION_ID, notification("Golf AI 正在后台记录行程"))
        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 3000L, 5f, this, Looper.getMainLooper()
            )
        } catch (_: SecurityException) {
            prefs.edit().putBoolean("tracking", false).apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onLocationChanged(location: Location) {
        val accuracyOk = location.hasAccuracy() && location.accuracy <= 35f
        val timeOk = System.currentTimeMillis() - location.time < 30_000L
        if (!accuracyOk || !timeOk) return
        val old = previous
        if (old != null) {
            val seconds = ((location.time - old.time).coerceAtLeast(1L)) / 1000f
            val meters = old.distanceTo(location)
            val speed = meters / seconds
            if (meters in 3f..500f && speed <= 55f) {
                val total = prefs.getFloat("trip_meters", 0f) + meters
                prefs.edit().putFloat("trip_meters", total).apply()
                updateNotification("已记录 %.2f 公里".format(Locale.CHINA, total / 1000f))
            }
        }
        previous = location
        prefs.edit().putString("last_lat", location.latitude.toString())
            .putString("last_lon", location.longitude.toString()).apply()
    }

    private fun finishTrip() {
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}
        if (!prefs.getBoolean("tracking", false)) return
        val start = prefs.getLong("trip_start", System.currentTimeMillis())
        val end = System.currentTimeMillis()
        val meters = prefs.getFloat("trip_meters", 0f)
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        val row = "${formatter.format(Date(start))} 至 ${formatter.format(Date(end))} | %.2f km".format(Locale.CHINA, meters / 1000f)
        val old = prefs.getString("trips", "") ?: ""
        prefs.edit().putString("trips", (row + "\n" + old).take(20000))
            .putBoolean("tracking", false).apply()
        previous = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "行程记录", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(message: String): Notification =
        if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("Golf AI 行程记录")
                .setContentText(message)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("Golf AI 行程记录")
                .setContentText(message)
                .setOngoing(true)
                .build()
        }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.golfai.assistant.START_TRIP"
        const val ACTION_STOP = "com.golfai.assistant.STOP_TRIP"
        private const val CHANNEL_ID = "golf_trip_tracking"
        private const val NOTIFICATION_ID = 7101
    }
}
