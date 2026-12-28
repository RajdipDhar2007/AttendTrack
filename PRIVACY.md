# Privacy Policy

_Last updated: 28 December 2026_

AttendTrack is an offline-first attendance tracker. This policy explains what data the app
handles. The app has no accounts, no ads and no analytics or tracking SDKs.

## Data stored on your device
Your profile (name, institution, department, semester), subjects, teachers, timetable, attendance
records, exams, study goals and settings are stored **only on your device** in a local database.
The developer cannot see this data.

## Data that leaves your device (only if you use these optional features)
| Feature | What is sent | To whom |
|---|---|---|
| **AI Assistant** | Your question plus a summary of your attendance, timetable and faculty | Google Gemini API (`generativelanguage.googleapis.com`), using your own API key. Subject to [Google's privacy policy](https://policies.google.com/privacy). |
| **Timetable scanner** | The timetable picture you choose, plus the section and group you type | Google Gemini API, using your own API key. Nothing is sent until you pick a picture. |
| **Restore from a link** | Nothing about you; the app downloads the backup from the address you enter | That address |
| **JSON / PDF export** | Nothing is uploaded | Files are saved on your device and shared only where you choose |

Backups made with the backup button stay on your device.

If you never use the AI Assistant, the timetable scanner or restore from a link, the app does not transmit your data.

## Permissions
- **Internet / network state**: AI Assistant, timetable scanner and restore from a link.
- **Camera**: not requested. "Take a photo" opens your phone's own camera app.
- **Notifications, exact alarms, boot completed**: class reminders and end-of-day prompts, restored after reboot.
- **Vibrate**: haptic feedback.

## Your control
You can export, delete or reset your data from Settings, or remove it all by clearing app data or
uninstalling the app. Your Gemini API key is stored on-device and can be removed in Settings.

## Children
AttendTrack is intended for students and does not knowingly collect personal data from anyone.

## Changes
Changes to this policy will be published in this file and noted in the [changelog](CHANGELOG.md).

## Contact
Rajdip Dhar · rajdipdharcode@gmail.com
