package com.example.data.remote

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimetableScanServiceTest {

    private fun reply(text: String) = JSONObject().put(
        "candidates", JSONArray().put(
            JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
        )
    ).toString()

    @Test
    fun readsClassesDropsBreaksAndDuplicates() {
        val scan = TimetableScanService.parseResponse(
            reply(
                """```json
                {"title":"CSE Sem 1","classes":[
                 {"day":"Tuesday","start":"13:00","end":"16:00","subject":"Physics Lab","type":"Lab","teacher":null},
                 {"day":"Monday","start":"9:00","end":"10:00","subject":"Maths","code":"MTH1","type":"Lecture","teacher":"Dr. Rao","room":"101"},
                 {"day":"Monday","start":"09:00","end":"10:00","subject":"Maths","code":"MTH1","type":"Lecture","teacher":"Dr. Rao","room":"101"},
                 {"day":"Monday","start":"12:00","end":"13:00","subject":"Lunch","type":"Lecture"},
                 {"day":"Friday","start":"??","end":"10:00","subject":"English","type":"Lecture"}]}
                ```"""
            )
        )
        assertEquals("CSE Sem 1", scan.title)
        assertEquals(listOf("Maths", "Physics Lab"), scan.classes.map { it.subject })
        assertEquals("09:00", scan.classes[0].start)
        assertTrue(scan.classes[1].isLab)
        assertEquals("", scan.classes[1].teacher)
        assertEquals(1, scan.skipped)
    }

    @Test
    fun writesTheAppsTimetableFormat() {
        val json = JSONObject(ScannedTimetable("", listOf(ScannedClass(3, "09:00", "10:00", "Maths", "MTH1", teacher = "Dr. Rao", room = "101"))).toScheduleJson())
        val item = json.getJSONObject("schedule").getJSONArray("Wednesday").getJSONObject(0)
        assertEquals("Lecture", item.getString("type"))
        assertEquals("Dr. Rao", item.getJSONObject("teacher").getString("name"))
        assertEquals("09:00", item.getString("start_time"))
    }

    @Test
    fun unusableAnswersGiveAReadableError() {
        listOf(reply("sorry"), reply("""{"classes":[]}"""), """{"candidates":[]}""", "").forEach {
            assertThrows(TimetableScanException::class.java) { TimetableScanService.parseResponse(it) }
        }
    }

    @Test
    fun onlyKeyErrorsAskForANewKey() {
        assertTrue(TimetableScanService.describeHttpError(400, """{"error":{"message":"API key not valid","details":[{"reason":"API_KEY_INVALID"}]}}""").isKeyProblem)
        assertTrue(TimetableScanService.describeHttpError(403, "").isKeyProblem)
        assertFalse(TimetableScanService.describeHttpError(429, "").isKeyProblem)
        assertFalse(TimetableScanService.describeHttpError(503, "").isKeyProblem)
    }

    @Test
    fun requestCarriesImageHintAndSchema() {
        val request = TimetableScanService.buildRequest("QUJD", "Section B")
        val parts = request.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("QUJD", parts.getJSONObject(0).getJSONObject("inline_data").getString("data"))
        assertTrue(parts.getJSONObject(1).getString("text").contains("Section B"))
        assertEquals("application/json", request.getJSONObject("generationConfig").getString("responseMimeType"))
    }
}
