package com.migal.tv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Animatable
import android.util.Log
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import org.json.JSONArray

fun startScreensaver(context: Context): Boolean {
    val component = ComponentName(context, Screensaver::class.java).flattenToString()
    runCatching {
        android.provider.Settings.Secure.putString(context.contentResolver, "screensaver_components", component)
        android.provider.Settings.Secure.putInt(context.contentResolver, "screensaver_enabled", 1)
    }
    val launch = Intent(Intent.ACTION_MAIN).apply {
        setClassName("com.android.systemui", "com.android.systemui.Somnambulator")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(launch)
        return true
    } catch (_: Exception) {
    }
    return runCatching {
        val manager = Class.forName("android.os.ServiceManager")
        val binder = manager.getMethod("getService", String::class.java).invoke(null, "dreams") as? android.os.IBinder
            ?: return false
        val stub = Class.forName("android.service.dreams.IDreamManager\$Stub")
        val dreamManager = stub.getMethod("asInterface", android.os.IBinder::class.java).invoke(null, binder)
        dreamManager.javaClass.getMethod("dream").invoke(dreamManager)
        true
    }.getOrDefault(false)
}

class Screensaver : DreamService() {
    private val handler = Handler(Looper.getMainLooper())
    private val advance = Runnable { showCurrent() }
    private var image: ImageView? = null
    private var video: VideoView? = null
    private var caption: TextView? = null
    private var clockView: TextView? = null
    private var weatherRow: LinearLayout? = null
    private var files = emptyList<File>()
    private var index = 0
    private var bitmap: Bitmap? = null
    private var running = false
    private var skips = 0
    private val clockTick = Runnable { paintClock() }
    private val weatherTick = Runnable { refreshWeather() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFullscreen = true
        isInteractive = true
        isScreenBright = true
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        video = VideoView(this).apply {
            isFocusable = false
            isFocusableInTouchMode = false
            setZOrderOnTop(false)
            setZOrderMediaOverlay(false)
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER)
            visibility = View.GONE
        }
        caption = TextView(this).apply {
            setTextColor(Color.parseColor("#8E897F"))
            textSize = 18f
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER)
            visibility = View.GONE
        }
        root.addView(image)
        root.addView(video)
        root.addView(caption)
        clockView = TextView(this).apply {
            setTextColor(Color.parseColor("#F5F5F5"))
            textSize = 18f
            setShadowLayer(10f, 0f, 2f, Color.BLACK)
            isFocusable = false
        }
        weatherRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = false
            visibility = View.GONE
        }
        root.addView(clockView)
        root.addView(weatherRow)
        root.clipChildren = false
        root.clipToPadding = false
        setContentView(root)
        root.requestFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                showRelative(if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1)
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_UP) wakeUp()
        return true
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        running = true
        refreshWeather()
        thread {
            val prefs = getSharedPreferences("migal", MODE_PRIVATE)
            val useFavorites = prefs.getBoolean("screensaver_favorites", false)
            val path = prefs.getString("screensaver_folder", "").orEmpty()
            val found = if (useFavorites) favoriteMedia() else mediaIn(File(path))
            handler.post {
                if (!running) return@post
                files = found
                if (files.isEmpty()) {
                    caption?.text = when {
                        useFavorites -> "No favorites yet."
                        path.isEmpty() -> "Long-press a folder in Mi-Gal and choose Set Screensaver."
                        else -> "That folder has no pictures or videos."
                    }
                    caption?.visibility = View.VISIBLE
                } else {
                    caption?.visibility = View.GONE
                    showCurrent()
                }
                paintClock()
            }
        }
    }

    override fun onDreamingStopped() {
        running = false
        handler.removeCallbacks(clockTick)
        handler.removeCallbacks(weatherTick)
        clearVisual()
        super.onDreamingStopped()
    }

    private fun showRelative(delta: Int) {
        if (!running || files.isEmpty()) return
        val showing = (index - 1).floorMod(files.size)
        index = (showing + delta).floorMod(files.size)
        skips = 0
        showCurrent()
    }

    private fun showCurrent() {
        if (!running || files.isEmpty()) return
        if (skips >= files.size) return
        val file = files[index % files.size]
        index++
        when (mediaKindOf(file.name, null)) {
            MediaKind.VIDEO -> playVideo(file)
            MediaKind.GIF -> showGif(file)
            else -> showStill(file)
        }
    }

    private fun showStill(file: File) {
        clearVisual()
        val decoded = decode(file, image)
        if (decoded == null) {
            skips++
            schedule(200)
            return
        }
        skips = 0
        bitmap = decoded
        image?.setImageBitmap(decoded)
        image?.visibility = View.VISIBLE
    }

    private fun showGif(file: File) {
        clearVisual()
        if (Build.VERSION.SDK_INT >= 28) {
            val drawable = runCatching {
                val source = android.graphics.ImageDecoder.createSource(file)
                android.graphics.ImageDecoder.decodeDrawable(source)
            }.getOrNull()
            if (drawable != null) {
                skips = 0
                image?.setImageDrawable(drawable)
                image?.visibility = View.VISIBLE
                (drawable as? Animatable)?.start()
                return
            }
        }
        showStill(file)
    }

    private fun playVideo(file: File) {
        clearVisual()
        val player = video ?: return
        image?.visibility = View.GONE
        player.visibility = View.VISIBLE
        player.setOnPreparedListener {
            it.isLooping = true
            applySpeed(it)
            it.start()
            keepWeatherOnTop()
        }
        player.setOnCompletionListener {
            if (!running) return@setOnCompletionListener
            player.seekTo(0)
            player.start()
        }
        player.setOnErrorListener { _, _, _ ->
            skips++
            schedule(200)
            true
        }
        runCatching { player.setVideoPath(file.absolutePath) }
            .onFailure {
                skips++
                schedule(200)
                return
            }
        skips = 0
    }

    private fun applySpeed(media: android.media.MediaPlayer) {
        val speed = getSharedPreferences("migal", MODE_PRIVATE).getFloat("screensaver_speed", 0f)
        if (speed <= 0f) return
        runCatching {
            media.playbackParams = media.playbackParams.setSpeed(speed)
        }
    }

    private fun schedule(delayMs: Long) {
        handler.removeCallbacks(advance)
        if (running) handler.postDelayed(advance, delayMs)
    }

    private fun clearVisual() {
        handler.removeCallbacks(advance)
        (image?.drawable as? Animatable)?.stop()
        image?.setImageDrawable(null)
        bitmap?.recycle()
        bitmap = null
        video?.setOnPreparedListener(null)
        video?.setOnCompletionListener(null)
        video?.setOnErrorListener(null)
        video?.stopPlayback()
        video?.visibility = View.GONE
    }

    private fun paintClock() {
        if (!running) return
        val clock = clockView ?: return
        val corner = getSharedPreferences("migal", MODE_PRIVATE).getString("clock_corner", "upper-left") ?: "upper-left"
        clock.text = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        placeOverlay(clock, corner, 0)
        val delay = 60_000L - (System.currentTimeMillis() % 60_000L)
        handler.removeCallbacks(clockTick)
        handler.postDelayed(clockTick, delay.coerceAtLeast(1000L))
    }

    private fun refreshWeather() {
        if (!running) return
        val prefs = getSharedPreferences("migal", MODE_PRIVATE)
        val city = prefs.getString("weather_city", "").orEmpty()
        val forecast = prefs.getString("weather_mode", "current") == "forecast"
        val corner = prefs.getString("weather_corner", "upper-right") ?: "upper-right"
        val clockCorner = prefs.getString("clock_corner", "upper-left") ?: "upper-left"
        Log.i("MiGalWeather", "refresh city='$city' forecast=$forecast corner=$corner")
        thread {
            try {
                var lines = WeatherClient.load(city, forecast)
                if (lines.isEmpty() && city.isNotBlank()) {
                    Thread.sleep(1500)
                    lines = WeatherClient.load(city, forecast)
                }
                handler.post {
                    if (!running) {
                        Log.w("MiGalWeather", "dream stopped before weather was shown")
                        return@post
                    }
                    val row = weatherRow ?: return@post
                    Log.i("MiGalWeather", "binding ${lines.size} line(s)")
                    bindWeather(row, lines)
                    placeOverlay(row, corner, if (corner == clockCorner) 48 else 0)
                    keepWeatherOnTop()
                    row.post {
                        Log.i(
                            "MiGalWeather",
                            "weather view ${row.width}x${row.height} at ${row.x},${row.y} visible=${row.visibility == View.VISIBLE}",
                        )
                    }
                    handler.removeCallbacks(weatherTick)
                    handler.postDelayed(weatherTick, 30 * 60_000L)
                }
            } catch (error: Exception) {
                Log.e("MiGalWeather", "refresh failed", error)
            }
        }
    }

    private fun keepWeatherOnTop() {
        val row = weatherRow ?: return
        row.bringToFront()
        row.elevation = 24f
    }

    private fun placeOverlay(view: View, corner: String, nudgeDp: Int) {
        val left = dp(8)
        val top = dp(6)
        val right = dp(16)
        val bottom = dp(16)
        val nudge = dp(nudgeDp)
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        )
        val topMargin = if (corner.startsWith("upper")) top + nudge else top
        val bottomMargin = if (corner.startsWith("lower")) bottom + nudge else bottom
        params.setMargins(left, topMargin, right, bottomMargin)
        params.gravity = when (corner) {
            "lower-left" -> Gravity.BOTTOM or Gravity.START
            "upper-right" -> Gravity.TOP or Gravity.END
            "lower-right" -> Gravity.BOTTOM or Gravity.END
            else -> Gravity.TOP or Gravity.START
        }
        view.layoutParams = params
    }

    private fun bindWeather(row: LinearLayout, lines: List<WeatherLine>) {
        row.removeAllViews()
        if (lines.isEmpty()) {
            Log.w("MiGalWeather", "nothing to show")
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        row.removeAllViews()
        val color = Color.parseColor("#F5F5F5")
        lines.forEachIndexed { index, line ->
            if (index > 0) {
                row.addView(View(this), LinearLayout.LayoutParams(dp(16), dp(18)))
            }
            row.addView(TextView(this).apply {
                text = line.text
                setTextColor(color)
                textSize = 18f
                setShadowLayer(8f, 0f, 2f, Color.BLACK)
                isFocusable = false
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        row.requestLayout()
        row.invalidate()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun decode(file: File, target: ImageView?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val edge = maxOf(target?.width ?: 0, target?.height ?: 0, 1920)
        var sample = 1
        while (bounds.outWidth / sample > edge * 2 || bounds.outHeight / sample > edge * 2) sample *= 2
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }
}

private fun Screensaver.favoriteMedia(): List<File> {
    val file = File(filesDir, "favorites.json")
    if (!file.isFile) return emptyList()
    val array = runCatching { JSONArray(file.readText()) }.getOrNull() ?: return emptyList()
    val found = ArrayList<File>()
    for (index in 0 until array.length()) {
        val path = array.optString(index)
        if (path.isEmpty()) continue
        val item = File(path)
        if (item.isFile && mediaKindOf(item.name, null) != null) found.add(item)
    }
    found.shuffle()
    return found
}

private fun mediaIn(root: File): List<File> {
    if (!root.isDirectory) return emptyList()
    val found = ArrayList<File>()
    fun walk(dir: File, depth: Int) {
        if (depth > 8 || !dir.isDirectory) return
        if (Scanner.isHiddenMediaPath(dir.absolutePath)) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith('.')) continue
            if (child.isDirectory) {
                walk(child, depth + 1)
            } else if (mediaKindOf(child.name, null) != null) {
                found.add(child)
            }
        }
    }
    walk(root, 0)
    found.shuffle()
    return found
}

private fun Int.floorMod(size: Int): Int {
    if (size <= 0) return 0
    val value = this % size
    return if (value < 0) value + size else value
}
