package com.parentcontrol.child

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class MonitorService : Service() {

    private val db = FirebaseDatabase.getInstance("https://parentcontrol-dd766-default-rtdb.firebaseio.com").reference
    private val auth = FirebaseAuth.getInstance()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotification()
        registerAndListen()
        return START_STICKY
    }

    private fun createNotification() {
        val channelId = "sync_service"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "System Sync", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Device Protection Active")
            .setContentText("Connected to Parent Dashboard")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
        startForeground(1, notification)
    }

    @SuppressLint("HardwareIds")
    private fun registerAndListen() {
        val uid = auth.currentUser?.uid ?: return
        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "device_1"
        val deviceRef = db.child("users").child(uid).child("devices").child(deviceId)

        val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
        val battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

        val info = mapOf(
            "name" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "model" to Build.MODEL,
            "battery" to battery,
            "online" to true,
            "lastSeen" to ServerValue.TIMESTAMP
        )
        deviceRef.updateChildren(info)
        sendLiveLocation(deviceRef)

        deviceRef.child("commands").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val action = snapshot.child("action").getValue(String::class.java) ?: return
                if (action.contains("LOCATION", ignoreCase = true)) {
                    sendLiveLocation(deviceRef)
                }
                val updatedBm = getSystemService(BATTERY_SERVICE) as BatteryManager
                val updatedBat = updatedBm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                deviceRef.child("data").child("battery").setValue(updatedBat)
                deviceRef.child("data").child("lastCommandHandled").setValue(action)
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    @SuppressLint("MissingPermission")
    private fun sendLiveLocation(deviceRef: DatabaseReference) {
        val fusedLocation = LocationServices.getFusedLocationProviderClient(this)
        fusedLocation.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                val locData = mapOf(
                    "lat" to loc.latitude,
                    "lng" to loc.longitude,
                    "updatedAt" to ServerValue.TIMESTAMP
                )
                deviceRef.child("data").child("location").setValue(locData)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
