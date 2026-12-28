package com.migal.tv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class WeatherLine(val text: String, val kind: String, val night: Boolean)

object WeatherClient {
    fun load(city: String, key: String, forecast: Boolean): List<WeatherLine> {
        if (city.isBlank() || key.isBlank()) return emptyList()
        val query = URLEncoder.encode(city.trim(), "UTF-8")
        val path = if (forecast) "forecast" else "weather"
        val url = "https://api.openweathermap.org/data/2.5/$path?q=$query&units=imperial&appid=$key"
        val body = http(url) ?: return emptyList()
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val code = json.opt("cod")?.toString().orEmpty()
        if (code.isNotEmpty() && code != "200") return emptyList()
        return if (forecast) forecastLines(json) else currentLine(json)
    }

    private fun currentLine(json: JSONObject): List<WeatherLine> {
        val temp = json.optJSONObject("main")?.optDouble("temp") ?: return emptyList()
        val weather = json.optJSONArray("weather")?.optJSONObject(0) ?: return emptyList()
        val icon = weather.optString("icon")
        return listOf(WeatherLine("${temp.roundToInt()}°", kindOf(icon, weather.optString("main")), icon.endsWith("n")))
    }

    private fun forecastLines(json: JSONObject): List<WeatherLine> {
        val list = json.optJSONArray("list") ?: return emptyList()
        val days = LinkedHashMap<String, MutableList<JSONObject>>()
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val labelFormat = SimpleDateFormat("EEE", Locale.US)
        for (index in 0 until list.length()) {
            val item = list.optJSONObject(index) ?: continue
            val whenMs = item.optLong("dt") * 1000L
            if (whenMs <= 0L) continue
            val key = dayFormat.format(Date(whenMs))
            days.getOrPut(key) { ArrayList() }.add(item)
        }
        val lines = ArrayList<WeatherLine>()
        for ((_, items) in days) {
            if (lines.size == 3) break
            val sample = items.minByOrNull { hourDistance(it) } ?: items.first()
            val high = items.maxOf { it.optJSONObject("main")?.optDouble("temp") ?: Double.NaN }
            if (high.isNaN()) continue
            val whenMs = sample.optLong("dt") * 1000L
            val weather = sample.optJSONArray("weather")?.optJSONObject(0)
            val icon = weather?.optString("icon").orEmpty()
            lines.add(
                WeatherLine(
                    "${labelFormat.format(Date(whenMs))} ${high.roundToInt()}°",
                    kindOf(icon, weather?.optString("main").orEmpty()),
                    icon.endsWith("n"),
                ),
            )
        }
        return lines
    }

    private fun hourDistance(item: JSONObject): Int {
        val text = item.optString("dt_txt")
        val hour = text.substringAfter(" ", "").take(2).toIntOrNull() ?: 12
        return kotlin.math.abs(hour - 15)
    }

    private fun kindOf(icon: String, main: String): String {
        return when (icon.take(2)) {
            "01" -> "clear"
            "02", "03", "04" -> "clouds"
            "09", "10" -> "rain"
            "11" -> "storm"
            "13" -> "snow"
            "50" -> "mist"
            else -> when (main.lowercase(Locale.US)) {
                "thunderstorm" -> "storm"
                "drizzle", "rain" -> "rain"
                "snow" -> "snow"
                "clear" -> "clear"
                "clouds" -> "clouds"
                else -> "mist"
            }
        }
    }

    private fun http(url: String): String? {
        return runCatching {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.setRequestProperty("Accept", "application/json")
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            stream?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
    }
}

class WeatherIconView(context: Context) : View(context) {
    var kind: String = "clear"
    var night: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#F5F5F5")
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        paint.strokeWidth = width * 0.06f
        when (kind) {
            "clouds" -> cloud(canvas)
            "rain" -> {
                cloud(canvas)
                drop(canvas, 0.34f)
                drop(canvas, 0.52f)
                drop(canvas, 0.70f)
            }
            "storm" -> {
                cloud(canvas)
                bolt(canvas)
            }
            "snow" -> snow(canvas)
            "mist" -> mist(canvas)
            else -> if (night) moon(canvas) else sun(canvas)
        }
    }

    private fun sun(canvas: Canvas) {
        val c = width / 2f
        val radius = width * 0.22f
        canvas.drawCircle(c, c, radius, paint)
        for (index in 0 until 8) {
            val angle = Math.toRadians((index * 45).toDouble())
            val near = radius + width * 0.08f
            val far = radius + width * 0.20f
            canvas.drawLine(
                c + (kotlin.math.cos(angle) * near).toFloat(),
                c + (kotlin.math.sin(angle) * near).toFloat(),
                c + (kotlin.math.cos(angle) * far).toFloat(),
                c + (kotlin.math.sin(angle) * far).toFloat(),
                paint,
            )
        }
    }

    private fun moon(canvas: Canvas) {
        canvas.drawArc(width * 0.22f, width * 0.16f, width * 0.78f, width * 0.84f, 300f, 240f, false, paint)
        canvas.drawArc(width * 0.40f, width * 0.24f, width * 0.86f, width * 0.76f, 100f, 160f, false, paint)
    }

    private fun cloud(canvas: Canvas) {
        canvas.drawCircle(width * 0.38f, height * 0.46f, width * 0.14f, paint)
        canvas.drawCircle(width * 0.58f, height * 0.40f, width * 0.18f, paint)
        canvas.drawRoundRect(width * 0.22f, height * 0.46f, width * 0.80f, height * 0.66f, width * 0.08f, width * 0.08f, paint)
    }

    private fun drop(canvas: Canvas, x: Float) {
        canvas.drawLine(width * x, height * 0.74f, width * x, height * 0.88f, paint)
    }

    private fun bolt(canvas: Canvas) {
        canvas.drawLine(width * 0.56f, height * 0.62f, width * 0.42f, height * 0.78f, paint)
        canvas.drawLine(width * 0.42f, height * 0.78f, width * 0.54f, height * 0.78f, paint)
        canvas.drawLine(width * 0.54f, height * 0.78f, width * 0.40f, height * 0.96f, paint)
    }

    private fun snow(canvas: Canvas) {
        val c = width / 2f
        canvas.drawLine(c, height * 0.16f, c, height * 0.84f, paint)
        canvas.drawLine(width * 0.18f, height * 0.34f, width * 0.82f, height * 0.66f, paint)
        canvas.drawLine(width * 0.18f, height * 0.66f, width * 0.82f, height * 0.34f, paint)
    }

    private fun mist(canvas: Canvas) {
        canvas.drawLine(width * 0.16f, height * 0.32f, width * 0.84f, height * 0.32f, paint)
        canvas.drawLine(width * 0.24f, height * 0.50f, width * 0.76f, height * 0.50f, paint)
        canvas.drawLine(width * 0.16f, height * 0.68f, width * 0.84f, height * 0.68f, paint)
    }
}
