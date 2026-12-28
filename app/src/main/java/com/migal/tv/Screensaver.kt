package com.migal.tv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Animatable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.VideoView
import java.io.File
import kotlin.concurrent.thread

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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFullscreen = true
        isInteractive = false
        isScreenBright = true
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        video = VideoView(this).apply {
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

    private fun showCurrent() {
        if (!running || files.isEmpty()) return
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
            schedule(400)
            return
        }
        bitmap = decoded
        image?.setImageBitmap(decoded)
        image?.visibility = View.VISIBLE
        schedule(8_000)
    }

    private fun showGif(file: File) {
        clearVisual()
        if (Build.VERSION.SDK_INT >= 28) {
            val drawable = runCatching {
                val source = android.graphics.ImageDecoder.createSource(file)
                android.graphics.ImageDecoder.decodeDrawable(source)
            }.getOrNull()
            if (drawable != null) {
                image?.setImageDrawable(drawable)
                image?.visibility = View.VISIBLE
                (drawable as? Animatable)?.start()
                schedule(12_000)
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
        player.setOnPreparedListener { it.start() }
        player.setOnCompletionListener { schedule(400) }
        player.setOnErrorListener { _, _, _ ->
            schedule(400)
            true
        }
        runCatching { player.setVideoPath(file.absolutePath) }
            .onFailure {
                schedule(400)
                return
            }
        schedule(5 * 60_000L)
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
