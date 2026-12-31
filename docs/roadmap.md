# NotifyMark roadmap

## Current beta · v0.12.0-beta.2 (29)

- Russian and English resources with a test for matching keys and formatting arguments.
- Multi-day weekly schedules, monthly intervals, numbered days and the last day of the month in Obsidian Tasks.
- [Screen and dialog audit](ui-audit-0.12.md), including the editor, notification picker and file conflicts.
- Shared view components for the dashboard, settings and editor.

## Next beta · reliability

- Update a populated installation from the previous beta and verify sources, settings and scheduled reminders.
- Exercise Android 13+ notification permission changes, reboot and exact alarm revocation on physical devices.
- Test concurrent edits through SAF and Syncthing. Verify that cancelling a conflict leaves external changes intact.
- Check additional screen widths, large fonts, TalkBack and both themes in both languages.
- Cover native and emoji repeat-series transitions and retain unsupported syntax without rewriting user notes.
- Separate calendar and statistics state from MainActivity. Keep storage migrations independent of UI work.

## Later

- Evaluate completion-relative recurrence and yearly rules separately from query language support.
- Expand statistics drill-down and one-off event coverage.
- Document Android-specific limits, source permissions and sync recovery. Keep onboarding screenshots current.

## Earlier milestones

- [v0.11.0-beta.1](releases/v0.11.0-beta.1_EN.md) introduced Regstar themes and navigation fixes.
- [v0.10.1-beta.1](versions/v0.10.1-beta.1.md) established signed public beta distribution.

1. **v0.10.1 UI fixes (shipped in codebase):** compact repeat rows on task cards and improved long-title editing/display, including safer markdown preview and preservation checks (see `docs/versions/v0.10.1-repeat-card-display-compacting.md` and `docs/versions/v0.10.1-long-task-title-editor-ui.md`).
2. **v0.10.0 Obsidian Tasks compatibility (shipped in codebase):** partial emoji metadata parsing/write-back, compatibility modes, recurrence mapping with documented limitations, and reminder resolution rules (see `docs/versions/v0.10.0-obsidian-tasks-plugin-compatibility.md`).
3. **v0.9.4 auto-skip (shipped in codebase):** global optional auto-skip after `due + grace + delay`; `NoteStore.markTaskSkipped`; `AutoSkipScheduler` / `AutoSkipReceiver`; settings in notifications section (see `docs/versions/v0.9.4-auto-skip.md`).
