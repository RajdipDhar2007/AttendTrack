package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.example.data.model.ClassTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/** One weekly class read from a timetable picture. Times are canonical "HH:mm"; day is 1 = Monday .. 7 = Sunday. */
data class ScannedClass(
    val day: Int,
    val start: String,
    val end: String,
    val subject: String,
    val code: String = "",
    val isLab: Boolean = false,
    val teacher: String = "",
    val room: String = "",
    val id: Long = nextId.incrementAndGet()
) {
    private companion object {
        val nextId = AtomicLong()
    }
}

data class ScannedTimetable(
    val title: String,
    val classes: List<ScannedClass>,
    /** Entries the model returned that could not be used, e.g. with an unreadable time. */
    val skipped: Int = 0
) {
    /** The same JSON format the app's timetable import has always used. */
    fun toScheduleJson(): String {
        val schedule = JSONObject()
        classes.groupBy { it.day }.toSortedMap().forEach { (day, items) ->
            val periods = JSONArray()
            items.sortedBy { it.start }.forEach { c ->
                periods.put(
                    JSONObject()
                        .put("type", if (c.isLab) "Lab" else "Lecture")
                        .put("subject_code", c.code)
                        .put("subject_name", c.subject)
                        .put("teacher", if (c.teacher.isBlank()) JSONObject.NULL else JSONObject().put("name", c.teacher))
                        .put("classroom", c.room)
                        .put("start_time", c.start)
                        .put("end_time", c.end)
                )
            }
            schedule.put(DAY_NAMES[day - 1], periods)
        }
        return JSONObject().put("schedule", schedule).toString(2)
    }

    companion object {
        val DAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    }
}

class TimetableScanException(message: String, val isKeyProblem: Boolean = false) : Exception(message)

/** Sends a timetable picture to Gemini and turns the structured answer into classes the student can review. */
class TimetableScanService(private val context: Context) {

