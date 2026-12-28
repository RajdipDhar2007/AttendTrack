package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AttendTrackDatabase
import com.example.data.model.AttendanceRecord
import com.example.data.model.AttendanceStatus
import com.example.data.model.ClassTime
import com.example.data.model.ClassType
import com.example.data.model.Profile
import com.example.data.model.Subject
import com.example.data.model.TimetableSlot
import com.example.data.remote.ScannedClass
import com.example.data.remote.ScannedTimetable
import com.example.data.repository.AttendanceRepository
import com.example.receiver.AlarmScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyllabusAndImportTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AttendTrackDatabase
    private lateinit var repo: AttendanceRepository
    private val monday = LocalDate.of(2026, 11, 23)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AttendTrackDatabase::class.java).allowMainThreadQueries().build()
        repo = AttendanceRepository(db.dao(), context)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun addMaths(): Long {
        val id = repo.insertSubject(Subject(name = "Maths", code = "MTH1"))
        repo.insertSlot(TimetableSlot(dayOfWeek = 1, subjectId = id, classType = ClassType.THEORY, startTime = "08:00", endTime = "09:00"))
        repo.insertSlot(TimetableSlot(dayOfWeek = 1, subjectId = id, classType = ClassType.LAB, startTime = "14:00", endTime = "16:00"))
        return id
    }

    @Test
    fun timesInAnyCommonFormAreUnderstood() {
        mapOf("9:30" to "09:30", "2:00" to "14:00", "9.15 am" to "09:15", "1:00 PM" to "13:00", "12:00 AM" to "00:00", "1300" to "13:00", "17:00" to "17:00")
            .forEach { (raw, expected) -> assertEquals(raw, expected, ClassTime.parse(raw)?.let(ClassTime::to24Hour)) }
        listOf("", "abc", "25:00", "9:75").forEach { assertNull(it, ClassTime.parse(it)) }
        assertEquals("11:00" to "19:00", ClassTime.normalizeRange("11:00", "7:00"))
        assertNull(ClassTime.normalizeRange("11:00 AM", "9:00 AM"))
    }

    @Test
    fun completedSyllabusHidesClassesFromThatDayOnly() = runBlocking {
        val id = addMaths()
        repo.setSyllabusCompleted(id, null, monday)

        assertEquals(2, repo.getScheduleForDate(monday.minusWeeks(1)).first().size)
        assertEquals(0, repo.getScheduleForDate(monday).first().size)
        assertEquals(0, repo.getScheduleForDate(monday.plusWeeks(3)).first().size)

        repo.setSyllabusCompleted(id, null, null)
        assertEquals(2, repo.getScheduleForDate(monday).first().size)
    }

    @Test
    fun lecturesAndLabsFinishSeparately() = runBlocking {
        val id = addMaths()
        repo.setSyllabusCompleted(id, ClassType.THEORY, monday)
        assertEquals(listOf(ClassType.LAB), repo.getScheduleForDate(monday).first().map { it.slot.classType })

        val stats = repo.getSubjectStatsByType().first()
        assertEquals(monday.toString(), stats.first { it.classType == ClassType.THEORY }.completedOn)
        assertNull(stats.first { it.classType == ClassType.LAB }.completedOn)
    }

    @Test
    fun classAlreadyMarkedStaysVisibleAfterCompletion() = runBlocking {
        val id = addMaths()
        val slot = db.dao().getAllSlotsSync().first { it.classType == ClassType.THEORY }
        repo.markAttendance(monday.toString(), slot.id, id, null, ClassType.THEORY, AttendanceStatus.PRESENT, "")
        repo.setSyllabusCompleted(id, null, monday)
        assertEquals(1, repo.getScheduleForDate(monday).first().size)
        assertEquals(1, repo.getOverallStat().first().totalPresent)
    }

    @Test
    fun backupKeepsCompletionDates() = runBlocking {
        repo.saveProfile(Profile(id = 1, name = "Student", hasCompletedOnboarding = true))
        val id = addMaths()
        repo.setSyllabusCompleted(id, ClassType.LAB, monday)
        val result = repo.importFromJson(repo.exportToJson(), cleanReplace = true)
        assertTrue(result.message, result.success)
        val subject = db.dao().getAllSubjectsSync().single()
        assertEquals(monday.toString(), subject.labCompletedOn)
        assertNull(subject.theoryCompletedOn)
    }

    @Test
    fun scannedTimetableReplacesSlotsButKeepsAttendanceAndName() = runBlocking {
        repo.saveProfile(Profile(id = 1, name = "Asha", section = "C", hasCompletedOnboarding = true))
        val id = addMaths()
        val slot = db.dao().getAllSlotsSync().first()
        repo.markAttendance(monday.toString(), slot.id, id, null, slot.classType, AttendanceStatus.PRESENT, "")

        val scan = ScannedTimetable(
            "CSE", listOf(
                ScannedClass(1, "09:00", "10:00", "Maths", "MTH1", teacher = "Dr. Rao", room = "101"),
                ScannedClass(2, "13:00", "16:00", "Physics", "PHY1", isLab = true)
            )
        )
        val result = repo.importFromJson(scan.toScheduleJson(), cleanReplace = false, replaceTimetable = true)

        assertTrue(result.message, result.success)
        assertEquals(2, result.slotsCount)
        val slots = db.dao().getAllSlotsSync().sortedBy { it.dayOfWeek }
        assertEquals(listOf("09:00" to "10:00", "13:00" to "16:00"), slots.map { it.startTime to it.endTime })
        assertEquals(listOf(ClassType.THEORY, ClassType.LAB), slots.map { it.classType })
        assertEquals("Dr. Rao", db.dao().getAllTeachersSync().single().name)
        assertEquals(1, repo.getOverallStat().first().totalPresent)
        assertEquals("Asha", repo.getProfile()?.name)
        assertEquals("C", repo.getProfile()?.section)
        assertEquals("Old Maths attendance must stay on the same subject", id, slots.first().subjectId)
    }

    @Test
    fun emptyScheduleIsRefusedWithoutDeletingAnything() = runBlocking {
        addMaths()
        assertFalse(repo.importFromJson("""{"schedule":{}}""", cleanReplace = true).success)
        assertEquals(2, db.dao().getAllSlotsSync().size)
    }

    @Test
    fun severalClassesCanBeLoggedAtOnce() = runBlocking {
        val id = addMaths()
        val ids = repo.addExtraClasses(
            AttendanceRecord(date = monday.toString(), slotId = null, subjectId = id, classType = ClassType.THEORY, status = AttendanceStatus.PRESENT), 4
        )
        assertEquals(4, ids.distinct().size)
        assertEquals(4, repo.getOverallStat().first().totalPresent)
    }

    @Test
    fun reminderIsFiveMinutesBeforeTheNextOccurrence() {
        val slot = TimetableSlot(dayOfWeek = 1, subjectId = 1, startTime = "08:00", endTime = "09:00")
        assertEquals(monday.atTime(7, 55), AlarmScheduler.nextAlarmTime(slot, monday.atTime(6, 0)))
        assertEquals(monday.plusWeeks(1).atTime(7, 55), AlarmScheduler.nextAlarmTime(slot, monday.atTime(8, 30)))
        assertEquals(monday.atTime(7, 55), AlarmScheduler.nextAlarmTime(slot, LocalDateTime.of(2026, 11, 20, 12, 0)))
    }

    /** People updating from 1.3 must keep their subjects. */
    @Test
    fun migrationFromVersion3KeepsData() {
        val name = "migration_test.db"
        context.deleteDatabase(name)
        // Build the version 3 file from the current schema minus the two new columns
        val current = Room.databaseBuilder(context, AttendTrackDatabase::class.java, name).allowMainThreadQueries().build()
        current.openHelper.writableDatabase
        current.close()
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                }).build()
        ).use { helper ->
            val raw = helper.writableDatabase
            raw.execSQL("DROP TABLE subjects")
            raw.execSQL("CREATE TABLE subjects (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `code` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `customTargetPercentage` REAL)")
            raw.execSQL("INSERT INTO subjects (name, code, colorHex) VALUES ('Maths', 'MTH1', '#6366F1')")
            raw.version = 3
        }

        val upgraded = Room.databaseBuilder(context, AttendTrackDatabase::class.java, name)
            .addMigrations(AttendTrackDatabase.MIGRATION_3_4).allowMainThreadQueries().build()
        val subject = runBlocking { upgraded.dao().getAllSubjectsSync().single() }
        upgraded.close()
        assertEquals("Maths", subject.name)
        assertNull(subject.theoryCompletedOn)
    }
}
