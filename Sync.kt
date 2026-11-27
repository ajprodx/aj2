package com.ajprodx.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import org.json.JSONObject
import java.net.URL
import java.util.Locale
import java.util.TimeZone

object Sync {
    fun all(c: Context) { time(); battery(c); weather(c) }

    fun time() {
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault().getOffset(now) / 60000
        Ble.send(10, "${now / 1000},$tz".toByteArray())
    }

    fun battery(c: Context) {
        val i: Intent = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        if (lvl < 0) return
        Ble.send(13, "${lvl * 100 / scale},${if (chg) 1 else 0}".toByteArray())
    }

    fun weather(c: Context) {
        try {
            val lm = c.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            var loc: Location? = null
            for (p in lm.getProviders(true)) {
                val l = lm.getLastKnownLocation(p)
                if (l != null && (loc == null || l.time > loc.time)) loc = l
            }
            if (loc == null) return
            val url = "https://api.open-meteo.com/v1/forecast?latitude=${loc.latitude}&longitude=${loc.longitude}" +
                "&current=temperature_2m&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
            val j = JSONObject(URL(url).readText())
            val t = Math.round(j.getJSONObject("current").getDouble("temperature_2m")).toInt()
            val d = j.getJSONObject("daily")
            val hi = Math.round(d.getJSONArray("temperature_2m_max").getDouble(0)).toInt()
            val lo = Math.round(d.getJSONArray("temperature_2m_min").getDouble(0)).toInt()
            var city = ""
            try {
                @Suppress("DEPRECATION")
                val a = Geocoder(c, Locale.ENGLISH).getFromLocation(loc.latitude, loc.longitude, 1)
                city = a?.firstOrNull()?.locality ?: ""
            } catch (_: Exception) {}
            city = city.filter { it.code in 32..126 }.take(12)
            Ble.send(12, "$t,$hi,$lo,0,$city".toByteArray())
        } catch (_: Exception) {}
    }
}