    suspend fun scan(image: Uri, apiKey: String, sectionHint: String): ScannedTimetable = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            throw TimetableScanException("Add your free Gemini API key to scan timetables.", isKeyProblem = true)
        }
        val jpeg = try {
            loadJpeg(image)
        } catch (_: Exception) {
            throw TimetableScanException("That picture could not be opened. Try another one.")
        } catch (_: OutOfMemoryError) {
            throw TimetableScanException("That picture is too large. Try a screenshot instead.")
        }
        val body = buildRequest(Base64.encodeToString(jpeg, Base64.NO_WRAP), sectionHint).toString()

        var lastError = TimetableScanException("Gemini is not available right now. Please try again in a minute.")
        for (model in MODELS) {
            ensureActive()
            try {
                val (status, response) = post(model, apiKey, body)
                if (status in 200..299) return@withContext parseResponse(response)
                lastError = describeHttpError(status, response)
                if (lastError.isKeyProblem) throw lastError
            } catch (_: IOException) {
                throw TimetableScanException("Could not reach Gemini. Check your internet connection and try again.")
            }
        }
        throw lastError
    }

    private fun loadJpeg(uri: Uri): ByteArray {
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder also applies the photo's rotation
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val largest = max(info.size.width, info.size.height)
                if (largest > MAX_IMAGE_SIDE) {
                    val scale = MAX_IMAGE_SIDE.toFloat() / largest
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1)
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (max(bounds.outWidth, bounds.outHeight) / inSampleSize > MAX_IMAGE_SIDE) inSampleSize *= 2
            }
            context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
                ?: throw IOException("Not an image")
        }
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun post(model: String, apiKey: String, body: String): Pair<Int, String> {
        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-goog-api-key", apiKey)
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray()) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            return status to (stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val MAX_IMAGE_SIDE = 2400

        // Best reader first; the lighter ones are a fallback when it is busy or out of free quota
        private val MODELS = listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite")

        internal fun buildRequest(imageBase64: String, sectionHint: String): JSONObject {
            val hint = sectionHint.trim().take(80)
            val prompt = """
                Read this college or school class timetable and list every weekly class in it.
                - Match each cell to its day and its time column or row. A cell that spans several periods is ONE class covering the whole span.
                - Give times in 24-hour HH:mm. Work out AM or PM from the order of the day: "1:00" after "12:00" is 13:00.
                - If a cell holds several subjects for different groups at the same time, list each one separately, unless the student's group is given below.
                - Use the legend or subject list, if there is one, to expand subject abbreviations and teacher initials to full names. Otherwise copy the text as printed.
                - Leave out breaks, lunch and empty cells.
                - Copy only what is printed. Use an empty string for anything missing. Never invent a teacher, room or code.
                - If the picture is not a class timetable, return an empty list.
            """.trimIndent() + if (hint.isNotEmpty()) {
                "\n- The student is in: $hint. If the picture covers several sections or groups, list only this student's classes."
            } else ""

            fun text() = JSONObject().put("type", "STRING")
            val item = JSONObject()
                .put("type", "OBJECT")
                .put(
                    "properties", JSONObject()
                        .put("day", text().put("enum", JSONArray(ScannedTimetable.DAY_NAMES)))
                        .put("start", text())
                        .put("end", text())
                        .put("subject", text())
                        .put("code", text())
                        .put("type", text().put("enum", JSONArray(listOf("Lecture", "Lab"))))
                        .put("teacher", text())
                        .put("room", text())
                )
                .put("required", JSONArray(listOf("day", "start", "end", "subject", "type")))
            val schema = JSONObject()
                .put("type", "OBJECT")
                .put(
                    "properties", JSONObject()
                        .put("title", text().put("description", "Course, semester and section printed on the timetable"))
                        .put("classes", JSONObject().put("type", "ARRAY").put("items", item))
                )
                .put("required", JSONArray(listOf("classes")))

            return JSONObject()
                .put(
                    "contents", JSONArray().put(
                        JSONObject().put("role", "user").put(
                            "parts", JSONArray()
                                .put(
                                    JSONObject().put(
                                        "inline_data",
                                        JSONObject().put("mime_type", "image/jpeg").put("data", imageBase64)
                                    )
                                )
                                .put(JSONObject().put("text", prompt))
                        )
                    )
                )
                .put(
                    "generationConfig", JSONObject()
                        .put("responseMimeType", "application/json")
                        .put("responseSchema", schema)
                )
        }

        internal fun parseResponse(response: String): ScannedTimetable {
            val answer = try {
                val parts = JSONObject(response).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                val text = (0 until parts.length()).map { parts.getJSONObject(it) }
                    .filterNot { it.optBoolean("thought") }
                    .joinToString("") { it.optString("text") }
                JSONObject(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1))
            } catch (_: JSONException) {
                throw TimetableScanException("Gemini could not read this picture. Try a sharper, straight-on photo.")
            } catch (_: StringIndexOutOfBoundsException) {
                throw TimetableScanException("Gemini could not read this picture. Try a sharper, straight-on photo.")
            }
            val list = answer.optJSONArray("classes") ?: JSONArray()
            val classes = (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let(::parseClass) }
                .distinctBy { listOf(it.day, it.start, it.end, it.subject.lowercase(), it.isLab, it.room.lowercase()) }
                .sortedWith(compareBy({ it.day }, { it.start }))
            if (classes.isEmpty()) {
                throw TimetableScanException("No classes were found. Make sure the whole timetable, with days and times, is in the picture.")
            }
            val unusable = (0 until list.length()).count { i ->
                val entry = list.optJSONObject(i)
                entry == null || (!isBreak(entry.optString("subject")) && parseClass(entry) == null)
            }
            return ScannedTimetable(answer.text("title"), classes, unusable)
        }

        private fun parseClass(entry: JSONObject): ScannedClass? {
            val subject = entry.text("subject").ifEmpty { entry.text("code") }
            val day = ScannedTimetable.DAY_NAMES.indexOfFirst { it.equals(entry.text("day"), ignoreCase = true) } + 1
            val (start, end) = ClassTime.normalizeRange(entry.text("start"), entry.text("end")) ?: return null
            if (subject.isEmpty() || day == 0 || isBreak(subject)) return null
            return ScannedClass(
                day = day,
                start = start,
                end = end,
                subject = subject,
                code = entry.text("code"),
                isLab = entry.text("type").equals("Lab", ignoreCase = true),
                teacher = entry.text("teacher"),
                room = entry.text("room")
            )
        }

        private fun isBreak(subject: String) =
            subject.trim().lowercase() in setOf("break", "lunch", "lunch break", "recess", "tiffin", "tea break")

        private fun JSONObject.text(key: String): String =
            if (isNull(key)) "" else optString(key).trim().takeUnless { it.equals("null", ignoreCase = true) } ?: ""

        internal fun describeHttpError(status: Int, response: String): TimetableScanException = when {
            response.contains("API_KEY_INVALID") || response.contains("API key", ignoreCase = true) && status == 400 ||
                status == 401 || status == 403 ->
                TimetableScanException("Gemini did not accept this API key. Check it and try again.", isKeyProblem = true)
            status == 429 ->
                TimetableScanException("Your free Gemini limit is used up for now. Wait a minute and try again.")
            status == 413 -> TimetableScanException("That picture is too large. Try a screenshot instead.")
            else -> TimetableScanException("Gemini is busy (error $status). Please try again in a minute.")
        }
    }
}
