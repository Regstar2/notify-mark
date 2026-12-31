<div align="center">

<img src="docs/assets/icon-transparent.png" width="128" alt="NotifyMark">

# NotifyMark

Turn Markdown tasks into local Android reminders. NotifyMark reads your notes, sends notifications and saves changes back to the original file.

[Download APK · v0.12.0-beta.3](https://github.com/Regstar2/notify-mark/releases/download/v0.12.0-beta.3/NotifyMark-v0.12.0-beta.3.apk)

[![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-247E78?style=for-the-badge&logo=android&logoColor=white)](#requirements)

[Русский](README.md) · **English**

[Screenshots](#screenshots) ·
[Quick start](#quick-start) ·
[Documentation](#documentation) ·
[Releases](https://github.com/Regstar2/notify-mark/releases) ·
[Feedback](#feedback)

</div>

---

## About

Start with the built-in file or select a note or folder using the Android file picker. Mark a task as done from a notification and NotifyMark updates the matching Markdown line. No server is required.

## Screenshots

Select a screenshot to view it at full resolution.

| Tasks | Calendar | Task editor |
|:---:|:---:|:---:|
| [![Active tasks and due dates, light theme](docs/assets/screenshots/tasks.png)](docs/assets/screenshots/tasks.png) | [![Monthly calendar, light theme](docs/assets/screenshots/calendar.png)](docs/assets/screenshots/calendar.png) | [![Setting a weekly reminder, light theme](docs/assets/screenshots/editor.png)](docs/assets/screenshots/editor.png) |
| [![Active tasks and due dates, dark theme](docs/assets/screenshots/tasks-dark.png)](docs/assets/screenshots/tasks-dark.png) | [![Weekly schedule, dark theme](docs/assets/screenshots/week-dark.png)](docs/assets/screenshots/week-dark.png) | [![Setting a weekly reminder, dark theme](docs/assets/screenshots/editor-dark.png)](docs/assets/screenshots/editor-dark.png) |

*NotifyMark v0.11.0-beta.1 on Android 10 with sample Markdown tasks. These screenshots show the Russian interface.*

## Project status

| Area | Status |
|---|---|
| Main Android client | **Beta** |
| Current version | [v0.12.0-beta.3](https://github.com/Regstar2/notify-mark/releases/tag/v0.12.0-beta.3) |
| Native NotifyMark format | Implemented |
| Obsidian Tasks compatibility | Partial, with documented limitations |
| Release pipeline | Signed APK, security audit, signature verification, and SHA-256 are automated |
| UI languages | Russian and English, selected through Android settings. |

Back up important notes before connecting them. This beta writes changes directly to your files.

[UI audit](docs/ui-audit-0.12.md)

## Features

- app-owned Markdown storage;
- individual files and folders through SAF;
- due date/time, recurrence, grace period, and snooze;
- tags, groups, priorities, and subtasks;
- task list and calendar views;
- notification actions for complete, snooze, skip, and open;
- schedule restoration after reboot, app update, and system time changes;
- Quick Settings tiles for opening tasks and creating a task;
- status write-back to the source Markdown;
- partial Obsidian Tasks metadata compatibility.

## Quick start

For development, a debug build can be built from source:

```powershell
.\gradlew.bat assembleDebug
adb install -r ".\app\build\outputs\apk\debug\app-debug.apk"
```

After launch, use app-owned storage or connect a Markdown file/folder and grant the required Android permissions.

For normal installation, use the signed APK from [GitHub Releases](https://github.com/Regstar2/notify-mark/releases/tag/v0.12.0-beta.3), not a debug build.

## Requirements

- Android 8.0 or newer (`minSdk 26`);
- notification permission on Android versions that request it;
- exact-alarm special access when reminders must fire at a precise time;
- SAF access for external files and folders.

Building from source requires JDK 17 and Android SDK 35.

## Installation

### Public beta

To install the published `v0.12.0-beta.3`:

1. Open [GitHub Releases](https://github.com/Regstar2/notify-mark/releases/tag/v0.12.0-beta.3).
2. Download `NotifyMark-v0.12.0-beta.3.apk` and `NotifyMark-v0.12.0-beta.3.apk.sha256`.
3. Verify the APK SHA-256 against the published checksum file.
4. Allow APK installation from the selected source if Android requests it.
5. Install the APK and open NotifyMark.

PowerShell checksum verification:

```powershell
$Expected = ((Get-Content ".\NotifyMark-v0.12.0-beta.3.apk.sha256" -Raw).Trim() -split "\s+")[0]
$Actual = (Get-FileHash ".\NotifyMark-v0.12.0-beta.3.apk" -Algorithm SHA256).Hash
$Actual.ToLowerInvariant() -eq $Expected.ToLowerInvariant()
```

If a debug/development build signed with a different key is already installed, Android may reject an in-place update. Back up important Markdown and settings that cannot be restored before removing such a build.

## Usage

### Connecting a source

1. Open source management.
2. Select app-owned storage, an individual file, or a folder.
3. Confirm access in the system SAF picker for an external source.
4. Create a task in the app or add a supported task line to Markdown.

### Android permissions

- **SAF** — grants NotifyMark access only to a file or document tree selected by the user. Persistable read/write permission is retained for external sources; access can stop working if the document provider revokes the grant, the file moves, or the source becomes unavailable.
- **Notifications** — required to display reminders. Modern Android versions request this as a runtime permission.
- **Exact alarms** — `SCHEDULE_EXACT_ALARM` is used for precise reminder times. Android versions with special access may require an additional approval; without it reminder precision can be limited.
- **Boot completed** — `RECEIVE_BOOT_COMPLETED` is used to restore schedules after reboot.
- **Vibrate** — used for notification vibration.

### Task format

Native NotifyMark syntax:

```markdown
- [ ] Prepare the report @due(2026-10-05 18:00) @priority(high) #study
- [ ] Check the backup @repeat(1w) @snooze(30m)
```

Implemented metadata includes `@due(...)`, `@repeat(...)`, `@repeatUntilDone(...)`, `@grace(...)`, `@snooze(...)`, `@group(...)`, `@priority(...)`, `@tag(...)`, `#tags`, and the legacy `@YYYY-MM-DD` form.

Obsidian Tasks support is limited to a subset of emoji metadata. Exact behavior is documented in [v0.10.0 compatibility notes](docs/versions/v0.10.0-obsidian-tasks-plugin-compatibility.md).

### Obsidian Tasks recurrence

Examples for multiple weekdays, month intervals and month-end reminders.

~~~md
- [ ] Training 🔁 every week on Monday, Wednesday 📅 2027-01-04
- [ ] Review 🔁 every 2 months on the 15th 📅 2027-01-15
- [ ] Report 🔁 every month on the last day 📅 2027-01-31
~~~

## Privacy

- tasks and settings are processed locally;
- the app does not request `INTERNET` and does not perform its own HTTP/socket requests;
- external Markdown is available only after the user selects it through SAF;
- app-owned Markdown, settings, and persisted SAF references are excluded from Android cloud backup/device transfer;
- completing, skipping, and editing tasks changes the selected Markdown files.

**Back up important notes or use versioned synchronization before connecting them.** A beta can still contain write-back defects that have not been found by manual QA.

## Troubleshooting

If reminders do not appear, check:

1. notification permission;
2. exact-alarm special access;
3. vendor background restrictions;
4. persisted SAF access to the external source.

Unit tests:

```powershell
.\gradlew.bat testDebugUnitTest
```

## Build

```powershell
.\gradlew.bat assembleDebug
```

Debug APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

A signed release build requires the configured release keystore; see [docs/release-signing.md](docs/release-signing.md).

## Testing

Project CI runs through:

```powershell
.\scripts\ci.ps1
```

The script builds the debug APK, runs unit tests, and executes the security audit. The release workflow additionally builds the signed APK, verifies it with `apksigner`, and checks SHA-256.

## Documentation

| Task | Document |
|---|---|
| Documentation index | [docs/README.md](docs/README.md) |
| Markdown format | [docs/markdown-format.md](docs/markdown-format.md) |
| Sources and SAF | [docs/source-system.md](docs/source-system.md) |
| Notification system | [docs/notification-system.md](docs/notification-system.md) |
| Obsidian Tasks compatibility | [docs/versions/v0.10.0-obsidian-tasks-plugin-compatibility.md](docs/versions/v0.10.0-obsidian-tasks-plugin-compatibility.md) |
| APK signing and publishing | [docs/release-signing.md](docs/release-signing.md) |
| `v0.12.0-beta.3` release notes | [docs/releases/v0.12.0-beta.3_EN.md](docs/releases/v0.12.0-beta.3_EN.md) |
| Change history | [CHANGELOG.md](CHANGELOG.md) |
| Roadmap | [docs/roadmap.md](docs/roadmap.md) |

## Feedback

- [Report a bug](../../issues/new?template=bug_report.yml)
- [Request a feature](../../issues/new?template=feature_request.yml)
- [Open issues](../../issues)

The app also links to GitHub Issues. Before external distribution, the repository must be accessible to the intended audience; private Issues are not a working public feedback channel.

Do not attach private notes in full. Remove personal data and unrelated Markdown content from logs and screenshots before posting them.

## Limitations

- this is a beta with no stability promise until the final tagged APK completes manual QA;
- Obsidian Tasks compatibility is partial: query blocks/query language, full natural-language recurrence grammar, and natural-language dates are not implemented;
- `every ... when done` and several other recurrence forms are preserved as metadata but are not mapped to a native recurrence rule;
- `⏳` and `🛫` alone do not trigger Android notifications;
- external-file behavior depends on SAF and the selected document provider;
- reminder timing depends on Android permissions and background restrictions;
- `applicationId` remains `com.regstar.obsidiannotification` to preserve Android application identity;

## License

NotifyMark is distributed under the [MIT License](LICENSE). Third-party licenses are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
