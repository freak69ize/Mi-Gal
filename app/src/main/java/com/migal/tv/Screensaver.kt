package com.migal.tv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Animatable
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
import android.widget.TextView
import android.widget.VideoView
import java.io.File
import kotlin.concurrent.thread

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
    private var files = emptyList<File>()
    private var index = 0
    private var bitmap: Bitmap? = null
    private var running = false
    private var skips = 0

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
        thread {
            val path = getSharedPreferences("migal", MODE_PRIVATE)
                .getString("screensaver_folder", "")
                .orEmpty()
            val found = mediaIn(File(path))
            handler.post {
                if (!running) return@post
                files = found
                if (files.isEmpty()) {
                    caption?.text = if (path.isEmpty()) {
                        "Long-press a folder in Mi-Gal and choose Set Screensaver."
                    } else {
                        "That folder has no pictures or videos."
                    }
                    caption?.visibility = View.VISIBLE
                } else {
                    caption?.visibility = View.GONE
                    showCurrent()
                }
            }
        }
    }

    override fun onDreamingStopped() {
        running = false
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
