package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.data.local.AttendTrackDatabase
import com.example.data.repository.AttendanceRepository
import com.example.receiver.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class AttendTrackApp : Application() {

    lateinit var database: AttendTrackDatabase
        private set

    lateinit var repository: AttendanceRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        database = AttendTrackDatabase.getInstance(this)
        repository = AttendanceRepository(database.dao(), this)

        createNotificationChannels()

        // Keep the home-screen widget in sync with every attendance change
        CoroutineScope(Dispatchers.IO).launch {
            repository.getOverallStat().collect {
                com.example.widget.AttendanceWidgetProvider.refresh(this@AttendTrackApp)
            }
        }

        // Re-arm class reminders whenever the timetable changes or a syllabus is completed
        CoroutineScope(Dispatchers.IO).launch {
            combine(repository.allSlots, database.dao().getAllSubjects()) { slots, subjects -> slots to subjects }
                .distinctUntilChanged()
                .collectLatest {
                    delay(400) // let bulk imports settle
                    runCatching { AlarmScheduler.syncClassAlarms(this@AttendTrackApp) }
                }
        }
        AlarmScheduler.scheduleEndOfDayReminder(this)

        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            // Fresh install: blank profile so the onboarding/login screen is shown first (no demo data)
            if (repository.getProfile() == null) {
                repository.saveProfile(com.example.data.model.Profile(id = 1, hasCompletedOnboarding = false))
            }
            repository.cleanAndDeduplicateSubjects()
            repository.normalizeSlotTimes()
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return

            val classChannel = NotificationChannel(
                "class_alerts_channel",
                "Upcoming Class Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Pre-class reminder alerts with quick attendance action buttons"
                enableVibration(true)
            }
            manager.createNotificationChannel(classChannel)

            val dailyChannel = NotificationChannel(
                "daily_reminder_channel",
                "Daily End-of-Day Attendance Reminder",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Daily evening reminder to review and log attendance before day ends"
                enableVibration(true)
            }
            manager.createNotificationChannel(dailyChannel)
        }
    }

    companion object {
        lateinit var instance: AttendTrackApp
            private set
    }
}
