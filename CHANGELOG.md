# Changelog

All notable changes to this project are documented here. Format based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [1.4] - 2026-12-28

### Added
- **Timetable scanner**: pick a screenshot or take a photo and Gemini turns it into your timetable. You check and edit every class before it is saved. Needs a free Gemini API key.
- **Syllabus complete**: mark a subject (or only its lectures or labs) as finished. From that day it leaves the daily schedule and its reminders stop. Resume any time.
- Clock pickers in the timetable editor, a scan shortcut while the timetable is empty, and more motion on tabs, buttons and progress bars.

### Fixed
- Class times such as `9:30` or `2:00` were silently read as 9:00-10:00. This also caused the wrong "no more classes" message in the old countdown.
- Class reminders were only set for the day the app was opened. They now repeat every week.
- Logging several classes at once saved only one.
- Undo after an unrelated message deleted the last attendance mark.
- Timetable import no longer deletes attendance, and no longer overwrites your name with `null`.
- The dashboard moves to the new day when the app is reopened after midnight.
- The test notification no longer writes a fake attendance record.
- The app's version number now matches the release.

### Removed
- The last leftovers of the live class countdown.
- "Cloud backup" uploaded data to a public test server that never stored it. Backups are now saved on the device only.

## [1.3] - 2026-11-20

### Removed
- Live class countdown card from the dashboard.

## [1.2] - 2026-11-16

### Added
- LICENSE, SECURITY, PRIVACY, CONTRIBUTING, CODE_OF_CONDUCT, issue and PR templates.

## [1.1] - 2026-11-05

### Added
- Home-screen attendance widget.
- PDF attendance export.
- Directional screen transitions and staggered entrances.
- Demo routines folder.

## [1.0] - 2026-10-15
- Initial release.
