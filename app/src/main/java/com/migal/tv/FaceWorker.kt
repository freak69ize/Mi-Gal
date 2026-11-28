package com.migal.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.FaceDetector
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

private fun rmse(a: FloatArray, b: FloatArray): Float {
    var sum = 0f
    val n = minOf(a.size, b.size).coerceAtLeast(1)
    for (i in 0 until n) {
        val d = a[i] - b[i]
        sum += d * d
    }
    return sqrt(sum / n)
}

class FaceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = LibraryStore(applicationContext)
        if (!store.settings().groupFaces) {
            store.setFaceStatus("Face grouping is off")
            return Result.success()
        }
        if (!Scanner.hasAccess(applicationContext)) {
            store.setFaceStatus("Waiting for all-files access")
            return Result.success()
        }
        return try {
            index(store)
            Result.success()
        } catch (_: Exception) {
            store.setFaceStatus("Face index failed. It will try again while charging.")
            Result.retry()
        }
    }

    private fun index(store: LibraryStore) {
        val photos = Scanner.scan(applicationContext).filter { it.kind == MediaKind.PHOTO }
        val cache = readCache()
        val nextCache = JSONObject()
        val samples = ArrayList<Sample>()
        photos.forEachIndexed { index, entry ->
            if (index % 8 == 0) {
                store.setFaceStatus("Indexing faces · ${index + 1} of ${photos.size}")
            }
            val file = File(entry.path)
            val mtime = file.lastModified()
            val cached = cache.optJSONObject(entry.path)
            val sigs = if (cached != null && cached.optLong("mtime") == mtime) {
                readSigs(cached.optJSONArray("sigs"))
            } else {
                detect(file)
            }
            val obj = JSONObject().put("mtime", mtime)
            val sigArray = JSONArray()
            sigs.forEach { sig ->
                sigArray.put(sig.joinToString(",") { "%.4f".format(it) })
                samples.add(Sample(entry.path, sig))
            }
            obj.put("sigs", sigArray)
            nextCache.put(entry.path, obj)
        }
        val clusters = cluster(samples)
        val previous = previousPeople()
        val people = JSONArray()
        clusters.forEachIndexed { index, group ->
            val match = previous.minByOrNull { rmse(it.sig, group.centroid) }?.takeIf { rmse(it.sig, group.centroid) < 0.12f }
            val id = match?.id ?: "p${group.centroid.contentHashCode().toUInt().toString(16)}"
            val name = match?.name ?: "Person ${index + 1}"
            val paths = group.paths.distinct()
            people.put(
                JSONObject()
                    .put("id", id)
                    .put("name", name)
                    .put("cover", paths.first())
                    .put("paths", JSONArray(paths))
                    .put("sig", group.centroid.joinToString(",") { "%.4f".format(it) }),
            )
        }
        File(applicationContext.filesDir, "face-cache.json").writeText(nextCache.toString())
        File(applicationContext.filesDir, "faces.json").writeText(JSONObject().put("people", people).toString())
        store.setFaceStatus(
            if (clusters.isEmpty()) "No faces found yet" else "Grouped ${clusters.size} people on this device",
        )
    }

    private fun detect(file: File): List<FloatArray> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return emptyList()
        var sample = 1
        val maxEdge = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxEdge / sample > 480) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return emptyList()
        val bitmap = if (decoded.width % 2 == 0) decoded else {
            val even = Bitmap.createBitmap(decoded, 0, 0, decoded.width - 1, decoded.height)
            decoded.recycle()
            even
        }
        val faces = arrayOfNulls<FaceDetector.Face>(6)
        val count = try {
            FaceDetector(bitmap.width, bitmap.height, faces.size).findFaces(bitmap, faces)
        } catch (_: Exception) {
            0
        }
        val sigs = ArrayList<FloatArray>(count)
        val point = android.graphics.PointF()
        for (i in 0 until count) {
            val face = faces[i] ?: continue
            if (face.confidence() < 0.35f) continue
            face.getMidPoint(point)
            val radius = (face.eyesDistance() * 2.2f).coerceAtLeast(16f)
            val left = (point.x - radius).toInt().coerceIn(0, bitmap.width - 2)
            val top = (point.y - radius).toInt().coerceIn(0, bitmap.height - 2)
            val right = (point.x + radius).toInt().coerceIn(left + 1, bitmap.width)
            val bottom = (point.y + radius).toInt().coerceIn(top + 1, bitmap.height)
            val crop = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
            sigs.add(signature(crop))
            crop.recycle()
        }
        bitmap.recycle()
        return sigs
    }

    private fun signature(crop: Bitmap): FloatArray {
        val small = Bitmap.createScaledBitmap(crop, 8, 8, true)
        val values = FloatArray(64)
        var i = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val color = small.getPixel(x, y)
                values[i++] = (Color.red(color) * 0.3f + Color.green(color) * 0.59f + Color.blue(color) * 0.11f) / 255f
            }
        }
        if (small !== crop) small.recycle()
        return values
    }

    private fun cluster(samples: List<Sample>): List<Cluster> {
        val groups = ArrayList<Cluster>()
        for (sample in samples) {
            val best = groups.minByOrNull { rmse(it.centroid, sample.sig) }
            if (best != null && rmse(best.centroid, sample.sig) < 0.16f) {
                best.add(sample)
            } else {
                groups.add(Cluster(sample))
            }
        }
        return groups.sortedByDescending { it.paths.size }
    }

    private fun previousPeople(): List<Prior> {
        val file = File(applicationContext.filesDir, "faces.json")
        if (!file.isFile) return emptyList()
        return try {
            val array = JSONObject(file.readText()).optJSONArray("people") ?: return emptyList()
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val sig = parseSig(obj.optString("sig")) ?: continue
                    add(Prior(obj.optString("id"), obj.optString("name"), sig))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readCache(): JSONObject = try {
        val file = File(applicationContext.filesDir, "face-cache.json")
        if (file.isFile) JSONObject(file.readText()) else JSONObject()
    } catch (_: Exception) {
        JSONObject()
    }

    private fun readSigs(array: JSONArray?): List<FloatArray> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                parseSig(array.optString(i))?.let { add(it) }
            }
        }
    }

    private fun parseSig(text: String): FloatArray? {
        if (text.isBlank()) return null
        val parts = text.split(',')
        if (parts.size != 64) return null
        val out = FloatArray(64)
        for (index in 0 until 64) {
            out[index] = parts[index].toFloatOrNull() ?: return null
        }
        return out
    }

    private class Sample(val path: String, val sig: FloatArray)

    private class Cluster(first: Sample) {
        val paths = LinkedHashSet<String>()
        val centroid = FloatArray(64)
        private var count = 0

        init {
            add(first)
        }

        fun add(sample: Sample) {
            paths.add(sample.path)
            count++
            for (i in centroid.indices) {
                centroid[i] += (sample.sig[i] - centroid[i]) / count
            }
        }
    }

    private class Prior(val id: String, val name: String, val sig: FloatArray)

    companion object {
        private const val PERIODIC = "migal-faces-nightly"
        private const val ONCE = "migal-faces-once"

        fun schedule(context: Context, settings: Settings) {
            val manager = WorkManager.getInstance(context)
            if (!settings.groupFaces) {
                manager.cancelUniqueWork(PERIODIC)
                manager.cancelUniqueWork(ONCE)
                return
            }
            val constraints = Constraints.Builder().apply {
                if (settings.onlyWhileCharging) setRequiresCharging(true)
            }.build()
            val nightly = PeriodicWorkRequestBuilder<FaceWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, nightly)
            val once = OneTimeWorkRequestBuilder<FaceWorker>().setConstraints(constraints).build()
            manager.enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, once)
        }
    }
}
