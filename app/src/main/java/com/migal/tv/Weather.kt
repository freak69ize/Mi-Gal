package com.migal.tv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import android.view.View
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

data class WeatherLine(val text: String, val kind: String, val night: Boolean)

private const val WEATHER_TAG = "MiGalWeather"

object WeatherClient {
    fun load(city: String, forecast: Boolean): List<WeatherLine> {
        val name = city.trim()
        Log.i(WEATHER_TAG, "load city='$name' forecast=$forecast")
        if (name.isBlank()) {
            Log.w(WEATHER_TAG, "no city set")
            return emptyList()
        }
        val place = geocode(name)
        if (place == null) {
            Log.w(WEATHER_TAG, "geocode failed for '$name'")
            return emptyList()
        }
        Log.i(WEATHER_TAG, "geocode ${place.first},${place.second}")
        val lat = String.format(Locale.US, "%.4f", place.first)
        val lon = String.format(Locale.US, "%.4f", place.second)
        val body = http(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,is_day" +
                "&daily=weather_code,temperature_2m_max&forecast_days=3" +
                "&temperature_unit=fahrenheit&timezone=auto",
        )
        if (body == null) {
            Log.w(WEATHER_TAG, "forecast request failed")
            return emptyList()
        }
        val json = runCatching { JSONObject(body) }.getOrNull()
        if (json == null) {
            Log.w(WEATHER_TAG, "forecast JSON parse failed")
            return emptyList()
        }
        val lines = if (forecast) forecastLines(json) else currentLine(json)
        Log.i(WEATHER_TAG, "parsed ${lines.size} line(s): ${lines.joinToString { it.text }}")
        return lines
    }

    private fun geocode(city: String): Pair<Double, Double>? {
        val name = URLEncoder.encode(city, "UTF-8")
        val body = http("https://geocoding-api.open-meteo.com/v1/search?name=$name&count=1") ?: return null
        val results = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull() ?: return null
        val first = results.optJSONObject(0) ?: return null
        val latitude = first.optDouble("latitude")
        val longitude = first.optDouble("longitude")
        if (latitude.isNaN() || longitude.isNaN()) return null
        return latitude to longitude
    }

    private fun currentLine(json: JSONObject): List<WeatherLine> {
        val current = json.optJSONObject("current")
        if (current != null) {
            val temp = current.optDouble("temperature_2m")
            if (!temp.isNaN()) {
                val code = current.optInt("weather_code", current.optInt("weathercode"))
                return listOf(WeatherLine("${temp.roundToInt()}°", kindOf(code), current.optInt("is_day", 1) == 0))
            }
        }
        val legacy = json.optJSONObject("current_weather") ?: return emptyList()
        val temp = legacy.optDouble("temperature")
        if (temp.isNaN()) return emptyList()
        val code = legacy.optInt("weathercode", legacy.optInt("weather_code"))
        return listOf(WeatherLine("${temp.roundToInt()}°", kindOf(code), legacy.optInt("is_day", 1) == 0))
    }

    private fun forecastLines(json: JSONObject): List<WeatherLine> {
        val daily = json.optJSONObject("daily") ?: return emptyList()
        val dates = daily.optJSONArray("time") ?: return emptyList()
        val codes = daily.optJSONArray("weather_code") ?: daily.optJSONArray("weathercode") ?: return emptyList()
        val highs = daily.optJSONArray("temperature_2m_max") ?: return emptyList()
        val labelFormat = SimpleDateFormat("EEE", Locale.US)
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val lines = ArrayList<WeatherLine>()
        val count = minOf(3, dates.length(), codes.length(), highs.length())
        for (index in 0 until count) {
            val high = highs.optDouble(index)
            if (high.isNaN()) continue
            val raw = dates.optString(index)
            val label = runCatching { dayFormat.parse(raw)?.let { labelFormat.format(it) } }.getOrNull() ?: raw
            lines.add(WeatherLine("$label ${high.roundToInt()}°", kindOf(codes.optInt(index)), false))
        }
        return lines
    }

    private fun kindOf(code: Int): String = when (code) {
        0 -> "clear"
        1, 2, 3 -> "clouds"
        45, 48 -> "mist"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "rain"
        71, 73, 75, 77, 85, 86 -> "snow"
        95, 96, 99 -> "storm"
        else -> "mist"
    }

    private fun http(url: String): String? {
        Log.i(WEATHER_TAG, "GET $url")
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 15000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mi-Gal/1.69")
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            Log.i(WEATHER_TAG, "HTTP $code ${body.take(220)}")
            if (code in 200..299 && body.isNotBlank()) body else null
        } catch (error: Exception) {
            Log.e(WEATHER_TAG, "HTTP failed $url", error)
            null
        } finally {
            connection?.disconnect()
        }
    }
}

class WeatherIconView(context: Context) : View(context) {
    var kind: String = "clear"
        set(value) {
            field = value
            invalidate()
        }
    var night: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    init {
        setWillNotDraw(false)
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
