package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ClassType
import com.example.data.model.Profile
import com.example.data.model.Subject
import com.example.data.model.TimetableSlot
import com.example.data.remote.ScannedClass
import com.example.data.remote.ScannedTimetable
import com.example.ui.navigation.AttendTrackAppNav
import com.example.ui.navigation.Screen
import com.example.ui.scan.ReviewStep
import com.example.ui.theme.AttendTrackTheme
import com.example.ui.viewmodel.AttendTrackViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Drives the real screens. Pictures of each step land in app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class AppFlowTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: AttendTrackApp = ApplicationProvider.getApplicationContext()
    private val repo get() = app.repository

    @Before
    fun setUp() = runBlocking {
        repo.resetAllData()
        repo.saveProfile(Profile(id = 1, name = "Asha", year = "1st Year", semester = "Semester 1", section = "B", department = "CSE", hasCompletedOnboarding = true))
    }

    private fun addTodaysClass() = runBlocking {
        val id = repo.insertSubject(Subject(name = "Mathematics", code = "MTH1101"))
        val today = LocalDate.now().dayOfWeek.value
        repo.insertSlot(TimetableSlot(dayOfWeek = today, subjectId = id, classType = ClassType.THEORY, room = "101", startTime = "08:00", endTime = "09:00"))
        id
    }

    private fun show(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { AttendTrackTheme { Surface(Modifier.fillMaxSize()) { content() } } }
        settle()
    }

    /** The background animates forever, so the clock is moved by hand while the database answers. */
    private fun settle(rounds: Int = 12) = repeat(rounds) {
        Thread.sleep(40)
        compose.mainClock.advanceTimeBy(150)
    }

    private fun openTab(screen: Screen) {
        compose.onNodeWithTag("nav_item_${screen.route}", useUnmergedTree = true).performClick()
        settle()
    }

    private fun waitForText(text: String) {
        repeat(40) {
            if (compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return
            settle(1)
        }
        throw AssertionError("Never saw \"$text\"")
    }

    private fun shot(name: String) {
        val file = File("build/screens/$name.png").apply { parentFile?.mkdirs() }
        // captureToImage waits for an idle screen, which an endless background animation never gives
        val view = (compose.onAllNodes(isRoot()).onLast().fetchSemanticsNode().root as ViewRootForTest).view.rootView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(qualifiers = "w400dp-h1900dp-xhdpi") // tall enough to show the whole dashboard without scrolling
    fun completingTheSyllabusFromTheDashboardRemovesTheClass() {
        val id = addTodaysClass()
        show { AttendTrackAppNav(AttendTrackViewModel(app)) }
        waitForText("Hey, Asha")
        shot("dashboard")
        compose.onNodeWithText("Syllabus complete? Stop reminders").performClick()
        settle(4)
        shot("complete_dialog")
        compose.onNodeWithText("Mark complete").performClick()
        waitForText("hidden because the syllabus is complete")
        shot("dashboard_done")
        assertEquals(LocalDate.now().toString(), runBlocking { app.database.dao().getSubjectById(id) }?.theoryCompletedOn)
    }

    @Test
    fun subjectCanBeCompletedAndResumed() {
        val id = addTodaysClass()
        show { AttendTrackAppNav(AttendTrackViewModel(app)) }
        openTab(Screen.SubjectWise)
        waitForText("Mark syllabus complete")
        shot("subjects")
        compose.onNodeWithText("Mark syllabus complete").performClick()
        settle(4)
        compose.onNodeWithText("Mark complete").performClick()
        waitForText("Syllabus complete since")
        settle(3)
        shot("subjects_done")
        compose.onNodeWithText("Resume").performClick()
        waitForText("Mark syllabus complete")
        assertEquals(null, runBlocking { app.database.dao().getSubjectById(id) }?.theoryCompletedOn)
    }

    @Test
    fun emptyTimetableOffersTheScannerWhichAsksForAKey() {
        val vm = AttendTrackViewModel(app)
        vm.saveCustomGeminiApiKey("")
        show { AttendTrackAppNav(vm) }
        openTab(Screen.Timetable)
        waitForText("Scan your timetable")
        shot("timetable_empty")
        compose.onNodeWithText("Scan your timetable").performClick()
        waitForText("One-time setup")
        shot("scan_key")
        compose.onNodeWithTag("scan_key").performScrollTo().performTextInput("test-key-that-is-long-enough")
        settle(3)
        compose.onNodeWithText("Save key").performScrollTo().performClick()
        waitForText("Choose screenshot")
        settle(6)
        shot("scan_pick")
        assertEquals("test-key-that-is-long-enough", vm.getEffectiveGeminiApiKey())
        vm.saveCustomGeminiApiKey("")
    }

    @Test
    fun scannedClassesCanBeCheckedAndSaved() {
        var saved: Boolean? = null
        val scan = mutableStateOf(
            ScannedTimetable(
                "CSE Semester 1, Section B", listOf(
                    ScannedClass(1, "09:00", "10:00", "Mathematics I", "MTH1101", teacher = "Dr. Rao", room = "CB601"),
                    ScannedClass(1, "10:00", "11:00", "Physics I", "PHY1001", room = "ICT207"),
                    ScannedClass(1, "13:00", "16:00", "Physics Lab", "PHY1051", isLab = true),
                    ScannedClass(2, "09:00", "10:00", "English", teacher = "Ms. Sen")
                ), skipped = 1
            )
        )
        show { ReviewStep(scan.value, hasAttendance = true, onChange = { scan.value = it }, onRetake = {}, onSave = { saved = it }) }
        settle(4)
        shot("scan_review")
        compose.onAllNodesWithContentDescription("Remove Physics I").onFirst().performClick()
        settle(4)
        assertEquals(3, scan.value.classes.size)
        compose.onNodeWithText("English").performClick()
        settle(4)
        shot("scan_edit")
        compose.onNodeWithText("Done").assertIsEnabled().performClick()
        settle(4)
        compose.onNodeWithTag("scan_save").assertIsDisplayed().performClick()
        settle(2)
        assertEquals(true, saved)
    }

    @Test
    fun newStudentsStartWithEmptyFields() {
        runBlocking { repo.saveProfile(Profile(id = 1, hasCompletedOnboarding = false)) }
        show { AttendTrackAppNav(AttendTrackViewModel(app)) }
        waitForText("Student Registration")
        shot("onboarding")
        assertTrue(compose.onAllNodesWithText("Alex Morgan").fetchSemanticsNodes().isEmpty())
    }
}
