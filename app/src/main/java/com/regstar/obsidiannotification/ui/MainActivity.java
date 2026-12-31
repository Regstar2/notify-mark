package com.regstar.obsidiannotification.ui;

import com.regstar.obsidiannotification.R;

import com.regstar.obsidiannotification.core.reminders.*;
import com.regstar.obsidiannotification.core.stats.*;
import com.regstar.obsidiannotification.core.source.*;
import com.regstar.obsidiannotification.core.tasks.*;
import com.regstar.obsidiannotification.debug.*;
import com.regstar.obsidiannotification.prefs.*;
import com.regstar.obsidiannotification.support.ErrorLog;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Layout;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.GestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GestureDetectorCompat;
import androidx.core.widget.NestedScrollView;
import com.google.android.material.snackbar.Snackbar;

import java.io.IOException;
import java.time.Duration;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Main entry point for the app.
 *
 * <p>This activity owns the task list screen, the calendar screen, top-level
 * filters, drawer navigation, and the in-memory selection/expanded state used
 * by task interactions. It intentionally sits above parser, storage, and
 * reminder layers and should coordinate them rather than re-implement them.</p>
 */
public final class MainActivity extends AppCompatActivity {
    private static final int SECTION_TASKS = 0;
    private static final int SECTION_CALENDAR = 1;
    private static final int SECTION_STATS = 2;
    private static final int CALENDAR_MODE_WEEK = 0;
    private static final int CALENDAR_MODE_MONTH = 1;
    private static final int CALENDAR_MODE_YEAR = 2;
    private static final int REQUEST_OPEN_NOTE = 1001;
    private static final int REQUEST_NOTIFICATIONS = 1002;
    private static final int REQUEST_EDIT_TASK = 1003;
    private static final int REQUEST_SOURCE_MANAGEMENT = 1004;
    private static final int REQUEST_ONBOARDING = 1005;
    private static final long FOREGROUND_REFRESH_INTERVAL_MS = 15_000L;
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final DateTimeFormatter CALENDAR_MONTH_FORMAT =
            DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault());
    private static final DateTimeFormatter CALENDAR_DAY_HEADER_FORMAT =
            DateTimeFormatter.ofPattern("d MMMM, EEEE", Locale.getDefault());
    private static final DateTimeFormatter CALENDAR_WEEK_DAY_FORMAT =
            DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault());
    private static final DateTimeFormatter CALENDAR_MONTH_NAME_FORMAT =
            DateTimeFormatter.ofPattern("LLLL", Locale.getDefault());

    private Uri noteUri;
    private TextView statusText;
    private TextView nextReminderText;
    private TextView sourceTitleText;
    private TextView sourceMetaText;
    private TextView sourceStatsText;
    private TextView sourceErrorText;
    private LinearLayout sourceStatsRow;
    private LinearLayout groupFilterRow;
    private View groupFilterContainerView;
    private TextView nextReminderTimeText;
    private TextView nextReminderTitleText;
    private TextView nextReminderMetaText;
    private TextView taskSectionTitleText;
    private View refreshButton;
    private LinearLayout topAppBar;
    private View addFabButton;
    private Button activeFilterButton;
    private Button allFilterButton;
    private Button overdueFilterButton;
    private Button completedFilterButton;
    private Button notificationPermissionButton;
    private Button exactAlarmPermissionButton;
    private LinearLayout taskList;
    /** Nested scroll host for calendar/statistics/tasks bodies; range-select needs its scroll offset. */
    private NestedScrollView mainSectionNestedScrollView;
    private FrameLayout drawerLayer;
    private View drawerScrim;
    private View drawerPanel;
    private FrameLayout appRootContainer;
    private Snackbar snackbarView;
    private View bottomBarView;
    private FrameLayout filterSheetLayer;
    private View filterSheetScrim;
    private View filterSheetPanel;
    private LinearLayout filterSheetOptions;
    private TextView filterSheetTitleText;
    /** Hit region for swipe prev/next calendar period only (excluding day task list). */
    private final Rect calendarPeriodSwipeRect = new Rect();
    private View calendarModeToggleRow;
    /** Display order of root tasks on the task list (for multi-select range). */
    private final List<String> displayOrderTaskKeys = new ArrayList<>();
    private String selectionRangeAnchorKey;
    private float rangeSelectDownY = Float.NaN;
    private float rangeSelectDownX = Float.NaN;
    private boolean rangeSelectDragging;
    /** True when the current gesture's ACTION_DOWN landed on the scrollable task column. */
    private boolean rangeSelectDownInTaskListColumn;
    /** If the list scroll position moved during this gesture, do not arm range-drag (scroll wins). */
    private boolean rangeSelectSuppressedByScroll;
    private int rangeSelectScrollYBaseline;
    private String lastRangeHitTaskKey;
    private float rangeSelectLastPointerRawY = Float.NaN;
    private final Runnable rangeEdgeAutoScrollTick = new Runnable() {
        @Override
        public void run() {
            if (!rangeSelectDragging || Float.isNaN(rangeSelectLastPointerRawY)) {
                return;
            }
            NestedScrollView nsv = mainSectionNestedScrollView;
            if (nsv == null) {
                return;
            }
            Rect vis = new Rect();
            if (!nsv.getGlobalVisibleRect(vis)) {
                return;
            }
            int band = dp(100);
            float ry = rangeSelectLastPointerRawY;
            int dir = 0;
            if (ry <= vis.top + band) {
                dir = -1;
            } else if (ry >= vis.bottom - band) {
                dir = 1;
            }
            if (dir == 0) {
                return;
            }
            nsv.scrollBy(0, dir * dp(20));
            applyVerticalRangeSelectionAtRawY(ry);
            rangeEdgeAutoScrollHandler.postDelayed(this, 42);
        }
    };
    /** Horizontal fling/scroll on reminder-time rows (weaker thresholds; does not switch main tabs). */
    private boolean reminderQuickTabGestureActive;
    private float reminderQuickTabStartRawX;
    private float reminderQuickTabStartRawY;
    /** True after a calendar period swipe was applied once in the current DOWN–UP gesture. */
    private boolean reminderQuickTabConsumed;
    private GestureDetectorCompat mainHorizontalFlingDetector;
    private List<ObsidianTask> latestTasks = new ArrayList<>();
    private StatisticsReport latestStatisticsReport;
    private StatisticsFilters statisticsFilters = StatisticsFilters.defaults();
    private final Set<String> selectedTaskKeys = new LinkedHashSet<>();
    private final Set<String> expandedTaskKeys = new LinkedHashSet<>();
    private boolean statsGroupsExpanded;
    private boolean statsFilesExpanded;
    private boolean statsTagsExpanded;
    private YearMonth displayedCalendarMonth = YearMonth.now();
    private LocalDate selectedCalendarDate = LocalDate.now();
    private int calendarMode = CALENDAR_MODE_MONTH;
    private int selectedSection = SECTION_TASKS;
    private boolean drawerOpen;
    private boolean filterSheetOpen;
    private boolean showTaskSourceNames;
    private boolean renderedShowSourceOnMain;
    private final Handler noteRefreshHandler = new Handler(Looper.getMainLooper());
    private final Handler rangeEdgeAutoScrollHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService snapshotExecutor = Executors.newSingleThreadExecutor();
    private final Object snapshotLoadLock = new Object();
    private final AtomicInteger snapshotRequestId = new AtomicInteger(0);
    private volatile Future<?> runningSnapshotTask;
    private volatile int latestSnapshotRequestId;
    private volatile boolean pendingSnapshotReload;
    private volatile boolean pendingSnapshotForceRender;
    private volatile boolean snapshotCallbacksClosed;
    private final Runnable noteRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            refreshNoteIfChanged();
            noteRefreshHandler.postDelayed(this, FOREGROUND_REFRESH_INTERVAL_MS);
        }
    };
    private String renderedFingerprint;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemePreferences.apply(this);
        super.onCreate(savedInstanceState);

        ReminderScheduler.ensureNotificationChannel(this);

        try {
            TaskSourceManager.ensureReady(this);
        } catch (IOException exception) {
            ErrorLog.record(this, getString(R.string.main_init_source_error), exception);
        }

        noteUri = TaskSourceManager.getActiveSourceUri(this);

        buildUi();
        updateNotificationPermissionUi();
        updateExactAlarmPermissionUi();
        requestNotificationPermissionIfNeeded();

        if (noteUri == null) {
            NoteChangeMonitor.cancel(this);
            ReminderScheduler.cancelScheduled(this);
            setStatus(TaskSourceManager.getStorageMode(this) == TaskStorageMode.EXTERNAL_MARKDOWN_STORAGE
                    ? getString(R.string.main_status_connect_external_source)
                    : getString(R.string.main_status_internal_storage_open_failed));
            setNextReminder(null);
            renderEmptyState(TaskSourceManager.getStorageMode(this) == TaskStorageMode.EXTERNAL_MARKDOWN_STORAGE
                    ? getString(R.string.main_empty_after_external_source_select)
                    : getString(R.string.main_empty_retry_or_switch_source));
            showOnboardingIfNeeded();
        } else {
            readAndRenderNote();
            NoteChangeMonitor.ensureScheduled(this);
            showOnboardingIfNeeded();
        }

        handleLaunchIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (!drawerOpen && !filterSheetOpen && event != null) {
            mainFlingGesture().onTouchEvent(event);
        }
        boolean dispatched = super.dispatchTouchEvent(event);
        // Range selection runs after descendants so NestedScrollView scrollY reflects this motion event.
        if (taskList != null && event != null) {
            handleSelectionRangeMotion(event);
        }
        return dispatched;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (renderedShowSourceOnMain != UserPreferences.shouldShowSourceOnMain(this)) {
            buildUi();
            updateNotificationPermissionUi();
            updateExactAlarmPermissionUi();
        }
        if (exactAlarmPermissionButton != null) {
            updateExactAlarmPermissionUi();
        }
        noteUri = TaskSourceManager.getActiveSourceUri(this);
        if (noteUri != null) {
            if (refreshButton != null) {
                refreshButton.setEnabled(true);
            }
            updateActiveFilterButton();
            readAndRenderNote();
            startForegroundNotePolling();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopForegroundNotePolling();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopForegroundNotePolling();
        snapshotCallbacksClosed = true;
        synchronized (snapshotLoadLock) {
            pendingSnapshotReload = false;
            pendingSnapshotForceRender = false;
            if (runningSnapshotTask != null) {
                runningSnapshotTask.cancel(true);
                runningSnapshotTask = null;
            }
        }
        snapshotExecutor.shutdownNow();
    }

    @Override
    public void onBackPressed() {
        if (filterSheetOpen) {
            closeTaskFilterSheet();
            return;
        }
        if (drawerOpen) {
            closeDrawer();
            return;
        }
        if (isSelectionMode()) {
            exitSelectionMode();
            return;
        }
        if (selectedSection != SECTION_TASKS) {
            selectedSection = SECTION_TASKS;
            rebuildAndRenderCurrentSection();
            return;
        }
        super.onBackPressed();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_EDIT_TASK) {
            if (resultCode == RESULT_OK) {
                readAndRenderNote();
            }
            return;
        }

        if (requestCode == REQUEST_SOURCE_MANAGEMENT) {
            noteUri = TaskSourceManager.getActiveSourceUri(this);
            if (noteUri == null) {
                NoteChangeMonitor.cancel(this);
                ReminderScheduler.cancelScheduled(this);
                setStatus(getString(R.string.main_status_source_not_selected));
                setNextReminder(null);
                if (selectedSection == SECTION_CALENDAR) {
                    renderCalendar(new ArrayList<>());
                    return;
                }
                if (selectedSection == SECTION_STATS) {
                    renderStatistics(new ArrayList<>());
                    return;
                }
                renderEmptyState(getString(R.string.main_empty_after_source_select));
            } else {
                readAndRenderNote();
                NoteChangeMonitor.ensureScheduled(this);
            }
            return;
        }

        if (requestCode == REQUEST_ONBOARDING) {
            noteUri = TaskSourceManager.getActiveSourceUri(this);
            if (noteUri != null) {
                readAndRenderNote();
                NoteChangeMonitor.ensureScheduled(this);
            }
            return;
        }

        if (requestCode != REQUEST_OPEN_NOTE || resultCode != RESULT_OK || data == null) {
            return;
        }

        Uri selectedUri = data.getData();
        if (selectedUri == null) {
            return;
        }

        try {
            int persistableFlags = data.getFlags()
                    & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if (persistableFlags == 0) {
                persistableFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            }
            getContentResolver().takePersistableUriPermission(
                    selectedUri,
                    persistableFlags
            );
        } catch (SecurityException ignored) {
            // Some providers grant temporary read access only. The current session can still read it.
        }

        noteUri = selectedUri;
        NoteStore.saveNoteUri(this, selectedUri);
        TaskSourceManager.useExternalStorage(this);
        OnboardingPreferences.markCompleted(this);
        readAndRenderNote();
        NoteChangeMonitor.ensureScheduled(this);
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_NOTIFICATIONS) {
            return;
        }

        updateNotificationPermissionUi();
        if (hasNotificationPermission()) {
            if (noteUri == null) {
                setStatus(getString(R.string.main_status_notification_granted_pick_markdown));
            } else {
                readAndRenderNote();
                NoteChangeMonitor.ensureScheduled(this);
            }
        } else {
            ReminderScheduler.cancelScheduled(this);
            setStatus(getString(R.string.main_status_notification_denied));
            setNextReminder(null);
        }
    }

    private void buildLegacyUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(20));
        root.setBackgroundColor(getColor(R.color.background));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(getString(R.string.app_name));
        title.setTextColor(getColor(R.color.text_primary));
        RegstarUi.type(title, 28);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT
                , 1
        ));

        ImageButton settingsButton = new ImageButton(this);
        settingsButton.setImageResource(R.drawable.ic_settings);
        settingsButton.setContentDescription(getString(R.string.main_cd_settings));
        settingsButton.setBackgroundColor(Color.TRANSPARENT);
        settingsButton.setOnClickListener(view -> openSettings());
        header.addView(settingsButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        TextView subtitle = new TextView(this);
        subtitle.setText(getString(R.string.main_hero_subtitle));
        subtitle.setTextColor(getColor(R.color.text_secondary));
        RegstarUi.type(subtitle, 14);
        subtitle.setPadding(0, dp(8), 0, dp(16));
        root.addView(subtitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, 0, 0, dp(12));

        Button chooseButton = new Button(this);
        chooseButton.setText(R.string.choose_note);
        chooseButton.setAllCaps(false);
        chooseButton.setOnClickListener(view -> openNotePicker());
        actions.addView(chooseButton, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        Button legacyRefreshButton = new Button(this);
        legacyRefreshButton.setText(R.string.refresh_note);
        legacyRefreshButton.setAllCaps(false);
        legacyRefreshButton.setEnabled(noteUri != null);
        legacyRefreshButton.setOnClickListener(view -> readAndRenderNote());
        refreshButton = legacyRefreshButton;
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        refreshParams.setMargins(dp(10), 0, 0, 0);
        actions.addView(legacyRefreshButton, refreshParams);

        root.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        Button addTaskButton = new Button(this);
        addTaskButton.setText(getString(R.string.main_add_notification));
        addTaskButton.setAllCaps(false);
        addTaskButton.setOnClickListener(view -> openTaskEditor(null));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        addParams.setMargins(0, 0, 0, dp(12));
        root.addView(addTaskButton, addParams);

        activeFilterButton = new Button(this);
        activeFilterButton.setAllCaps(false);
        activeFilterButton.setOnClickListener(view -> {
            UserPreferences.setActiveOnly(this, !UserPreferences.isActiveOnly(this));
            updateActiveFilterButton();
            readAndRenderNote();
        });
        updateActiveFilterButton();
        LinearLayout.LayoutParams filterParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        filterParams.setMargins(0, 0, 0, dp(12));
        root.addView(activeFilterButton, filterParams);

        notificationPermissionButton = new Button(this);
        notificationPermissionButton.setText(getString(R.string.main_allow_notifications));
        notificationPermissionButton.setAllCaps(false);
        notificationPermissionButton.setOnClickListener(view -> requestNotificationPermission());
        LinearLayout.LayoutParams permissionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        permissionParams.setMargins(0, 0, 0, dp(12));
        root.addView(notificationPermissionButton, permissionParams);

        exactAlarmPermissionButton = new Button(this);
        exactAlarmPermissionButton.setText(getString(R.string.main_allow_exact_alarms));
        exactAlarmPermissionButton.setAllCaps(false);
        exactAlarmPermissionButton.setOnClickListener(view -> requestExactAlarmPermission());
        LinearLayout.LayoutParams exactAlarmParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        exactAlarmParams.setMargins(0, 0, 0, dp(12));
        root.addView(exactAlarmPermissionButton, exactAlarmParams);

        statusText = new TextView(this);
        statusText.setTextColor(getColor(R.color.text_secondary));
        RegstarUi.type(statusText, 14);
        statusText.setPadding(0, 0, 0, dp(8));
        root.addView(statusText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        nextReminderText = new TextView(this);
        nextReminderText.setTextColor(getColor(R.color.text_primary));
        RegstarUi.type(nextReminderText, 14);
        nextReminderText.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        nextReminderText.setPadding(0, 0, 0, dp(12));
        root.addView(nextReminderText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        taskList = new LinearLayout(this);
        taskList.setOrientation(LinearLayout.VERTICAL);
        root.addView(taskList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        ScrollView screenScroll = new ScrollView(this);
        screenScroll.setFillViewport(true);
        screenScroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        setContentView(screenScroll);
    }

    private void buildUi() {
        renderedShowSourceOnMain = UserPreferences.shouldShowSourceOnMain(this);
        sourceTitleText = null;
        sourceMetaText = null;
        sourceStatsText = null;
        sourceErrorText = null;
        sourceStatsRow = null;
        groupFilterRow = null;
        groupFilterContainerView = null;
        taskSectionTitleText = null;
        taskList = null;
        mainSectionNestedScrollView = null;
        topAppBar = null;
        addFabButton = null;
        nextReminderTimeText = null;
        nextReminderTitleText = null;
        nextReminderMetaText = null;
        nextReminderText = null;
        notificationPermissionButton = null;
        exactAlarmPermissionButton = null;
        drawerOpen = false;
        appRootContainer = null;
        snackbarView = null;
        filterSheetOpen = false;
        filterSheetLayer = null;
        filterSheetScrim = null;
        filterSheetPanel = null;
        filterSheetOptions = null;
        filterSheetTitleText = null;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(16));
        root.setBackgroundColor(getColor(R.color.background));

        root.addView(createTopAppBar(), fullWidth());
        if (selectedSection == SECTION_CALENDAR) {
            addCalendarScreenContent(root);
        } else if (selectedSection == SECTION_STATS) {
            addStatisticsScreenContent(root);
        } else {
            addTaskScreenContent(root);
        }

        NestedScrollView screenScroll = new NestedScrollView(this);
        mainSectionNestedScrollView = screenScroll;
        screenScroll.setFillViewport(true);
        screenScroll.setClipToPadding(false);
        screenScroll.addView(root, new NestedScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(getColor(R.color.background));
        frame.addView(screenScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        LinearLayout bottomOverlay = createBottomOverlay();
        FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM
        );
        frame.addView(bottomOverlay, bottomParams);

        FrameLayout appRoot = new FrameLayout(this);
        appRootContainer = appRoot;
        appRoot.addView(frame, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        appRoot.addView(createDrawerLayer(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        appRoot.addView(createTaskFilterSheetLayer(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        setContentView(appRoot);
        applyContentInsets(appRoot, root, screenScroll, bottomOverlay);
    }

    private LinearLayout createTopAppBar() {
        LinearLayout appBar = new LinearLayout(this);
        topAppBar = appBar;
        appBar.setOrientation(LinearLayout.HORIZONTAL);
        appBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        appBar.setPadding(0, 0, 0, dp(10));
        populateTopAppBar(appBar);
        return appBar;
    }

    private void refreshTopAppBar() {
        if (topAppBar == null) {
            return;
        }
        populateTopAppBar(topAppBar);
    }

    private void populateTopAppBar(LinearLayout appBar) {
        appBar.removeAllViews();
        if (selectedSection == SECTION_TASKS && isSelectionMode()) {
            populateSelectionTopAppBar(appBar);
            return;
        }
        populateDefaultTopAppBar(appBar);
    }

    private void populateDefaultTopAppBar(LinearLayout appBar) {
        ImageButton menuButton = createPlainIconButton(R.drawable.ic_menu, getString(R.string.main_cd_open_menu));
        menuButton.setOnClickListener(view -> openDrawer());
        appBar.addView(menuButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        String sectionTitle = selectedSection == SECTION_CALENDAR
                ? getString(R.string.main_calendar_title)
                : selectedSection == SECTION_STATS
                ? getString(R.string.stats_title)
                : getString(R.string.main_tasks_title);
        TextView title = createText(sectionTitle,
                selectedSection == SECTION_TASKS ? 19 : 21,
                R.color.text_primary,
                true);
        if (selectedSection == SECTION_TASKS) {
            taskSectionTitleText = title;
        }
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        titleParams.setMargins(dp(8), 0, dp(8), 0);
        appBar.addView(title, titleParams);

        ImageButton topRefreshButton = createPlainIconButton(R.drawable.ic_refresh, getString(R.string.main_cd_refresh));
        topRefreshButton.setEnabled(noteUri != null);
        topRefreshButton.setOnClickListener(view -> refreshFromTopBar());
        refreshButton = topRefreshButton;
        appBar.addView(topRefreshButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        appBar.addView(createTaskFilterButton(), new LinearLayout.LayoutParams(dp(48), dp(48)));
    }

    private void populateSelectionTopAppBar(LinearLayout appBar) {
        ImageButton closeButton = createPlainIconButton(R.drawable.ic_close, getString(R.string.main_cd_clear_selection));
        closeButton.setOnClickListener(view -> exitSelectionMode());
        appBar.addView(closeButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        TextView title = createText(getString(R.string.main_selected_count, selectedTaskKeys.size()),
                19,
                R.color.text_primary,
                true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        titleParams.setMargins(dp(8), 0, dp(8), 0);
        appBar.addView(title, titleParams);

        ImageButton doneButton = createPlainIconButton(R.drawable.ic_check, getString(R.string.common_done_mark));
        doneButton.setOnClickListener(view -> bulkMarkSelectedDone());
        appBar.addView(doneButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        ImageButton skipButton = createPlainIconButton(R.drawable.ic_skip, getString(R.string.common_skip));
        skipButton.setOnClickListener(view -> bulkSkipSelected());
        appBar.addView(skipButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        ImageButton snoozeButton = createPlainIconButton(R.drawable.ic_clock, getString(R.string.common_snooze));
        snoozeButton.setOnClickListener(view -> bulkSnoozeSelected());
        appBar.addView(snoozeButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        ImageButton deleteButton = createPlainIconButton(R.drawable.ic_delete, getString(R.string.main_cd_delete));
        deleteButton.setOnClickListener(view -> confirmBulkDeleteSelected());
        appBar.addView(deleteButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
    }

    private void addTaskScreenContent(LinearLayout root) {
        LinearLayout groupFilterContainer = new LinearLayout(this);
        groupFilterContainer.setOrientation(LinearLayout.HORIZONTAL);
        groupFilterContainer.setGravity(android.view.Gravity.CENTER_VERTICAL);
        groupFilterContainerView = groupFilterContainer;

        HorizontalScrollView groupScroll = new HorizontalScrollView(this);
        groupScroll.setHorizontalScrollBarEnabled(false);
        groupScroll.setVerticalScrollBarEnabled(false);
        groupFilterRow = new LinearLayout(this);
        groupFilterRow.setOrientation(LinearLayout.HORIZONTAL);
        groupScroll.addView(groupFilterRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        groupFilterContainer.addView(groupScroll, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        root.addView(groupFilterContainer, fullWidthWithBottomMargin());
        updateGroupFilterRow(new ArrayList<>());

        LinearLayout sourceCard = createSourceCard();
        if (noteUri == null || UserPreferences.shouldShowSourceOnMain(this)) {
            LinearLayout.LayoutParams sourceParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            sourceParams.setMargins(0, 0, 0, dp(12));
            root.addView(sourceCard, sourceParams);
        }

        notificationPermissionButton = createActionButton(getString(R.string.main_allow_notifications), true);
        notificationPermissionButton.setOnClickListener(view -> requestNotificationPermission());
        LinearLayout.LayoutParams permissionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48)
        );
        permissionParams.setMargins(0, 0, 0, dp(10));
        root.addView(notificationPermissionButton, permissionParams);

        exactAlarmPermissionButton = createActionButton(getString(R.string.main_allow_exact_alarms), false);
        exactAlarmPermissionButton.setOnClickListener(view -> requestExactAlarmPermission());
        LinearLayout.LayoutParams exactAlarmParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48)
        );
        exactAlarmParams.setMargins(0, 0, 0, dp(10));
        root.addView(exactAlarmPermissionButton, exactAlarmParams);

        taskList = new LinearLayout(this);
        taskList.setOrientation(LinearLayout.VERTICAL);
        taskList.setPadding(0, 0, 0, 0);
        taskList.setClipToPadding(false);
        root.addView(taskList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
    }

    private void addCalendarScreenContent(LinearLayout root) {
        LinearLayout groupFilterContainer = new LinearLayout(this);
        groupFilterContainer.setOrientation(LinearLayout.HORIZONTAL);
        groupFilterContainer.setGravity(android.view.Gravity.CENTER_VERTICAL);
        groupFilterContainerView = groupFilterContainer;

        HorizontalScrollView groupScroll = new HorizontalScrollView(this);
        groupScroll.setHorizontalScrollBarEnabled(false);

        groupFilterRow = new LinearLayout(this);
        groupFilterRow.setOrientation(LinearLayout.HORIZONTAL);
        groupScroll.addView(groupFilterRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        groupFilterContainer.addView(groupScroll, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));
        root.addView(groupFilterContainer, fullWidthWithBottomMargin());
        updateGroupFilterRow(new ArrayList<>());

        taskList = new LinearLayout(this);
        taskList.setOrientation(LinearLayout.VERTICAL);
        taskList.setPadding(0, 0, 0, 0);
        taskList.setClipToPadding(false);
        root.addView(taskList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
    }

    private void addStatisticsScreenContent(LinearLayout root) {
        taskList = new LinearLayout(this);
        taskList.setOrientation(LinearLayout.VERTICAL);
        taskList.setPadding(0, 0, 0, 0);
        taskList.setClipToPadding(false);
        root.addView(taskList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
    }

    private void rebuildAndRenderCurrentSection() {
        buildUi();
        updateNotificationPermissionUi();
        updateExactAlarmPermissionUi();
        if (noteUri == null) {
            setStatus(getString(R.string.main_file_not_selected));
            setNextReminder(null);
            if (selectedSection == SECTION_CALENDAR) {
                renderCalendar(new ArrayList<>());
            } else if (selectedSection == SECTION_STATS) {
                renderStatistics(new ArrayList<>());
            } else {
                renderEmptyState(getString(R.string.main_empty_choose_note));
            }
            return;
        }
        readAndRenderNote();
    }

    private Button createActionButton(String text, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        RegstarUi.type(button, 14);
        button.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        button.setTextColor(getColor(primary
                ? R.color.primary_button_text
                : R.color.secondary_button_text));
        button.setBackground(createRoundedBackground(
                getColor(primary ? R.color.primary_button_background : R.color.secondary_button_background),
                primary ? 0 : getColor(R.color.card_stroke),
                8
        ));
        RegstarUi.feedback(button);
        return button;
    }

    private ImageButton createIconButton(int iconRes, String description) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(iconRes);
        button.setContentDescription(description);
        button.setColorFilter(getColor(R.color.text_primary));
        button.setPadding(dp(10), dp(10), dp(10), dp(10));
        button.setBackground(createRoundedBackground(
                getColor(R.color.icon_button_background),
                0,
                8
        ));
        RegstarUi.feedback(button);
        return button;
    }

    private ImageButton createPlainIconButton(int iconRes, String description) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(iconRes);
        button.setContentDescription(description);
        button.setColorFilter(getColor(R.color.text_secondary));
        button.setPadding(dp(9), dp(9), dp(9), dp(9));
        button.setBackground(createRoundedBackground(Color.TRANSPARENT, 0, 8));
        RegstarUi.feedback(button);
        return button;
    }

    private Button createFabButton() {
        Button button = createActionButton("+", true);
        button.setTextSize(24);
        button.setMinHeight(0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(0, 0, 0, dp(2));
        button.setBackground(createCircleBackground(getColor(R.color.primary_button_background)));
        return button;
    }

    private LinearLayout createBottomOverlay() {
        LinearLayout overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setPadding(0, 0, 0, 0);

        if (selectedSection == SECTION_TASKS || selectedSection == SECTION_CALENDAR) {
            Button addFab = createFabButton();
            addFabButton = addFab;
            addFab.setOnClickListener(view -> {
                if (selectedSection == SECTION_CALENDAR) {
                    openTaskEditorForDate(selectedCalendarDate == null
                            ? LocalDate.now()
                            : selectedCalendarDate);
                } else {
                    openTaskEditor(null);
                }
            });
            LinearLayout.LayoutParams fabParams = new LinearLayout.LayoutParams(dp(48), dp(48));
            fabParams.gravity = android.view.Gravity.RIGHT;
            fabParams.setMargins(0, 0, dp(16), dp(10));
            overlay.addView(addFab, fabParams);
            updateFabVisibility();
        }

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBarView = bottomBar;
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bottomBar.setPadding(0, 0, 0, 0);
        bottomBar.setBackground(createRoundedBackground(
                getColor(R.color.card_background),
                0,
                0
        ));

        bottomBar.addView(createBottomNavItem(
                getString(R.string.main_tasks_title),
                R.drawable.ic_task_list,
                selectedSection == SECTION_TASKS,
                () -> {
                    if (selectedSection != SECTION_TASKS) {
                        selectedTaskKeys.clear();
                        selectedSection = SECTION_TASKS;
                        rebuildAndRenderCurrentSection();
                    }
                }
        ), new LinearLayout.LayoutParams(0, dp(60), 1));

        LinearLayout.LayoutParams calendarParams = new LinearLayout.LayoutParams(0, dp(60), 1);
        bottomBar.addView(createBottomNavItem(
                getString(R.string.main_calendar_title),
                R.drawable.ic_calendar,
                selectedSection == SECTION_CALENDAR,
                () -> {
                    if (selectedSection != SECTION_CALENDAR) {
                        selectedTaskKeys.clear();
                        selectedSection = SECTION_CALENDAR;
                        rebuildAndRenderCurrentSection();
                    }
                }
        ), calendarParams);

        LinearLayout.LayoutParams statsParams = new LinearLayout.LayoutParams(0, dp(60), 1);
        bottomBar.addView(createBottomNavItem(
                getString(R.string.stats_title),
                R.drawable.ic_stats,
                selectedSection == SECTION_STATS,
                () -> {
                    if (selectedSection != SECTION_STATS) {
                        selectedTaskKeys.clear();
                        selectedSection = SECTION_STATS;
                        rebuildAndRenderCurrentSection();
                    }
                }
        ), statsParams);

        overlay.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        return overlay;
    }

    private void applyContentInsets(
            FrameLayout appRoot,
            LinearLayout contentRoot,
            View scrollingSurface,
            LinearLayout bottomOverlay
    ) {
        final int horizontalPadding = dp(16);
        final int topPadding = dp(6);
        final int bottomPadding = dp(16);

        Runnable applyInsets = () -> {
            WindowInsets insets = appRoot.getRootWindowInsets();
            // The decor may already have reserved the navigation bar (e.g. Android 10).
            int[] position = new int[2];
            appRoot.getLocationInWindow(position);
            int reserved = Math.max(0, appRoot.getRootView().getHeight()
                    - position[1] - appRoot.getHeight());
            int bottomInset = insets == null ? 0
                    : Math.max(0, insets.getSystemWindowInsetBottom() - reserved);
            int overlayHeight = Math.max(0, bottomOverlay.getHeight() - bottomOverlay.getPaddingBottom());

            contentRoot.setPadding(
                    horizontalPadding,
                    topPadding,
                    horizontalPadding,
                    bottomPadding + overlayHeight + bottomInset + dp(10)
            );
            if (scrollingSurface instanceof ViewGroup) {
                ((ViewGroup) scrollingSurface).setClipToPadding(false);
            }
            bottomOverlay.setPadding(0, 0, 0, bottomInset);
        };

        appRoot.setOnApplyWindowInsetsListener((view, insets) -> {
            applyInsets.run();
            return insets;
        });
        bottomOverlay.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> applyInsets.run());
        appRoot.post(() -> {
            applyInsets.run();
            appRoot.requestApplyInsets();
        });
    }

    private LinearLayout createBottomNavItem(
            String text,
            int iconRes,
            boolean selected,
            Runnable action
    ) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(android.view.Gravity.CENTER);
        item.setClickable(true);
        item.setPadding(dp(4), 0, dp(4), 0);
        item.setSelected(selected);
        RegstarUi.feedback(item);
        item.setBackground(createRoundedBackground(
                getColor(selected ? R.color.chip_selected_background : R.color.card_background),
                0,
                0
        ));
        item.setOnClickListener(view -> action.run());

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(getColor(selected ? R.color.accent : R.color.text_secondary));
        item.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));

        TextView label = createText(
                text,
                12,
                selected ? R.color.chip_selected_text : R.color.text_secondary,
                selected
        );
        label.setSingleLine(true);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        labelParams.setMargins(0, dp(4), 0, 0);
        item.addView(label, labelParams);
        return item;
    }

    private FrameLayout createDrawerLayer() {
        int drawerWidth = dp(308);

        drawerLayer = new FrameLayout(this);
        drawerLayer.setVisibility(View.GONE);

        drawerScrim = new View(this);
        drawerScrim.setBackgroundColor(Color.argb(110, 0, 0, 0));
        drawerScrim.setAlpha(0f);
        drawerScrim.setOnClickListener(view -> closeDrawer());
        drawerLayer.addView(drawerScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(18), dp(14), dp(14));
        panel.setBackground(createRightRoundedBackground(getColor(R.color.card_background), 24));
        panel.setTranslationX(-drawerWidth);

        panel.addView(createDrawerHeader(), fullWidthWithBottomMargin());

        panel.addView(createDrawerItem(
                R.drawable.ic_task_list,
                getString(R.string.main_tasks_title),
                selectedSection == SECTION_TASKS,
                () -> {
                    closeDrawer();
                    if (selectedSection != SECTION_TASKS) {
                        selectedTaskKeys.clear();
                        selectedSection = SECTION_TASKS;
                        rebuildAndRenderCurrentSection();
                    }
                }
        ));
        panel.addView(createDrawerItem(
                R.drawable.ic_calendar,
                getString(R.string.main_calendar_title),
                selectedSection == SECTION_CALENDAR,
                () -> {
                    closeDrawer();
                    if (selectedSection != SECTION_CALENDAR) {
                        selectedTaskKeys.clear();
                        selectedSection = SECTION_CALENDAR;
                        rebuildAndRenderCurrentSection();
                    }
                }
        ));
        panel.addView(createDrawerItem(
                R.drawable.ic_stats,
                getString(R.string.stats_title),
                selectedSection == SECTION_STATS,
                () -> {
                    closeDrawer();
                    if (selectedSection != SECTION_STATS) {
                        selectedTaskKeys.clear();
                        selectedSection = SECTION_STATS;
                        rebuildAndRenderCurrentSection();
                    }
                }
        ));
        panel.addView(createDrawerItem(
                R.drawable.ic_file,
                getString(R.string.main_nav_sources),
                false,
                () -> {
                    closeDrawer();
                    openSourceManagement();
                }
        ));
        panel.addView(createDrawerItem(
                R.drawable.ic_settings,
                getString(R.string.main_nav_settings),
                false,
                () -> {
                    closeDrawer();
                    openSettings();
                }
        ));
        panel.addView(createDrawerItem(
                R.drawable.ic_help,
                getString(R.string.main_nav_help),
                false,
                () -> {
                    closeDrawer();
                    openHelp();
                }
        ));
        panel.addView(createDrawerItem(
                R.drawable.ic_info,
                getString(R.string.main_nav_about),
                false,
                () -> {
                    closeDrawer();
                    openAbout();
                }
        ));
        panel.addView(createDrawerItem(
                R.drawable.ic_edit,
                getString(R.string.main_nav_feedback),
                false,
                () -> {
                    closeDrawer();
                    openFeedback();
                }
        ));

        View spacer = new View(this);
        panel.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1
        ));
        panel.addView(createDrawerFooter(), fullWidth());

        drawerPanel = panel;
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                drawerWidth,
                ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.Gravity.LEFT
        );
        drawerLayer.addView(panel, panelParams);
        return drawerLayer;
    }

    private LinearLayout createDrawerHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(6), dp(8), dp(8));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_drawer_transparent);
        header.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = createText(getString(R.string.app_name), 20, R.color.text_primary, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title, fullWidth());

        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        textParams.setMargins(dp(12), 0, 0, 0);
        header.addView(texts, textParams);
        return header;
    }

    private TextView createDrawerFooter() {
        TextView footer = createText("v" + appVersionName(), 12, R.color.text_secondary, false);
        footer.setGravity(android.view.Gravity.CENTER);
        footer.setPadding(0, dp(10), 0, dp(2));
        return footer;
    }

    private String appVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception exception) {
            return "1.1.0";
        }
    }

    private LinearLayout createDrawerItem(
            int iconRes,
            String title,
            boolean selected,
            Runnable action
    ) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        row.setBackground(createRoundedBackground(
                getColor(selected ? R.color.chip_selected_background : android.R.color.transparent),
                0,
                24
        ));
        row.setOnClickListener(view -> action.run());

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(getColor(selected ? R.color.chip_selected_text : R.color.text_secondary));
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = createText(title,
                15,
                selected ? R.color.chip_selected_text : R.color.text_primary,
                selected);
        textColumn.addView(titleView, fullWidth());

        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        textParams.setMargins(dp(12), 0, 0, 0);
        row.addView(textColumn, textParams);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(50)
        );
        rowParams.setMargins(0, dp(2), 0, dp(4));
        row.setLayoutParams(rowParams);
        return row;
    }

    private void openDrawer() {
        if (drawerLayer == null || drawerPanel == null) {
            return;
        }
        drawerOpen = true;
        drawerLayer.setVisibility(View.VISIBLE);
        drawerScrim.animate().alpha(1f).setDuration(160L).start();
        drawerPanel.animate().translationX(0).setDuration(180L).start();
    }

    private void closeDrawer() {
        if (drawerLayer == null || drawerPanel == null) {
            return;
        }
        drawerOpen = false;
        int drawerWidth = drawerPanel.getWidth() == 0 ? dp(308) : drawerPanel.getWidth();
        drawerScrim.animate().alpha(0f).setDuration(140L).start();
        drawerPanel.animate()
                .translationX(-drawerWidth)
                .setDuration(170L)
                .withEndAction(() -> {
                    if (!drawerOpen && drawerLayer != null) {
                        drawerLayer.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private FrameLayout createTaskFilterSheetLayer() {
        filterSheetLayer = new FrameLayout(this);
        filterSheetLayer.setVisibility(View.GONE);

        filterSheetScrim = new View(this);
        filterSheetScrim.setBackgroundColor(Color.argb(120, 0, 0, 0));
        filterSheetScrim.setAlpha(0f);
        filterSheetScrim.setOnClickListener(view -> closeTaskFilterSheet());
        filterSheetLayer.addView(filterSheetScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(10), dp(16), dp(18));
        panel.setBackground(createTopRoundedBackground(getColor(R.color.card_background), 0, 24));
        panel.setTranslationY(dp(360));

        View handle = new View(this);
        handle.setBackground(createRoundedBackground(getColor(R.color.card_stroke), 0, 4));
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(42), dp(4));
        handleParams.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        handleParams.setMargins(0, 0, 0, dp(14));
        panel.addView(handle, handleParams);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);

        filterSheetTitleText = createText(
                selectedSection == SECTION_STATS
                        ? getString(R.string.stats_filter_title)
                        : getString(R.string.main_filter_title),
                18,
                R.color.text_primary,
                true
        );
        header.addView(filterSheetTitleText, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        ImageButton closeButton = createPlainIconButton(
                R.drawable.ic_close,
                selectedSection == SECTION_STATS
                        ? getString(R.string.stats_filter_close)
                        : getString(R.string.main_filter_close)
        );
        closeButton.setOnClickListener(view -> closeTaskFilterSheet());
        header.addView(closeButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(header, fullWidth());

        filterSheetOptions = new LinearLayout(this);
        filterSheetOptions.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams optionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        optionsParams.setMargins(0, dp(10), 0, 0);
        panel.addView(filterSheetOptions, optionsParams);
        populateTaskFilterSheetOptions();

        filterSheetPanel = panel;
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM
        );
        filterSheetLayer.addView(panel, panelParams);
        return filterSheetLayer;
    }

    private void openTaskFilterSheet() {
        if (filterSheetLayer == null || filterSheetPanel == null) {
            return;
        }
        if (drawerOpen) {
            closeDrawer();
        }
        filterSheetOpen = true;
        populateTaskFilterSheetOptions();
        filterSheetLayer.setVisibility(View.VISIBLE);
        filterSheetScrim.setAlpha(0f);
        filterSheetPanel.post(() -> {
            int sheetHeight = filterSheetPanel.getHeight() == 0 ? dp(360) : filterSheetPanel.getHeight();
            filterSheetPanel.setTranslationY(sheetHeight);
            filterSheetScrim.animate().alpha(1f).setDuration(150L).start();
            filterSheetPanel.animate().translationY(0f).setDuration(190L).start();
        });
    }

    private void closeTaskFilterSheet() {
        if (filterSheetLayer == null || filterSheetPanel == null) {
            return;
        }
        filterSheetOpen = false;
        int sheetHeight = filterSheetPanel.getHeight() == 0 ? dp(360) : filterSheetPanel.getHeight();
        filterSheetScrim.animate().alpha(0f).setDuration(130L).start();
        filterSheetPanel.animate()
                .translationY(sheetHeight)
                .setDuration(170L)
                .withEndAction(() -> {
                    if (!filterSheetOpen && filterSheetLayer != null) {
                        filterSheetLayer.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private void populateTaskFilterSheetOptions() {
        if (filterSheetOptions == null) {
            return;
        }
        filterSheetOptions.removeAllViews();
        if (selectedSection == SECTION_STATS) {
            populateStatisticsFilterSheetOptions();
            return;
        }
        addTaskFilterSheetItem(UserPreferences.FILTER_ALL, getString(R.string.filter_all));
        addTaskFilterSheetItem(UserPreferences.FILTER_ACTIVE, getString(R.string.filter_active));
        addTaskFilterSheetItem(UserPreferences.FILTER_OVERDUE, getString(R.string.filter_overdue));
        addTaskFilterSheetItem(UserPreferences.FILTER_COMPLETED, getString(R.string.filter_completed));
        addTaskFilterSheetItem(UserPreferences.FILTER_SKIPPED, getString(R.string.filter_skipped));
    }

    private void addTaskFilterSheetItem(String filter, String label) {
        boolean selected = Objects.equals(UserPreferences.getTaskFilter(this), filter);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setPadding(dp(14), 0, dp(12), 0);
        row.setBackground(createRoundedBackground(
                getColor(selected ? R.color.chip_selected_background : R.color.card_background),
                0,
                10
        ));
        row.setOnClickListener(view -> {
            UserPreferences.setTaskFilter(this, filter);
            updateActiveFilterButton();
            updateTaskSectionHeader(0);
            closeTaskFilterSheet();
            readAndRenderNote();
        });

        TextView text = createText(
                label,
                15,
                selected ? R.color.chip_selected_text : R.color.text_primary,
                selected
        );
        row.addView(text, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        ImageView checkIcon = new ImageView(this);
        checkIcon.setImageResource(R.drawable.ic_check);
        checkIcon.setColorFilter(getColor(R.color.chip_selected_text));
        checkIcon.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        row.addView(checkIcon, new LinearLayout.LayoutParams(dp(22), dp(22)));

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(52)
        );
        rowParams.setMargins(0, dp(2), 0, dp(2));
        filterSheetOptions.addView(row, rowParams);
    }

    private void populateStatisticsFilterSheetOptions() {
        StatisticsReport report = statisticsReportForUi();
        if (report == null) {
            return;
        }

        LinearLayout resetRow = new LinearLayout(this);
        resetRow.setOrientation(LinearLayout.HORIZONTAL);
        resetRow.setGravity(android.view.Gravity.RIGHT | android.view.Gravity.CENTER_VERTICAL);

        Button resetButton = createActionButton(getString(R.string.stats_filter_reset), false);
        resetButton.setOnClickListener(view -> {
            statisticsFilters = statisticsFilters.clearDimensions();
            resetStatisticsBreakdownExpansion();
            closeTaskFilterSheet();
            renderStatistics(latestTasks);
        });
        resetRow.addView(resetButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(40)
        ));
        filterSheetOptions.addView(resetRow, fullWidthWithBottomMargin(dp(6)));

        addStatisticsFilterSection(
                getString(R.string.stats_filter_group),
                statisticsFilters.getGroup(),
                getString(R.string.stats_filter_all_groups),
                report.getAvailableGroups(),
                value -> {
                    statisticsFilters = statisticsFilters.withGroup(value);
                    resetStatisticsBreakdownExpansion();
                    closeTaskFilterSheet();
                    renderStatistics(latestTasks);
                }
        );
        addStatisticsFilterSection(
                getString(R.string.stats_filter_tag),
                statisticsFilters.getTag(),
                getString(R.string.stats_filter_all_tags),
                report.getAvailableTags(),
                value -> {
                    statisticsFilters = statisticsFilters.withTag(value);
                    resetStatisticsBreakdownExpansion();
                    closeTaskFilterSheet();
                    renderStatistics(latestTasks);
                }
        );
        addStatisticsFilterSection(
                getString(R.string.stats_filter_source),
                statisticsFilters.getSourceName(),
                getString(R.string.stats_filter_all_sources),
                report.getAvailableSources(),
                value -> {
                    statisticsFilters = statisticsFilters.withSourceName(value);
                    resetStatisticsBreakdownExpansion();
                    closeTaskFilterSheet();
                    renderStatistics(latestTasks);
                }
        );
    }

    private void addStatisticsFilterSection(
            String title,
            String selectedValue,
            String allLabel,
            List<String> values,
            StatisticsFilterValueHandler handler
    ) {
        TextView sectionTitle = createText(title, 13, R.color.text_secondary, true);
        filterSheetOptions.addView(sectionTitle, fullWidthWithTopMargin(dp(8)));

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        addStatisticsFilterChip(row, allLabel, selectedValue.isEmpty(), () -> handler.onValueSelected(""));
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            addStatisticsFilterChip(row, value, value.equals(selectedValue), () -> handler.onValueSelected(value));
        }
        filterSheetOptions.addView(scroll, fullWidthWithTopMargin(dp(6)));
    }

    private void addStatisticsFilterChip(
            LinearLayout row,
            String label,
            boolean selected,
            Runnable action
    ) {
        Button chip = new Button(this);
        chip.setText(label);
        chip.setAllCaps(false);
        chip.setSingleLine(true);
        RegstarUi.type(chip, 12);
        chip.setMinHeight(0);
        chip.setMinWidth(0);
        chip.setMinimumWidth(0);
        chip.setPadding(dp(14), 0, dp(14), 0);
        styleFilterChip(chip, selected);
        chip.setOnClickListener(view -> action.run());

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(36)
        );
        if (row.getChildCount() > 0) {
            params.setMargins(dp(6), 0, 0, 0);
        }
        row.addView(chip, params);
    }

    private void resetStatisticsBreakdownExpansion() {
        statsGroupsExpanded = false;
        statsFilesExpanded = false;
        statsTagsExpanded = false;
    }

    private StatisticsReport statisticsReportForUi() {
        if (latestStatisticsReport != null
                && latestStatisticsReport.getFilters().getPeriod() == statisticsFilters.getPeriod()
                && Objects.equals(latestStatisticsReport.getFilters().getGroup(), statisticsFilters.getGroup())
                && Objects.equals(latestStatisticsReport.getFilters().getTag(), statisticsFilters.getTag())
                && Objects.equals(latestStatisticsReport.getFilters().getSourceName(), statisticsFilters.getSourceName())) {
            return latestStatisticsReport;
        }
        return StatisticsRepository.buildReport(
                this,
                latestTasks,
                statisticsFilters,
                LocalDateTime.now()
        );
    }

    private interface StatisticsFilterValueHandler {
        void onValueSelected(String value);
    }

    private void openAbout() {
        startActivity(new Intent(this, AboutActivity.class));
    }

    private LinearLayout createSourceCard() {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setOnClickListener(view -> openSourceManagement());

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        ImageView fileIcon = new ImageView(this);
        fileIcon.setImageResource(R.drawable.ic_file);
        fileIcon.setColorFilter(getColor(R.color.text_secondary));
        row.addView(fileIcon, new LinearLayout.LayoutParams(dp(28), dp(28)));

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        sourceTitleText = createText(getString(R.string.source_title), 15, R.color.text_primary, true);
        sourceMetaText = createText(getString(R.string.source_not_selected), 13, R.color.text_secondary, false);
        sourceTitleText.setSingleLine(true);
        sourceTitleText.setEllipsize(TextUtils.TruncateAt.END);
        sourceMetaText.setSingleLine(true);
        sourceMetaText.setEllipsize(TextUtils.TruncateAt.END);
        textColumn.addView(sourceTitleText, fullWidth());
        textColumn.addView(sourceMetaText, fullWidthWithTopMargin(dp(2)));
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        textParams.setMargins(dp(12), 0, dp(8), 0);
        row.addView(textColumn, textParams);

        ImageButton manageButton = createPlainIconButton(R.drawable.ic_settings, getString(R.string.main_manage_sources));
        manageButton.setOnClickListener(view -> openSourceManagement());
        row.addView(manageButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_chevron_right);
        chevron.setColorFilter(getColor(R.color.text_secondary));
        row.addView(chevron, new LinearLayout.LayoutParams(dp(24), dp(24)));
        card.addView(row, fullWidth());

        sourceStatsRow = new LinearLayout(this);
        sourceStatsText = createText("", 13, R.color.text_secondary, false);
        sourceStatsText.setVisibility(View.GONE);
        sourceErrorText = createText("", 13, R.color.error_text, false);
        sourceErrorText.setVisibility(View.GONE);
        card.addView(sourceErrorText, fullWidthWithTopMargin(dp(8)));
        statusText = sourceMetaText;
        return card;
    }

    private LinearLayout createCalendarYearGrid(Map<LocalDate, List<TaskVisibleOccurrence>> tasksByDate) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);

        Map<YearMonth, CalendarTaskSummary> monthSummaries = summarizeTasksByMonth(tasksByDate);
        int year = displayedCalendarMonth.getYear();
        for (int rowIndex = 0; rowIndex < 6; rowIndex++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int column = 0; column < 2; column++) {
                int month = rowIndex * 2 + column + 1;
                YearMonth yearMonth = YearMonth.of(year, month);
                CalendarTaskSummary summary = monthSummaries.get(yearMonth);
                if (summary == null) {
                    summary = new CalendarTaskSummary();
                }

                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0,
                        dp(164),
                        1
                );
                if (column > 0) {
                    params.setMargins(dp(8), 0, 0, 0);
                }
                row.addView(createYearMonthCard(yearMonth, summary), params);
            }

            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (rowIndex > 0) {
                rowParams.setMargins(0, dp(8), 0, 0);
            }
            grid.addView(row, rowParams);
        }
        return grid;
    }

    private LinearLayout createYearMonthCard(YearMonth month, CalendarTaskSummary summary) {
        boolean currentMonth = YearMonth.now().equals(month);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setClickable(true);
        card.setBackground(createRoundedBackground(
                getColor(currentMonth ? R.color.calendar_today_background : R.color.card_background),
                currentMonth ? getColor(R.color.chip_selected_stroke) : getColor(R.color.card_stroke),
                8
        ));
        card.setOnClickListener(view -> openMonthFromYear(month));

        TextView title = createText(capitalize(CALENDAR_MONTH_NAME_FORMAT.format(month.atDay(1))),
                15,
                R.color.text_primary,
                true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title, fullWidth());

        TextView total = createText(summary.totalTaskCount + " " + taskCountWord(summary.totalTaskCount),
                13,
                summary.totalTaskCount > 0 ? R.color.text_primary : R.color.text_secondary,
                summary.totalTaskCount > 0);
        card.addView(total, fullWidthWithTopMargin(dp(5)));

        card.addView(createYearStatusLine(getString(R.string.status_completed_short), summary.completedCount,
                R.color.calendar_indicator_completed), fullWidthWithTopMargin(dp(8)));
        card.addView(createYearStatusLine(getString(R.string.status_active_short), summary.activeCount,
                R.color.calendar_indicator_active), fullWidthWithTopMargin(dp(4)));
        card.addView(createYearStatusLine(getString(R.string.status_skipped_short), summary.skippedCount,
                R.color.calendar_indicator_skipped), fullWidthWithTopMargin(dp(4)));
        card.addView(createYearStatusLine(getString(R.string.status_overdue_short), summary.overdueCount,
                R.color.calendar_indicator_overdue), fullWidthWithTopMargin(dp(4)));
        return card;
    }

    private LinearLayout createYearStatusLine(String label, int count, int colorRes) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        View dot = new View(this);
        dot.setBackground(createCircleBackground(getColor(count > 0
                ? colorRes
                : R.color.calendar_indicator_inactive)));
        row.addView(dot, new LinearLayout.LayoutParams(dp(7), dp(7)));

        TextView text = createText(count + " " + label,
                12,
                count > 0 ? R.color.text_primary : R.color.text_secondary,
                false);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        textParams.setMargins(dp(7), 0, 0, 0);
        row.addView(text, textParams);
        return row;
    }

    private LinearLayout createCalendarYearEmptyState() {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView title = createText(getString(R.string.main_calendar_year_empty_title), 15, R.color.text_primary, true);
        title.setGravity(android.view.Gravity.CENTER);
        card.addView(title, fullWidth());

        TextView body = createText(getString(R.string.main_calendar_year_empty_body),
                13,
                R.color.text_secondary,
                false);
        body.setGravity(android.view.Gravity.CENTER);
        body.setPadding(0, dp(5), 0, 0);
        card.addView(body, fullWidth());
        return card;
    }

    private Button createFilterChip(String text, String filter) {
        Button chip = new Button(this);
        chip.setText(text);
        chip.setAllCaps(false);
        RegstarUi.type(chip, 12);
        chip.setSingleLine(true);
        chip.setMinHeight(0);
        chip.setMinWidth(0);
        chip.setMinimumWidth(0);
        chip.setPadding(dp(14), 0, dp(14), 0);
        chip.setOnClickListener(view -> {
            UserPreferences.setTaskFilter(this, filter);
            updateActiveFilterButton();
            readAndRenderNote();
        });
        return chip;
    }

    private ImageButton createTaskFilterButton() {
        ImageButton filterButton = createPlainIconButton(
                R.drawable.ic_filter_list,
                selectedSection == SECTION_STATS
                        ? getString(R.string.stats_filter_title)
                        : getString(R.string.main_cd_filter_tasks)
        );
        filterButton.setOnClickListener(view -> openTaskFilterSheet());
        return filterButton;
    }

    private void updateTaskSectionHeader(int visibleCount) {
        if (taskSectionTitleText == null) {
            return;
        }
        String filterLabel = UserPreferences.getTaskFilterLabel(this);
        taskSectionTitleText.setText(UserPreferences.FILTER_ALL.equals(UserPreferences.getTaskFilter(this))
                ? getString(R.string.main_tasks_title)
                : getString(R.string.main_tasks_with_filter, getString(R.string.main_tasks_title), capitalize(filterLabel)));
    }

    private void addChip(LinearLayout row, Button chip, int leftMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(38)
        );
        params.setMargins(leftMargin, 0, 0, 0);
        row.addView(chip, params);
    }

    private TextView createInfoChip(String text) {
        TextView chip = createText(text, 12, R.color.chip_text, false);
        chip.setSingleLine(true);
        chip.setGravity(android.view.Gravity.CENTER);
        chip.setClickable(false);
        chip.setFocusable(false);
        chip.setSoundEffectsEnabled(false);
        chip.setPadding(dp(8), 0, dp(8), 0);
        chip.setBackground(createStatisticsInnerSurfaceBackground());
        return chip;
    }

    private GradientDrawable createStatisticsInnerSurfaceBackground() {
        return createRoundedBackground(
                getColor(R.color.background),
                getColor(R.color.card_stroke),
                8
        );
    }

    private void addInfoChip(LinearLayout row, String text, int leftMargin) {
        TextView chip = createInfoChip(text);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(30)
        );
        params.setMargins(leftMargin, 0, 0, 0);
        row.addView(chip, params);
    }

    private LinearLayout createCardContainer() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(createCardBackground());
        return card;
    }

    private TextView createText(String text, int sizeSp, int colorRes, boolean bold) {
        TextView textView = new TextView(this);
        textView.setText(text);
        RegstarUi.type(textView, sizeSp);
        textView.setTextColor(getColor(colorRes));
        textView.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return textView;
    }

    private void showSnackbar(String message, String actionLabel, Runnable action) {
        String resolvedMessage = (message == null || message.trim().isEmpty())
                ? getString(R.string.main_operation_completed)
                : message;
        if (appRootContainer == null) {
            Toast.makeText(this, resolvedMessage, Toast.LENGTH_LONG).show();
            return;
        }
        hideSnackbar();

        Snackbar snackbar = Snackbar.make(appRootContainer, resolvedMessage, Snackbar.LENGTH_LONG);
        snackbar.setBackgroundTint(getColor(R.color.secondary_button_background));
        snackbar.setTextColor(getColor(R.color.text_primary));
        snackbar.setActionTextColor(getColor(R.color.accent));
        View anchor = snackbarAnchorView();
        if (anchor != null) {
            snackbar.setAnchorView(anchor);
        }
        if (actionLabel != null && action != null) {
            snackbar.setAction(actionLabel, view -> action.run());
        }
        snackbar.addCallback(new Snackbar.Callback() {
            @Override
            public void onDismissed(Snackbar transientBottomBar, int event) {
                if (snackbarView == transientBottomBar) {
                    snackbarView = null;
                }
            }
        });
        snackbarView = snackbar;
        snackbar.show();
    }

    private void hideSnackbar() {
        if (snackbarView != null) {
            snackbarView.dismiss();
        }
        snackbarView = null;
    }

    private View snackbarAnchorView() {
        if (addFabButton != null && addFabButton.getVisibility() == View.VISIBLE) {
            return addFabButton;
        }
        if (bottomBarView != null) {
            return bottomBarView;
        }
        return appRootContainer;
    }

    private void refreshFromTopBar() {
        requestSnapshotLoad(true);
        showSnackbar(getString(R.string.main_source_updated), null, null);
    }

    /** Stops NestedScrollView from stealing vertical gestures on nested rows (e.g. subtasks). */
    private void propagateAncestorDisallowIntercept(View from, boolean disallow) {
        if (from == null) {
            return;
        }
        for (ViewParent p = from.getParent(); p != null; p = p.getParent()) {
            p.requestDisallowInterceptTouchEvent(disallow);
            if (p instanceof NestedScrollView) {
                break;
            }
        }
    }

    private GestureDetectorCompat mainFlingGesture() {
        if (mainHorizontalFlingDetector == null) {
            mainHorizontalFlingDetector = new GestureDetectorCompat(
                    this,
                    new GestureDetector.SimpleOnGestureListener() {
                        @Override
                        public boolean onDown(MotionEvent e) {
                            reminderQuickTabConsumed = false;
                            reminderQuickTabGestureActive = !drawerOpen && !filterSheetOpen && !isSelectionMode()
                                    && touchesReminderQuickSwipeZone(e);
                            reminderQuickTabStartRawX = e.getRawX();
                            reminderQuickTabStartRawY = e.getRawY();
                            return true;
                        }

                        @Override
                        public boolean onScroll(
                                MotionEvent e1,
                                MotionEvent e2,
                                float distanceX,
                                float distanceY
                        ) {
                            if (reminderQuickTabConsumed || !reminderQuickTabGestureActive) {
                                return false;
                            }
                            if (drawerOpen || filterSheetOpen || isSelectionMode()) {
                                return false;
                            }
                            if (Math.abs(distanceY) > Math.abs(distanceX) * 1.25f) {
                                reminderQuickTabGestureActive = false;
                                return false;
                            }
                            if (e2 == null) {
                                return false;
                            }
                            float span = e2.getRawX() - reminderQuickTabStartRawX;
                            if (Math.abs(span) < dp(38)) {
                                return false;
                            }
                            if (applyMainOrCalendarHorizontalSwipe(span < 0f)) {
                                reminderQuickTabConsumed = true;
                            }
                            return false;
                        }

                        @Override
                        public boolean onFling(
                                MotionEvent e1,
                                MotionEvent e2,
                                float velocityX,
                                float velocityY
                        ) {
                            return maybeHandleHorizontalFlingNavigation(e1, e2, velocityX, velocityY);
                        }
                    });
        }
        return mainHorizontalFlingDetector;
    }

    /** @return true when a calendar period transition was invoked (main tabs are not switched by horizontal swipe). */
    private boolean applyMainOrCalendarHorizontalSwipe(boolean fingerMovedLeft) {
        if (selectedSection == SECTION_CALENDAR) {
            if (touchesCalendarSwipeExclusionRaw(reminderQuickTabStartRawX, reminderQuickTabStartRawY)) {
                return false;
            }
            if (!calendarPeriodSwipeRect.isEmpty()
                    && calendarPeriodSwipeRect.contains(
                            (int) reminderQuickTabStartRawX,
                            (int) reminderQuickTabStartRawY)) {
                moveCalendarPeriod(fingerMovedLeft ? 1 : -1);
                return true;
            }
        }
        return false;
    }

    /** @return unused; GestureDetector ignores return here for our dispatch pattern */
    private boolean maybeHandleHorizontalFlingNavigation(
            MotionEvent e1,
            MotionEvent e2,
            float velocityX,
            float velocityY
    ) {
        if (e1 == null || e2 == null) {
            return false;
        }
        if (drawerOpen || filterSheetOpen || isSelectionMode() || reminderQuickTabConsumed) {
            return false;
        }
        float dx = e2.getRawX() - e1.getRawX();
        float dy = e2.getRawY() - e1.getRawY();
        boolean reminderStart = touchesReminderQuickSwipeZone(e1);
        float minVel = reminderStart ? 420f : 1100f;
        float minDx = reminderStart ? dp(28) : dp(76);
        float velRatio = reminderStart ? 1.08f : 1.28f;
        if (Math.abs(velocityX) < minVel
                || Math.abs(velocityX) < Math.abs(velocityY) * velRatio
                || Math.abs(dx) < minDx) {
            return false;
        }
        if (applyMainOrCalendarHorizontalSwipe(velocityX < 0f)) {
            reminderQuickTabConsumed = true;
        }
        return false;
    }

    private boolean touchesReminderQuickSwipeZone(MotionEvent event) {
        return event != null && taskList != null
                && quickTabSwipeSubtreeContainsRaw(taskList, event.getRawX(), event.getRawY());
    }

    private static boolean quickTabSwipeSubtreeContainsRaw(View node, float rawX, float rawY) {
        if (node.getVisibility() != View.VISIBLE) {
            return false;
        }
        Rect r = new Rect();
        if (!node.getGlobalVisibleRect(r) || !r.contains((int) rawX, (int) rawY)) {
            return false;
        }
        if (Boolean.TRUE.equals(node.getTag(R.id.tag_reminder_quick_tab_swipe))) {
            return true;
        }
        if (!(node instanceof ViewGroup)) {
            return false;
        }
        ViewGroup parent = (ViewGroup) node;
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            if (quickTabSwipeSubtreeContainsRaw(parent.getChildAt(i), rawX, rawY)) {
                return true;
            }
        }
        return false;
    }

    private boolean touchesCalendarSwipeExclusionChrome(MotionEvent event) {
        return event != null && touchesCalendarSwipeExclusionRaw(event.getRawX(), event.getRawY());
    }

    /** Raw screen coordinates variant (reuse stored down position without a MotionEvent). */
    private boolean touchesCalendarSwipeExclusionRaw(float rawX, float rawY) {
        if (selectedSection != SECTION_CALENDAR) {
            return false;
        }
        int x = (int) rawX;
        int y = (int) rawY;
        Rect r = new Rect();
        if (topAppBar != null && topAppBar.getGlobalVisibleRect(r) && r.contains(x, y)) {
            return true;
        }
        if (groupFilterContainerView != null
                && groupFilterContainerView.getVisibility() == View.VISIBLE
                && groupFilterContainerView.getGlobalVisibleRect(r)
                && r.contains(x, y)) {
            return true;
        }
        return calendarModeToggleRow != null
                && calendarModeToggleRow.getGlobalVisibleRect(r)
                && r.contains(x, y);
    }

    private void resetRangeSelectionGestureState() {
        cancelRangeEdgeAutoScroll();
        rangeSelectDownY = Float.NaN;
        rangeSelectDownX = Float.NaN;
        rangeSelectDragging = false;
        rangeSelectDownInTaskListColumn = false;
        rangeSelectSuppressedByScroll = false;
        rangeSelectScrollYBaseline = 0;
        lastRangeHitTaskKey = null;
        rangeSelectLastPointerRawY = Float.NaN;
    }

    private void cancelRangeEdgeAutoScroll() {
        rangeEdgeAutoScrollHandler.removeCallbacks(rangeEdgeAutoScrollTick);
    }

    /**
     * When range-dragging near the top/bottom of the scroll viewport, auto-scroll lists so selection can follow.
     */
    private void updateRangeEdgeAutoScrollAfterPointer() {
        cancelRangeEdgeAutoScroll();
        if (!rangeSelectDragging || Float.isNaN(rangeSelectLastPointerRawY) || mainSectionNestedScrollView == null) {
            return;
        }
        Rect vis = new Rect();
        if (!mainSectionNestedScrollView.getGlobalVisibleRect(vis)) {
            return;
        }
        int band = dp(100);
        float ry = rangeSelectLastPointerRawY;
        if (ry <= vis.top + band || ry >= vis.bottom - band) {
            rangeEdgeAutoScrollHandler.post(rangeEdgeAutoScrollTick);
        }
    }

    private static boolean rawPointOnScreenInsideView(View v, float rawX, float rawY) {
        if (v == null || v.getVisibility() != View.VISIBLE) {
            return false;
        }
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        int w = v.getWidth();
        int h = v.getHeight();
        if (w <= 0 || h <= 0) {
            return false;
        }
        return rawX >= loc[0] && rawY >= loc[1] && rawX < loc[0] + w && rawY < loc[1] + h;
    }

    private void handleSelectionRangeMotion(MotionEvent ev) {
        if (ev == null || selectedSection != SECTION_TASKS || !isSelectionMode() || drawerOpen || filterSheetOpen) {
            if (ev != null && (ev.getActionMasked() == MotionEvent.ACTION_UP
                    || ev.getActionMasked() == MotionEvent.ACTION_CANCEL)) {
                resetRangeSelectionGestureState();
                propagateAncestorDisallowIntercept(taskList, false);
            }
            return;
        }
        if (taskList == null || displayOrderTaskKeys.isEmpty() || selectionRangeAnchorKey == null) {
            return;
        }

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                rangeSelectDownInTaskListColumn = rawPointOnScreenInsideView(
                        taskList, ev.getRawX(), ev.getRawY());
                if (!rangeSelectDownInTaskListColumn) {
                    rangeSelectDownY = Float.NaN;
                    rangeSelectDownX = Float.NaN;
                    rangeSelectDragging = false;
                    rangeSelectSuppressedByScroll = false;
                    lastRangeHitTaskKey = null;
                    propagateAncestorDisallowIntercept(taskList, false);
                    break;
                }
                rangeSelectDownY = ev.getRawY();
                rangeSelectDownX = ev.getRawX();
                rangeSelectDragging = false;
                rangeSelectSuppressedByScroll = false;
                rangeSelectScrollYBaseline = mainSectionNestedScrollView != null
                        ? mainSectionNestedScrollView.getScrollY()
                        : 0;
                lastRangeHitTaskKey = null;
                propagateAncestorDisallowIntercept(taskList, false);
                break;
            case MotionEvent.ACTION_MOVE: {
                if (!rangeSelectDownInTaskListColumn
                        || Float.isNaN(rangeSelectDownY)
                        || Float.isNaN(rangeSelectDownX)) {
                    break;
                }
                int slop = ViewConfiguration.get(this).getScaledTouchSlop();
                if (!rangeSelectDragging && mainSectionNestedScrollView != null) {
                    int dScroll = Math.abs(
                            mainSectionNestedScrollView.getScrollY() - rangeSelectScrollYBaseline);
                    if (dScroll >= Math.max(dp(10), slop)) {
                        rangeSelectSuppressedByScroll = true;
                    }
                }
                if (rangeSelectSuppressedByScroll && !rangeSelectDragging) {
                    break;
                }
                float ddy = Math.abs(ev.getRawY() - rangeSelectDownY);
                float ddx = Math.abs(ev.getRawX() - rangeSelectDownX);
                // Stricter than before: must look like an intentional range stroke, not a scroll.
                float minVerticalForRangePx = Math.max(slop * 4.5f, dp(56));
                if (!rangeSelectDragging
                        && !rangeSelectSuppressedByScroll
                        && ddy >= minVerticalForRangePx
                        && ddy >= ddx * 2.1f) {
                    rangeSelectDragging = true;
                    lastRangeHitTaskKey = null;
                    propagateAncestorDisallowIntercept(taskList, true);
                }
                if (rangeSelectDragging) {
                    rangeSelectLastPointerRawY = ev.getRawY();
                    applyVerticalRangeSelectionAtRawY(ev.getRawY());
                    updateRangeEdgeAutoScrollAfterPointer();
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                resetRangeSelectionGestureState();
                propagateAncestorDisallowIntercept(taskList, false);
                break;
            default:
                break;
        }
    }

    private void applyVerticalRangeSelectionAtRawY(float rawY) {
        String hit = findDisplayedTaskKeyAtRawY(rawY);
        if (hit == null || hit.equals(lastRangeHitTaskKey)) {
            return;
        }
        lastRangeHitTaskKey = hit;
        int ia = displayOrderTaskKeys.indexOf(selectionRangeAnchorKey);
        int ib = displayOrderTaskKeys.indexOf(hit);
        if (ia < 0 || ib < 0) {
            return;
        }
        if (ia > ib) {
            int swap = ia;
            ia = ib;
            ib = swap;
        }
        selectedTaskKeys.clear();
        for (int i = ia; i <= ib; i++) {
            selectedTaskKeys.add(displayOrderTaskKeys.get(i));
        }
        refreshTopAppBar();
        updateFabVisibility();
        renderTasks(latestTasks);
    }

    private String findDisplayedTaskKeyAtRawY(float rawY) {
        LinearLayout list = taskList;
        if (list == null) {
            return null;
        }
        int count = list.getChildCount();
        String inBand = null;
        double nearest = Double.MAX_VALUE;
        String nearestKey = null;
        for (int i = 0; i < count; i++) {
            View child = list.getChildAt(i);
            Object tag = child.getTag(R.id.tag_task_row_key);
            if (!(tag instanceof String candidate) || candidate.isEmpty()) {
                continue;
            }
            int[] loc = new int[2];
            child.getLocationOnScreen(loc);
            int top = loc[1];
            int bottom = loc[1] + child.getHeight();
            if (rawY >= top && rawY <= bottom) {
                inBand = candidate;
                break;
            }
            float mid = (top + bottom) / 2f;
            double dist = Math.abs(rawY - mid);
            if (dist < nearest) {
                nearest = dist;
                nearestKey = candidate;
            }
        }
        return inBand != null ? inBand : nearestKey;
    }

    @SuppressWarnings("deprecation")
    private void openNotePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "text/markdown",
                "text/plain",
                "application/octet-stream"
        });
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_OPEN_NOTE);
    }

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private void openHelp() {
        startActivity(new Intent(this, HelpActivity.class));
    }

    private void openFeedback() {
        startActivity(new Intent(this, FeedbackActivity.class));
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (AppLaunchIntents.ACTION_OPEN_TASKS.equals(action)) {
            if (selectedSection != SECTION_TASKS) {
                selectedTaskKeys.clear();
                selectedSection = SECTION_TASKS;
                rebuildAndRenderCurrentSection();
            }
            return;
        }
        if (AppLaunchIntents.ACTION_NEW_TASK.equals(action)) {
            if (selectedSection != SECTION_TASKS) {
                selectedTaskKeys.clear();
                selectedSection = SECTION_TASKS;
                rebuildAndRenderCurrentSection();
            }
            openTaskEditor(null);
        }
    }

    @SuppressWarnings("deprecation")
    private void openSourceManagement() {
        startActivityForResult(new Intent(this, SourceManagementActivity.class), REQUEST_SOURCE_MANAGEMENT);
    }

    @SuppressWarnings("deprecation")
    private void showOnboardingIfNeeded() {
        if (!OnboardingPreferences.shouldShow(this)) {
            return;
        }
        startActivityForResult(new Intent(this, OnboardingActivity.class), REQUEST_ONBOARDING);
    }

    private void readAndRenderNote() {
        if (noteUri == null) {
            NoteChangeMonitor.cancel(this);
            ReminderScheduler.cancelScheduled(this);
            setStatus(TaskSourceManager.getStorageMode(this) == TaskStorageMode.EXTERNAL_MARKDOWN_STORAGE
                    ? getString(R.string.main_external_source_not_selected)
                    : getString(R.string.main_internal_storage_unavailable));
            setNextReminder(null);
            if (selectedSection == SECTION_CALENDAR) {
                renderCalendar(new ArrayList<>());
                return;
            }
            if (selectedSection == SECTION_STATS) {
                renderStatistics(new ArrayList<>());
                return;
            }
            renderEmptyState(TaskSourceManager.getStorageMode(this) == TaskStorageMode.EXTERNAL_MARKDOWN_STORAGE
                    ? getString(R.string.main_empty_choose_note)
                    : getString(R.string.main_empty_internal_markdown_read_failed));
            return;
        }

        if (refreshButton != null) {
            refreshButton.setEnabled(true);
        }
        requestSnapshotLoad(true);
    }

    private void renderParseResult(NoteStore.TaskSnapshot snapshot) {
        TaskParseResult parseResult = snapshot.getParseResult();
        List<ObsidianTask> activeTasks = parseResult.getActiveTasks();
        ZoneId zoneId = ZoneId.systemDefault();
        LocalDateTime now = LocalDateTime.now(zoneId);
        if (AutoSkipPreferences.isEnabled(this)) {
            if (AutoSkipScheduler.processDueAutoSkips(this, now, zoneId)) {
                try {
                    snapshot = NoteStore.readTaskSnapshot(this);
                    parseResult = snapshot.getParseResult();
                    activeTasks = parseResult.getActiveTasks();
                } catch (IOException | RuntimeException exception) {
                    ErrorLog.record(this, getString(R.string.main_read_source_ui_error), exception);
                }
            }
        }
        TaskCache.saveActiveTasks(this, activeTasks);
        ReminderSchedule schedule = ReminderScheduler.schedule(this, activeTasks);
        AutoSkipScheduler.scheduleFutureAlarms(this, activeTasks, now, zoneId);
        renderedFingerprint = NoteChangeMonitor.fingerprintOf(parseResult);
        NoteChangeMonitor.recordSuccessfulSync(this, renderedFingerprint, snapshot);

        if (selectedSection == SECTION_CALENDAR) {
            renderCalendar(parseResult.getTasks());
        } else if (selectedSection == SECTION_STATS) {
            renderStatistics(parseResult.getTasks());
        } else {
            renderTasks(parseResult.getTasks());
        }
        setNextReminder(schedule.getNextReminder());
        updateStatusCard(parseResult, schedule, snapshot);
    }

    private void refreshNoteIfChanged() {
        if (noteUri == null) {
            return;
        }
        requestSnapshotLoad(false);
    }

    private void requestSnapshotLoad(boolean forceRender) {
        if (snapshotCallbacksClosed) {
            return;
        }
        synchronized (snapshotLoadLock) {
            Future<?> running = runningSnapshotTask;
            if (running != null && !running.isDone()) {
                pendingSnapshotReload = true;
                pendingSnapshotForceRender = pendingSnapshotForceRender || forceRender;
                return;
            }
            scheduleSnapshotLoadLocked(forceRender);
        }
    }

    private void scheduleSnapshotLoadLocked(boolean forceRender) {
        final int requestId = snapshotRequestId.incrementAndGet();
        latestSnapshotRequestId = requestId;
        final Context appContext = getApplicationContext();
        runningSnapshotTask = snapshotExecutor.submit(() -> {
            NoteStore.TaskSnapshot snapshot;
            try {
                snapshot = NoteStore.readTaskSnapshot(appContext);
            } catch (IOException | RuntimeException exception) {
                noteRefreshHandler.post(() -> handleSnapshotFailure(requestId, exception));
                return;
            }

            noteRefreshHandler.post(() -> handleSnapshotSuccess(requestId, snapshot, forceRender));
        });
    }

    private void handleSnapshotFailure(int requestId, Exception exception) {
        SnapshotCompletion completion = completeSnapshotRequest(requestId);
        if (!canApplySnapshotResult(requestId)) {
            if (completion.shouldRerun()) {
                requestSnapshotLoad(completion.shouldForceRender());
            }
            return;
        }
        if (completion.shouldRerun()) {
            requestSnapshotLoad(completion.shouldForceRender());
            return;
        }

        ErrorLog.record(this, getString(R.string.main_read_source_ui_error), exception);
        NoteChangeMonitor.restoreFromCache(this, exception.getMessage());
        NoteChangeMonitor.ensureScheduled(this);
        setStatus(getString(R.string.main_file_temp_unavailable_cached, exception.getMessage()));
    }

    private void handleSnapshotSuccess(
            int requestId,
            NoteStore.TaskSnapshot snapshot,
            boolean forceRender
    ) {
        SnapshotCompletion completion = completeSnapshotRequest(requestId);
        if (!canApplySnapshotResult(requestId)) {
            if (completion.shouldRerun()) {
                requestSnapshotLoad(completion.shouldForceRender());
            }
            return;
        }
        if (completion.shouldRerun()) {
            requestSnapshotLoad(completion.shouldForceRender());
            return;
        }
        if (NoteChangeMonitor.isSuspiciousPartialRead(this, snapshot)) {
            restoreAndRenderCachedTasks(getString(R.string.main_partial_sync_reason));
            return;
        }

        String fingerprint = NoteChangeMonitor.fingerprintOf(snapshot.getParseResult());
        if (!forceRender && fingerprint.equals(renderedFingerprint)) {
            return;
        }

        renderParseResult(snapshot);
        NoteChangeMonitor.ensureScheduled(this);
    }

    private SnapshotCompletion completeSnapshotRequest(int requestId) {
        synchronized (snapshotLoadLock) {
            if (requestId != latestSnapshotRequestId) {
                return SnapshotCompletion.none();
            }
            runningSnapshotTask = null;
            boolean rerun = pendingSnapshotReload;
            boolean rerunForceRender = pendingSnapshotForceRender;
            pendingSnapshotReload = false;
            pendingSnapshotForceRender = false;
            return new SnapshotCompletion(rerun, rerunForceRender);
        }
    }

    private boolean canApplySnapshotResult(int requestId) {
        if (snapshotCallbacksClosed || requestId != latestSnapshotRequestId) {
            return false;
        }
        if (isFinishing()) {
            return false;
        }
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1 || !isDestroyed();
    }

    private static final class SnapshotCompletion {
        private final boolean rerun;
        private final boolean forceRender;

        private SnapshotCompletion(boolean rerun, boolean forceRender) {
            this.rerun = rerun;
            this.forceRender = forceRender;
        }

        private static SnapshotCompletion none() {
            return new SnapshotCompletion(false, false);
        }

        private boolean shouldRerun() {
            return rerun;
        }

        private boolean shouldForceRender() {
            return forceRender;
        }
    }

    private void restoreAndRenderCachedTasks(String reason) {
        ErrorLog.record(this, reason);
        boolean restored = NoteChangeMonitor.restoreFromCache(this, reason);
        List<ObsidianTask> cachedTasks = TaskCache.loadActiveTasks(this);
        if (!cachedTasks.isEmpty()) {
            ReminderSchedule schedule = null;
            ZoneId zoneId = ZoneId.systemDefault();
            LocalDateTime now = LocalDateTime.now(zoneId);
            if (AutoSkipPreferences.isEnabled(this)) {
                if (AutoSkipScheduler.processDueAutoSkips(this, now, zoneId)) {
                    NoteChangeMonitor.syncNow(this, true);
                }
                cachedTasks = TaskCache.loadActiveTasks(this);
            }
            try {
                schedule = ReminderScheduler.schedule(this, cachedTasks);
                AutoSkipScheduler.scheduleFutureAlarms(this, cachedTasks, now, zoneId);
            } catch (RuntimeException exception) {
                ErrorLog.record(this, getString(R.string.main_cache_next_reminder_error), exception);
            }
            if (selectedSection == SECTION_CALENDAR) {
                renderCalendar(cachedTasks);
            } else if (selectedSection == SECTION_STATS) {
                renderStatistics(cachedTasks);
            } else {
                renderTasks(cachedTasks);
            }
            setNextReminder(schedule == null ? null : schedule.getNextReminder());
            setStatus(getString(
                    R.string.main_cache_status,
                    reason,
                    cachedTasks.size(),
                    getString(restored
                            ? R.string.main_cache_notifications_restored
                            : R.string.main_cache_notifications_unchanged)
            ));
            return;
        }

        setStatus(getString(R.string.main_cache_empty, reason));
    }

    private void startForegroundNotePolling() {
        stopForegroundNotePolling();
        noteRefreshHandler.postDelayed(noteRefreshRunnable, FOREGROUND_REFRESH_INTERVAL_MS);
    }

    private void stopForegroundNotePolling() {
        noteRefreshHandler.removeCallbacks(noteRefreshRunnable);
    }

    private void updateStatusCard(
            TaskParseResult parseResult,
            ReminderSchedule schedule,
            NoteStore.TaskSnapshot snapshot
    ) {
        if (sourceTitleText == null) {
            setStatus(buildStatus(parseResult, schedule, snapshot));
            return;
        }

        sourceTitleText.setText(compactSourceName(parseResult));
        sourceMetaText.setText(String.format(
                Locale.getDefault(),
                getString(R.string.main_source_meta_updated),
                snapshot.getDocumentCount(),
                DateTimeFormatter.ofPattern("HH:mm").format(LocalDateTime.now())
        ));
        sourceStatsText.setVisibility(View.GONE);
        sourceStatsRow.removeAllViews();

        if (parseResult.getErrors().isEmpty()) {
            sourceErrorText.setVisibility(View.GONE);
            sourceErrorText.setText("");
            return;
        }

        StringBuilder errors = new StringBuilder(getString(R.string.main_parse_errors)).append(' ');
        int limit = Math.min(2, parseResult.getErrors().size());
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                errors.append("\n");
            }
            errors.append(parseResult.getErrors().get(i).format(this));
        }
        if (parseResult.getErrors().size() > limit) {
            errors.append("\n").append(getString(R.string.main_more_errors, parseResult.getErrors().size() - limit));
        }
        sourceErrorText.setVisibility(View.VISIBLE);
        sourceErrorText.setText(errors.toString());
    }

    private String buildStatus(
            TaskParseResult parseResult,
            ReminderSchedule schedule,
            NoteStore.TaskSnapshot snapshot
    ) {
        String permissionStatus = schedule.isNotificationsAllowed()
                ? getString(R.string.main_permission_status_allowed)
                : getString(R.string.main_permission_status_denied);
        String exactAlarmStatus = ReminderScheduler.canScheduleExactAlarms(this)
                ? getString(R.string.main_exact_alarm_status_allowed)
                : getString(R.string.main_exact_alarm_status_denied);
        String status = getString(
                R.string.main_status_card_template,
                NoteStore.sourceLabel(this),
                snapshot.getDocumentCount(),
                parseResult.getTasks().size(),
                parseResult.getActiveTasks().size(),
                schedule.getScheduledCount(),
                permissionStatus,
                exactAlarmStatus,
                DATE_TIME_FORMAT.format(LocalDateTime.now())
        );

        if (!parseResult.getErrors().isEmpty()) {
            StringBuilder builder = new StringBuilder(status);
            builder.append('\n').append(getString(R.string.main_parse_errors));
            int limit = Math.min(3, parseResult.getErrors().size());
            for (int i = 0; i < limit; i++) {
                builder.append("\n").append(parseResult.getErrors().get(i).format(this));
            }
            if (parseResult.getErrors().size() > limit) {
                builder.append('\n').append(getString(R.string.main_more_errors, parseResult.getErrors().size() - limit));
            }
            status = builder.toString();
        }

        return status;
    }

    private void renderTasks(List<ObsidianTask> tasks) {
        latestTasks = new ArrayList<>(tasks);
        calendarPeriodSwipeRect.setEmpty();
        calendarModeToggleRow = null;
        pruneSelectedTaskKeys(tasks);
        taskList.removeAllViews();
        List<ObsidianTask> groupingCandidates = tasksForGroupRow(tasks);
        List<ObsidianTask> visibleTasks = filterVisibleTasks(tasks);
        updateGroupFilterRow(groupingCandidates);
        showTaskSourceNames = hasMultipleSources(tasks);
        List<ObsidianTask> groupedVisibleTasks = filterTasksBySelectedGroup(visibleTasks);
        List<ObsidianTask> displayMarkdownRoots = rootTasksForDisplay(tasks, groupedVisibleTasks);

        List<TaskVisibleOccurrence> displayRows = new ArrayList<>();
        for (ObsidianTask task : displayMarkdownRoots) {
            displayRows.add(TaskVisibleOccurrence.fromMarkdown(task));
        }

        String filter = UserPreferences.getTaskFilter(this);
        if (UserPreferences.FILTER_SKIPPED.equals(filter)) {
            TaskCalendarProjection.appendTaskListHistoryForResolvedStatus(
                    displayRows,
                    OccurrenceHistoryStore.getAllHistory(this),
                    OccurrenceStatus.SKIPPED,
                    shouldHidePrivateTasks(),
                    UserPreferences.getPrivateMarker(this),
                    UserPreferences.getTaskGroup(this),
                    UserPreferences.getGroupingMode(this),
                    this::compactName
            );
        } else if (UserPreferences.FILTER_COMPLETED.equals(filter)) {
            TaskCalendarProjection.appendTaskListHistoryForResolvedStatus(
                    displayRows,
                    OccurrenceHistoryStore.getAllHistory(this),
                    OccurrenceStatus.COMPLETED,
                    shouldHidePrivateTasks(),
                    UserPreferences.getPrivateMarker(this),
                    UserPreferences.getTaskGroup(this),
                    UserPreferences.getGroupingMode(this),
                    this::compactName
            );
        }

        displayRows.sort(this::compareOccurrencesForDisplay);
        updateTaskSectionHeader(displayRows.size());
        displayOrderTaskKeys.clear();
        if (displayRows.isEmpty()) {
            renderEmptyState(getString(R.string.main_empty_due_filtered));
            updateFabVisibility();
            return;
        }
        for (TaskVisibleOccurrence row : displayRows) {
            if (!row.isHistorical()) {
                displayOrderTaskKeys.add(row.getMarkdownTask().getTaskKey());
            }
        }

        String currentSource = null;
        boolean showGroupHeaders = showTaskSourceNames;
        for (TaskVisibleOccurrence row : displayRows) {
            String sourceName = sourceNameForTaskListRow(row);
            if (showGroupHeaders && !sourceName.equals(currentSource)) {
                currentSource = sourceName;
                taskList.addView(createSourceHeader(sourceName));
            }
            if (row.isHistorical()) {
                taskList.addView(createTaskHistoryListView(row));
            } else {
                taskList.addView(createTaskView(row.getMarkdownTask()));
            }
        }
        updateFabVisibility();
    }

    private String sourceNameForTaskListRow(TaskVisibleOccurrence row) {
        if (row.isHistorical()) {
            String name = row.getHistoryRecord().getSourceName();
            return name == null ? "" : name;
        }
        String name = row.getMarkdownTask().getSourceName();
        return name == null ? "" : name;
    }

    private int compareOccurrencesForDisplay(TaskVisibleOccurrence first, TaskVisibleOccurrence second) {
        int statusCompare = Integer.compare(
                displayStatusRankForOccurrence(first),
                displayStatusRankForOccurrence(second)
        );
        if (statusCompare != 0) {
            return statusCompare;
        }

        int timeCompare = Comparator
                .nullsLast(LocalDateTime::compareTo)
                .compare(first.getDisplayReminderAt(), second.getDisplayReminderAt());
        if (timeCompare != 0) {
            return timeCompare;
        }

        int sourceCompare = compactName(sourceNameForTaskListRow(first))
                .compareToIgnoreCase(compactName(sourceNameForTaskListRow(second)));
        if (sourceCompare != 0) {
            return sourceCompare;
        }

        int firstLine = first.isHistorical()
                ? first.getHistoryRecord().getLineNumberSnapshot()
                : first.getMarkdownTask().getLineNumber();
        int secondLine = second.isHistorical()
                ? second.getHistoryRecord().getLineNumberSnapshot()
                : second.getMarkdownTask().getLineNumber();
        return Integer.compare(firstLine, secondLine);
    }

    private int displayStatusRankForOccurrence(TaskVisibleOccurrence row) {
        if (row.isHistorical()) {
            TaskOccurrenceRecord record = row.getHistoryRecord();
            if (record.getOccurrenceStatus() == OccurrenceStatus.COMPLETED) {
                return 3;
            }
            if (record.getOccurrenceStatus() == OccurrenceStatus.SKIPPED) {
                return 2;
            }
            return 0;
        }
        return displayStatusRank(row.getMarkdownTask());
    }

    private View createTaskHistoryListView(TaskVisibleOccurrence entry) {
        TaskOccurrenceRecord record = entry.getHistoryRecord();
        LinearLayout item = createCardContainer();
        item.setPadding(dp(14), dp(12), dp(14), dp(12));
        item.setBackground(createRoundedBackground(
                getColor(R.color.card_background),
                getColor(R.color.card_stroke),
                8
        ));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = createText(entry.getTitle(), 16, R.color.text_primary, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(title, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        TextView statusChip = createStatusChip(entry.getCalendarStatus(LocalDateTime.now(), overdueGracePeriod()));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(22)
        );
        statusParams.setMargins(dp(8), 0, 0, 0);
        titleRow.addView(statusChip, statusParams);

        item.addView(titleRow, fullWidth());
        LocalDateTime due = record.getOccurrenceDueAt();
        item.addView(createMetaLine(
                        R.drawable.ic_clock,
                        due == null ? getString(R.string.main_not_set) : DATE_TIME_FORMAT.format(due),
                        true),
                fullWidthWithTopMargin(dp(10)));

        if (showTaskSourceNames) {
            item.addView(
                    createMetaLine(R.drawable.ic_file, compactName(record.getSourceName())),
                    fullWidthWithTopMargin(dp(6))
            );
        }
        item.addView(
                createMetaLine(R.drawable.ic_label, formatGroupMetaForHistory(record)),
                fullWidthWithTopMargin(dp(6))
        );

        TextView hint = createText(getString(R.string.stats_card_history_hint), 12, R.color.text_secondary, false);
        item.addView(hint, fullWidthWithTopMargin(dp(8)));
        return item;
    }

    private String formatGroupMetaForHistory(TaskOccurrenceRecord record) {
        String mode = UserPreferences.getGroupingMode(this);
        String label = TaskGrouping.bucketForHistoryRecord(
                record,
                mode,
                compactName(record.getSourceName())
        ).getLabel();
        if (UserPreferences.GROUPING_TAG.equals(mode)) {
            return getString(R.string.main_group_meta_tag, label);
        }
        if (UserPreferences.GROUPING_FILE.equals(mode)) {
            return getString(R.string.main_group_meta_file, label);
        }
        if (UserPreferences.GROUPING_SMART.equals(mode)) {
            return getString(R.string.main_group_meta_context, label);
        }
        return getString(R.string.main_group_meta_group, label);
    }

    private boolean isSelectionMode() {
        return !selectedTaskKeys.isEmpty();
    }

    private List<ObsidianTask> rootTasksForDisplay(List<ObsidianTask> allTasks, List<ObsidianTask> visibleTasks) {
        Map<String, ObsidianTask> tasksByKey = new HashMap<>();
        for (ObsidianTask task : allTasks) {
            tasksByKey.put(task.getTaskKey(), task);
        }

        List<ObsidianTask> roots = new ArrayList<>();
        Set<String> addedKeys = new LinkedHashSet<>();
        for (ObsidianTask task : visibleTasks) {
            ObsidianTask displayTask = task;
            if (task.isSubtask()) {
                ObsidianTask parent = tasksByKey.get(task.getParentTaskKey());
                if (parent != null) {
                    displayTask = parent;
                }
            }
            if (addedKeys.add(displayTask.getTaskKey())) {
                roots.add(displayTask);
            }
        }
        return roots;
    }

    private void enterSelectionMode(ObsidianTask task) {
        if (task == null) {
            return;
        }
        selectionRangeAnchorKey = task.getTaskKey();
        selectedTaskKeys.add(task.getTaskKey());
        updateSelectionUi();
    }

    private void toggleTaskSelection(ObsidianTask task) {
        if (task == null) {
            return;
        }
        String taskKey = task.getTaskKey();
        if (selectedTaskKeys.contains(taskKey)) {
            selectedTaskKeys.remove(taskKey);
        } else {
            selectedTaskKeys.add(taskKey);
        }
        if (selectedTaskKeys.isEmpty()) {
            exitSelectionMode();
            return;
        }
        updateSelectionUi();
    }

    private void exitSelectionMode() {
        selectionRangeAnchorKey = null;
        resetRangeSelectionGestureState();
        if (selectedTaskKeys.isEmpty()) {
            refreshTopAppBar();
            updateFabVisibility();
            return;
        }
        selectedTaskKeys.clear();
        updateSelectionUi();
    }

    private void updateSelectionUi() {
        refreshTopAppBar();
        updateFabVisibility();
        if (selectedSection == SECTION_TASKS) {
            renderTasks(latestTasks);
        }
    }

    private void updateFabVisibility() {
        if (addFabButton == null) {
            return;
        }
        addFabButton.setVisibility(selectedSection == SECTION_TASKS && isSelectionMode()
                ? View.GONE
                : View.VISIBLE);
    }

    private void pruneSelectedTaskKeys(List<ObsidianTask> tasks) {
        if (selectedTaskKeys.isEmpty()) {
            return;
        }
        Set<String> availableKeys = new LinkedHashSet<>();
        for (ObsidianTask task : tasks) {
            availableKeys.add(task.getTaskKey());
        }
        if (selectedTaskKeys.retainAll(availableKeys) && selectedTaskKeys.isEmpty()) {
            refreshTopAppBar();
            updateFabVisibility();
        }
    }

    private List<ObsidianTask> selectedTasks() {
        List<ObsidianTask> selectedTasks = new ArrayList<>();
        for (ObsidianTask task : latestTasks) {
            if (selectedTaskKeys.contains(task.getTaskKey())) {
                selectedTasks.add(task);
            }
        }
        return selectedTasks;
    }

    private void renderCalendar(List<ObsidianTask> tasks) {
        latestTasks = new ArrayList<>(tasks);
        if (taskList == null) {
            return;
        }
        taskList.removeAllViews();
        calendarPeriodSwipeRect.setEmpty();
        calendarModeToggleRow = null;
        showTaskSourceNames = hasMultipleSources(tasks);

        List<ObsidianTask> groupFilterCandidates = calendarGroupFilterSourceCandidates(tasks);
        updateGroupFilterRow(groupFilterCandidates);
        List<ObsidianTask> baseVisibleTasks = calendarBaseVisibleTasksBeforeGroupFilter(tasks);
        Map<LocalDate, List<TaskVisibleOccurrence>> mergedByDate = TaskCalendarProjection.mergeTasksByDate(
                baseVisibleTasks,
                OccurrenceHistoryStore.getAllHistory(this),
                shouldHidePrivateTasks(),
                UserPreferences.getPrivateMarker(this)
        );
        Map<LocalDate, List<TaskVisibleOccurrence>> tasksByDate = filterCalendarMergedByGroup(mergedByDate);

        LinearLayout modeRow = createCalendarModeToggle();
        calendarModeToggleRow = modeRow;
        taskList.addView(modeRow, fullWidthWithBottomMargin());

        LinearLayout periodColumn = new LinearLayout(this);
        periodColumn.setOrientation(LinearLayout.VERTICAL);
        periodColumn.addView(createCalendarPeriodHeader(tasksByDate), fullWidthWithBottomMargin());
        if (calendarMode == CALENDAR_MODE_YEAR) {
            periodColumn.addView(createCalendarYearGrid(tasksByDate), fullWidthWithBottomMargin());
            if (periodTaskCount(tasksByDate) == 0) {
                periodColumn.addView(createCalendarYearEmptyState(), fullWidthWithBottomMargin());
            }
        } else if (calendarMode == CALENDAR_MODE_WEEK) {
            periodColumn.addView(createCalendarWeekGrid(tasksByDate), fullWidthWithBottomMargin());
        } else {
            periodColumn.addView(createCalendarGrid(tasksByDate), fullWidthWithBottomMargin());
        }
        periodColumn.addOnLayoutChangeListener((view, left, top, right, bottom, ol, ot, obr, ob) ->
                periodColumn.post(() ->
                        periodColumn.getGlobalVisibleRect(calendarPeriodSwipeRect)));
        taskList.addView(periodColumn, fullWidthWithBottomMargin());

        if (calendarMode == CALENDAR_MODE_WEEK || calendarMode == CALENDAR_MODE_MONTH) {
            taskList.addView(createSelectedDayTaskList(tasksByDate), fullWidthWithBottomMargin());
        }
    }

    private void renderStatistics(List<ObsidianTask> tasks) {
        latestTasks = new ArrayList<>(tasks);
        if (taskList == null) {
            return;
        }
        taskList.removeAllViews();
        calendarPeriodSwipeRect.setEmpty();
        calendarModeToggleRow = null;

        StatisticsReport report = StatisticsRepository.buildReport(
                this,
                tasks,
                statisticsFilters,
                LocalDateTime.now()
        );
        latestStatisticsReport = report;

        taskList.addView(createStatisticsPeriodSelector(), fullWidthWithBottomMargin());

        if (report.isCompletelyEmpty()) {
            int titleRes = statisticsFilters.hasDimensionFilters()
                    ? R.string.stats_empty_filtered_title
                    : R.string.stats_empty_title;
            int bodyRes = statisticsFilters.hasDimensionFilters()
                    ? R.string.stats_empty_filtered_body
                    : R.string.stats_empty_body;
            taskList.addView(createStatisticsEmptyCard(getString(titleRes), getString(bodyRes)), fullWidthWithBottomMargin());
            return;
        }

        taskList.addView(createStatisticsSummaryCard(report), fullWidthWithBottomMargin());
        taskList.addView(createStatisticsTimelineCard(report), fullWidthWithBottomMargin());
        taskList.addView(createStatisticsStatusCard(report), fullWidthWithBottomMargin());
        taskList.addView(createStatisticsBreakdownCard(
                getString(R.string.stats_section_groups),
                report.getGroupBreakdown(),
                R.string.stats_breakdown_empty_groups,
                statsGroupsExpanded,
                StatisticsBreakdownDimension.GROUP
        ), fullWidthWithBottomMargin());
        taskList.addView(createStatisticsBreakdownCard(
                getString(R.string.stats_section_files),
                report.getFileBreakdown(),
                R.string.stats_breakdown_empty_files,
                statsFilesExpanded,
                StatisticsBreakdownDimension.FILE
        ), fullWidthWithBottomMargin());
        taskList.addView(createStatisticsBreakdownCard(
                getString(R.string.stats_section_tags),
                report.getTagBreakdown(),
                R.string.stats_breakdown_empty_tags,
                statsTagsExpanded,
                StatisticsBreakdownDimension.TAG
        ), fullWidthWithBottomMargin());

        if (!report.getInsights().isEmpty()) {
            taskList.addView(createStatisticsInsightsCard(report), fullWidthWithBottomMargin());
        }
        taskList.addView(createStatisticsSubtaskCard(report), fullWidthWithBottomMargin());
    }

    private LinearLayout createStatisticsPeriodSelector() {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView title = createText(getString(R.string.stats_period_title), 16, R.color.text_primary, true);
        card.addView(title, fullWidth());

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        addStatisticsPeriodChip(row, StatisticsPeriod.TODAY, getString(R.string.stats_period_today));
        addStatisticsPeriodChip(row, StatisticsPeriod.LAST_7_DAYS, getString(R.string.stats_period_7_days));
        addStatisticsPeriodChip(row, StatisticsPeriod.LAST_30_DAYS, getString(R.string.stats_period_30_days));
        addStatisticsPeriodChip(row, StatisticsPeriod.LAST_90_DAYS, getString(R.string.stats_period_90_days));
        addStatisticsPeriodChip(row, StatisticsPeriod.LAST_YEAR, getString(R.string.stats_period_year));
        addStatisticsPeriodChip(row, StatisticsPeriod.ALL_TIME, getString(R.string.stats_period_all_time));

        card.addView(scroll, fullWidthWithTopMargin(dp(10)));
        return card;
    }

    private void addStatisticsPeriodChip(
            LinearLayout row,
            StatisticsPeriod period,
            String label
    ) {
        Button chip = new Button(this);
        chip.setText(label);
        chip.setAllCaps(false);
        chip.setSingleLine(true);
        RegstarUi.type(chip, 12);
        chip.setMinHeight(0);
        chip.setMinWidth(0);
        chip.setMinimumWidth(0);
        chip.setPadding(dp(14), 0, dp(14), 0);
        styleFilterChip(chip, statisticsFilters.getPeriod() == period);
        chip.setOnClickListener(view -> {
            if (statisticsFilters.getPeriod() == period) {
                return;
            }
            statisticsFilters = statisticsFilters.withPeriod(period);
            resetStatisticsBreakdownExpansion();
            renderStatistics(latestTasks);
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(36)
        );
        if (row.getChildCount() > 0) {
            params.setMargins(dp(6), 0, 0, 0);
        }
        row.addView(chip, params);
    }

    private LinearLayout createStatisticsSummaryCard(StatisticsReport report) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        card.addView(createText(getString(R.string.stats_section_summary), 16, R.color.text_primary, true), fullWidth());

        LinearLayout firstRow = new LinearLayout(this);
        firstRow.setOrientation(LinearLayout.HORIZONTAL);
        firstRow.addView(createStatisticsMetricCard(
                String.valueOf(report.getSummary().getHistoricalCompletedCount()),
                getString(R.string.stats_card_completed_period),
                getString(R.string.stats_card_history_hint),
                R.color.calendar_indicator_completed
        ), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams overdueParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        overdueParams.setMargins(dp(8), 0, 0, 0);
        firstRow.addView(createStatisticsMetricCard(
                String.valueOf(report.getSummary().getOverdueNowCount()),
                getString(R.string.stats_card_overdue_now),
                getString(R.string.stats_card_snapshot_hint),
                R.color.calendar_indicator_overdue
        ), overdueParams);
        card.addView(firstRow, fullWidthWithTopMargin(dp(10)));

        LinearLayout secondRow = new LinearLayout(this);
        secondRow.setOrientation(LinearLayout.HORIZONTAL);
        secondRow.addView(createStatisticsMetricCard(
                String.valueOf(report.getSummary().getHistoricalSkippedCount()),
                getString(R.string.stats_card_skipped_period),
                getString(R.string.stats_card_history_hint),
                R.color.calendar_indicator_skipped
        ), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams activeParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        activeParams.setMargins(dp(8), 0, 0, 0);
        secondRow.addView(createStatisticsMetricCard(
                String.valueOf(report.getSummary().getActiveNowCount()),
                getString(R.string.stats_card_active_now),
                getString(R.string.stats_card_snapshot_hint),
                R.color.calendar_indicator_active
        ), activeParams);
        card.addView(secondRow, fullWidthWithTopMargin(dp(8)));

        LinearLayout thirdRow = new LinearLayout(this);
        thirdRow.setOrientation(LinearLayout.HORIZONTAL);
        thirdRow.addView(createStatisticsMetricCard(
                report.getSummary().hasHistoricalResolutionData()
                        ? percentageText(report.getSummary().getHistoricalCompletionRate())
                        : getString(R.string.stats_no_history_value),
                getString(R.string.stats_card_completion_rate),
                getString(R.string.stats_card_history_hint),
                R.color.accent
        ), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams avgParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        avgParams.setMargins(dp(8), 0, 0, 0);
        thirdRow.addView(createStatisticsMetricCard(
                report.getSummary().hasAverageCompletionTime()
                        ? formatStatisticsMinutes(report.getSummary().getAverageCompletionMinutes())
                        : getString(R.string.stats_no_history_value),
                getString(R.string.stats_card_avg_completion_time),
                getString(R.string.stats_card_history_hint),
                R.color.text_primary
        ), avgParams);
        card.addView(thirdRow, fullWidthWithTopMargin(dp(8)));
        return card;
    }

    private LinearLayout createStatisticsMetricCard(
            String value,
            String label,
            String hint,
            int valueColorRes
    ) {
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(10), dp(10), dp(10), dp(10));
        inner.setBackground(createStatisticsInnerSurfaceBackground());

        TextView valueView = createText(value, 22, valueColorRes, true);
        inner.addView(valueView, fullWidth());

        TextView labelView = createText(label, 12, R.color.text_primary, true);
        labelView.setPadding(0, dp(6), 0, 0);
        inner.addView(labelView, fullWidth());

        TextView hintView = createText(hint, 11, R.color.text_secondary, false);
        hintView.setPadding(0, dp(4), 0, 0);
        inner.addView(hintView, fullWidth());
        return inner;
    }

    private LinearLayout createStatisticsTimelineCard(StatisticsReport report) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(createText(getString(R.string.stats_section_timeline), 16, R.color.text_primary, true), fullWidth());

        if (report.getTimeline().isEmpty()) {
            card.addView(createStatisticsInlineEmptyBlock(
                    getString(R.string.stats_timeline_empty_title),
                    getString(R.string.stats_timeline_empty_body)
            ), fullWidthWithTopMargin(dp(10)));
            return card;
        }

        LinearLayout legend = new LinearLayout(this);
        legend.setOrientation(LinearLayout.HORIZONTAL);
        legend.addView(createTimelineLegendChip(getString(R.string.stats_status_completed), R.color.calendar_indicator_completed), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(28)
        ));
        LinearLayout.LayoutParams skippedLegendParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(28)
        );
        skippedLegendParams.setMargins(dp(6), 0, 0, 0);
        legend.addView(createTimelineLegendChip(getString(R.string.stats_status_skipped), R.color.calendar_indicator_skipped), skippedLegendParams);
        LinearLayout.LayoutParams overdueLegendParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(28)
        );
        overdueLegendParams.setMargins(dp(6), 0, 0, 0);
        legend.addView(createTimelineLegendChip(getString(R.string.stats_status_overdue), R.color.calendar_indicator_overdue), overdueLegendParams);
        card.addView(legend, fullWidthWithTopMargin(dp(10)));

        int maxTotal = 0;
        for (StatisticsTimelineBucket bucket : report.getTimeline()) {
            maxTotal = Math.max(maxTotal, bucket.getTotalCount());
        }

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chartRow = new LinearLayout(this);
        chartRow.setOrientation(LinearLayout.HORIZONTAL);
        for (StatisticsTimelineBucket bucket : report.getTimeline()) {
            chartRow.addView(createTimelineBucketView(bucket, maxTotal), new LinearLayout.LayoutParams(
                    dp(42),
                    ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }
        scroll.addView(chartRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        card.addView(scroll, fullWidthWithTopMargin(dp(12)));

        TextView note = createText(getString(R.string.stats_timeline_note), 11, R.color.text_secondary, false);
        note.setPadding(0, dp(10), 0, 0);
        card.addView(note, fullWidth());
        return card;
    }

    private LinearLayout createTimelineLegendChip(String label, int colorRes) {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(android.view.Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(8), 0, dp(8), 0);
        chip.setBackground(createRoundedBackground(
                getColor(R.color.chip_background),
                getColor(R.color.chip_stroke),
                8
        ));
        RegstarUi.feedback(chip);

        View dot = new View(this);
        dot.setBackground(createCircleBackground(getColor(colorRes)));
        chip.addView(dot, new LinearLayout.LayoutParams(dp(8), dp(8)));

        TextView text = createText(label, 11, R.color.text_secondary, false);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        textParams.setMargins(dp(6), 0, 0, 0);
        chip.addView(text, textParams);
        return chip;
    }

    private LinearLayout createTimelineBucketView(StatisticsTimelineBucket bucket, int maxTotal) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        column.setPadding(dp(3), 0, dp(3), 0);

        TextView count = createText(String.valueOf(bucket.getTotalCount()), 11, R.color.text_secondary, bucket.getTotalCount() > 0);
        count.setGravity(android.view.Gravity.CENTER);
        column.addView(count, fullWidth());

        FrameLayout barFrame = new FrameLayout(this);
        barFrame.setBackground(createRoundedBackground(
                getColor(R.color.chip_background),
                getColor(R.color.chip_stroke),
                8
        ));
        int maxHeight = dp(126);

        LinearLayout stack = new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);
        int total = bucket.getTotalCount();
        if (total <= 0 || maxTotal <= 0) {
            View empty = new View(this);
            empty.setBackground(createRoundedBackground(getColor(R.color.calendar_indicator_inactive), 0, 6));
            stack.addView(empty, new LinearLayout.LayoutParams(dp(18), dp(6)));
        } else {
            int normalizedHeight = Math.max(dp(8), (int) Math.round((maxHeight * 1d * total) / maxTotal));
            int completedHeight = Math.max(dp(3), (int) Math.round((normalizedHeight * 1d * bucket.getCompletedCount()) / total));
            int skippedHeight = bucket.getSkippedCount() == 0 ? 0 : Math.max(dp(3), (int) Math.round((normalizedHeight * 1d * bucket.getSkippedCount()) / total));
            int overdueHeight = bucket.getOverdueCount() == 0 ? 0 : Math.max(dp(3), normalizedHeight - completedHeight - skippedHeight);

            if (bucket.getOverdueCount() > 0) {
                stack.addView(createTimelineSegment(R.color.calendar_indicator_overdue), new LinearLayout.LayoutParams(dp(18), overdueHeight));
            }
            if (bucket.getSkippedCount() > 0) {
                LinearLayout.LayoutParams skippedParams = new LinearLayout.LayoutParams(dp(18), skippedHeight);
                skippedParams.setMargins(0, dp(2), 0, 0);
                stack.addView(createTimelineSegment(R.color.calendar_indicator_skipped), skippedParams);
            }
            if (bucket.getCompletedCount() > 0) {
                LinearLayout.LayoutParams completedParams = new LinearLayout.LayoutParams(dp(18), completedHeight);
                completedParams.setMargins(0, dp(2), 0, 0);
                stack.addView(createTimelineSegment(R.color.calendar_indicator_completed), completedParams);
            }
        }

        FrameLayout.LayoutParams stackParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL
        );
        stackParams.setMargins(0, dp(10), 0, dp(10));
        barFrame.addView(stack, stackParams);
        column.addView(barFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                maxHeight
        ));

        TextView label = createText(bucket.getLabel(), 11, R.color.text_secondary, false);
        label.setGravity(android.view.Gravity.CENTER);
        label.setPadding(0, dp(6), 0, 0);
        column.addView(label, fullWidth());

        column.setOnClickListener(view -> showSnackbar(
                getString(
                        R.string.stats_timeline_snackbar,
                        bucket.getLabel(),
                        bucket.getCompletedCount(),
                        bucket.getSkippedCount(),
                        bucket.getOverdueCount()
                ),
                null,
                null
        ));
        return column;
    }

    private View createTimelineSegment(int colorRes) {
        View segment = new View(this);
        segment.setBackground(createRoundedBackground(getColor(colorRes), 0, 6));
        return segment;
    }

    private LinearLayout createStatisticsStatusCard(StatisticsReport report) {
        StatisticsReport.StatusBreakdown breakdown = report.getStatusBreakdown();
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(createText(getString(R.string.stats_section_status), 16, R.color.text_primary, true), fullWidth());

        card.addView(createStatisticsStatusRow(
                getString(R.string.stats_status_active),
                breakdown.getActiveCount(),
                breakdown.getTotalCount(),
                R.color.calendar_indicator_active
        ), fullWidthWithTopMargin(dp(12)));
        card.addView(createStatisticsStatusRow(
                getString(R.string.stats_status_overdue),
                breakdown.getOverdueCount(),
                breakdown.getTotalCount(),
                R.color.calendar_indicator_overdue
        ), fullWidthWithTopMargin(dp(8)));
        card.addView(createStatisticsStatusRow(
                getString(R.string.stats_status_completed),
                breakdown.getCompletedCount(),
                breakdown.getTotalCount(),
                R.color.calendar_indicator_completed
        ), fullWidthWithTopMargin(dp(8)));
        card.addView(createStatisticsStatusRow(
                getString(R.string.stats_status_skipped),
                breakdown.getSkippedCount(),
                breakdown.getTotalCount(),
                R.color.calendar_indicator_skipped
        ), fullWidthWithTopMargin(dp(8)));
        return card;
    }

    private LinearLayout createStatisticsStatusRow(
            String label,
            int count,
            int total,
            int colorRes
    ) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.addView(createText(label, 13, R.color.text_primary, true), new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));
        header.addView(createText(
                getString(
                        R.string.stats_status_row_value,
                        count,
                        percentageText(total <= 0 ? 0d : (count * 1d / total))
                ),
                12,
                R.color.text_secondary,
                false
        ), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        wrapper.addView(header, fullWidth());

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(createRoundedBackground(
                getColor(R.color.chip_background),
                getColor(R.color.chip_stroke),
                8
        ));
        int safeTotal = Math.max(0, total);
        int safeCount = Math.max(0, Math.min(count, safeTotal));
        int remainder = Math.max(0, safeTotal - safeCount);
        if (safeCount > 0) {
            View fill = new View(this);
            fill.setBackground(createRoundedBackground(getColor(colorRes), 0, 8));
            bar.addView(fill, new LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    safeCount
            ));
        }
        if (remainder > 0 || safeTotal == 0) {
            View empty = new View(this);
            empty.setBackgroundColor(Color.TRANSPARENT);
            bar.addView(empty, new LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    remainder > 0 ? remainder : 1
            ));
        }
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(10)
        );
        barParams.setMargins(0, dp(6), 0, 0);
        wrapper.addView(bar, barParams);
        return wrapper;
    }

    private LinearLayout createStatisticsBreakdownCard(
            String title,
            List<StatisticsBreakdownRow> rows,
            int emptyMessageRes,
            boolean expanded,
            StatisticsBreakdownDimension dimension
    ) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(createText(title, 16, R.color.text_primary, true), fullWidth());

        if (rows.isEmpty()) {
            TextView empty = createText(getString(emptyMessageRes), 13, R.color.text_secondary, false);
            empty.setPadding(0, dp(10), 0, 0);
            card.addView(empty, fullWidth());
            return card;
        }

        int visibleCount = expanded ? rows.size() : Math.min(6, rows.size());
        for (int i = 0; i < visibleCount; i++) {
            card.addView(createStatisticsBreakdownRow(rows.get(i), dimension), fullWidthWithTopMargin(i == 0 ? dp(10) : dp(8)));
        }

        if (rows.size() > 6) {
            Button toggle = createActionButton(
                    expanded ? getString(R.string.stats_show_less) : getString(R.string.stats_show_more),
                    false
            );
            toggle.setOnClickListener(view -> {
                if (dimension == StatisticsBreakdownDimension.GROUP) {
                    statsGroupsExpanded = !statsGroupsExpanded;
                } else if (dimension == StatisticsBreakdownDimension.FILE) {
                    statsFilesExpanded = !statsFilesExpanded;
                } else {
                    statsTagsExpanded = !statsTagsExpanded;
                }
                renderStatistics(latestTasks);
            });
            card.addView(toggle, fullWidthWithTopMargin(dp(10)));
        }
        return card;
    }

    private LinearLayout createStatisticsBreakdownRow(
            StatisticsBreakdownRow row,
            StatisticsBreakdownDimension dimension
    ) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(10), dp(10), dp(10), dp(10));
        item.setBackground(createStatisticsInnerSurfaceBackground());
        item.setClickable(true);
        item.setOnClickListener(view -> applyStatisticsDimensionFilter(dimension, row.getKey()));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.addView(createText(displayBreakdownLabel(row.getLabel(), dimension), 14, R.color.text_primary, true), new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));
        TextView rate = createText(
                row.hasHistoricalResolutionData()
                        ? getString(R.string.stats_breakdown_rate, (int) Math.round(row.getHistoricalCompletionRate() * 100d))
                        : getString(R.string.stats_breakdown_no_rate),
                11,
                row.hasHistoricalResolutionData() ? R.color.accent : R.color.text_secondary,
                row.hasHistoricalResolutionData()
        );
        header.addView(rate, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        item.addView(header, fullWidth());

        TextView current = createText(
                getString(R.string.stats_breakdown_current_total, row.getCurrentTotalCount()),
                12,
                R.color.text_secondary,
                false
        );
        current.setPadding(0, dp(6), 0, 0);
        item.addView(current, fullWidth());

        TextView currentMeta = createText(
                getString(R.string.stats_breakdown_current_meta, row.getCurrentActiveCount(), row.getCurrentOverdueCount()),
                12,
                R.color.text_secondary,
                false
        );
        currentMeta.setPadding(0, dp(4), 0, 0);
        item.addView(currentMeta, fullWidth());

        TextView historyMeta = createText(
                getString(R.string.stats_breakdown_history_meta, row.getHistoricalCompletedCount(), row.getHistoricalSkippedCount()),
                12,
                R.color.text_secondary,
                false
        );
        historyMeta.setPadding(0, dp(4), 0, 0);
        item.addView(historyMeta, fullWidth());
        return item;
    }

    private void applyStatisticsDimensionFilter(StatisticsBreakdownDimension dimension, String value) {
        if (dimension == StatisticsBreakdownDimension.GROUP) {
            statisticsFilters = statisticsFilters.withGroup(
                    Objects.equals(statisticsFilters.getGroup(), value) ? "" : value
            );
        } else if (dimension == StatisticsBreakdownDimension.FILE) {
            statisticsFilters = statisticsFilters.withSourceName(
                    Objects.equals(statisticsFilters.getSourceName(), value) ? "" : value
            );
        } else {
            statisticsFilters = statisticsFilters.withTag(
                    Objects.equals(statisticsFilters.getTag(), value) ? "" : value
            );
        }
        resetStatisticsBreakdownExpansion();
        renderStatistics(latestTasks);
    }

    private String displayBreakdownLabel(String label, StatisticsBreakdownDimension dimension) {
        if (label != null && !label.trim().isEmpty()) {
            return label;
        }
        if (dimension == StatisticsBreakdownDimension.FILE) {
            return getString(R.string.stats_untitled_source);
        }
        if (dimension == StatisticsBreakdownDimension.TAG) {
            return TaskGrouping.FALLBACK_TAG_LABEL;
        }
        return TaskGrouping.FALLBACK_GROUP_LABEL;
    }

    private LinearLayout createStatisticsInsightsCard(StatisticsReport report) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(createText(getString(R.string.stats_section_insights), 16, R.color.text_primary, true), fullWidth());
        for (StatisticsInsight insight : report.getInsights()) {
            TextView line = createText(formatStatisticsInsight(insight), 13, R.color.text_primary, false);
            line.setPadding(0, dp(10), 0, 0);
            card.addView(line, fullWidth());
        }
        return card;
    }

    private LinearLayout createStatisticsSubtaskCard(StatisticsReport report) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(createText(getString(R.string.stats_section_subtasks), 16, R.color.text_primary, true), fullWidth());

        StatisticsReport.SubtaskSummary summary = report.getSubtaskSummary();
        if (summary.getTotalCount() == 0) {
            TextView empty = createText(getString(R.string.stats_subtasks_none), 13, R.color.text_secondary, false);
            empty.setPadding(0, dp(10), 0, 0);
            card.addView(empty, fullWidth());
            return card;
        }

        TextView top = createText(
                getString(
                        R.string.stats_subtasks_summary,
                        summary.getTotalCount(),
                        summary.getActiveCount(),
                        summary.getOverdueCount()
                ),
                13,
                R.color.text_primary,
                true
        );
        top.setPadding(0, dp(10), 0, 0);
        card.addView(top, fullWidth());

        TextView progress = createText(
                getString(R.string.stats_subtasks_progress, summary.getAverageParentProgressPercent()),
                12,
                R.color.text_secondary,
                false
        );
        progress.setPadding(0, dp(6), 0, 0);
        card.addView(progress, fullWidth());

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.addView(createInfoChip(getString(R.string.stats_status_completed) + ": " + summary.getCompletedCount()), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(30)
        ));
        LinearLayout.LayoutParams skippedParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(30)
        );
        skippedParams.setMargins(dp(6), 0, 0, 0);
        chips.addView(createInfoChip(getString(R.string.stats_status_skipped) + ": " + summary.getSkippedCount()), skippedParams);
        card.addView(chips, fullWidthWithTopMargin(dp(10)));
        return card;
    }

    private LinearLayout createStatisticsEmptyCard(String title, String body) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        populateStatisticsEmptyTexts(card, title, body);
        return card;
    }

    private LinearLayout createStatisticsInlineEmptyBlock(String title, String body) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, dp(4), 0, 0);
        populateStatisticsEmptyTexts(block, title, body);
        return block;
    }

    private void populateStatisticsEmptyTexts(LinearLayout parent, String title, String body) {
        TextView titleView = createText(title, 15, R.color.text_primary, true);
        titleView.setGravity(android.view.Gravity.CENTER);
        parent.addView(titleView, fullWidth());

        TextView bodyView = createText(body, 13, R.color.text_secondary, false);
        bodyView.setGravity(android.view.Gravity.CENTER);
        bodyView.setPadding(0, dp(6), 0, 0);
        parent.addView(bodyView, fullWidth());
    }

    private String percentageText(double value) {
        return Math.round(value * 100d) + "%";
    }

    private String formatStatisticsMinutes(long minutes) {
        if (minutes < 60L) {
            return getString(R.string.stats_time_minutes_short, minutes);
        }
        long hours = minutes / 60L;
        long rest = minutes % 60L;
        if (rest == 0L) {
            return getString(R.string.stats_time_hours_short, hours);
        }
        return getString(R.string.stats_time_hours_minutes_short, hours, rest);
    }

    private String formatStatisticsInsight(StatisticsInsight insight) {
        if (insight == null) {
            return getString(R.string.stats_unknown_label);
        }
        String safeLabel = insight.getLabel() == null || insight.getLabel().trim().isEmpty()
                ? getString(R.string.stats_unknown_label)
                : insight.getLabel().trim();
        if (insight.getKind() == StatisticsInsight.Kind.TOP_OVERDUE_GROUP) {
            return getString(R.string.stats_insight_top_overdue_group, safeLabel);
        }
        if (insight.getKind() == StatisticsInsight.Kind.TOP_SKIPPED_SOURCE) {
            return getString(R.string.stats_insight_top_skipped_source, safeLabel);
        }
        if (insight.getKind() == StatisticsInsight.Kind.BEST_COMPLETION_TAG) {
            return getString(R.string.stats_insight_best_completion_tag, safeLabel, insight.getPercentValue());
        }
        if (insight.getKind() == StatisticsInsight.Kind.COMPLETION_RATE) {
            return getString(R.string.stats_insight_completion_rate, insight.getPercentValue());
        }
        if (insight.getKind() == StatisticsInsight.Kind.AVERAGE_COMPLETION_TIME) {
            return getString(
                    R.string.stats_insight_average_completion_time,
                    formatStatisticsMinutes(insight.getMinutesValue())
            );
        }
        if (insight.getKind() == StatisticsInsight.Kind.SUBTASK_AVERAGE_PROGRESS) {
            return getString(R.string.stats_insight_subtask_progress, insight.getPercentValue());
        }
        return safeLabel;
    }

    private enum StatisticsBreakdownDimension {
        GROUP,
        FILE,
        TAG
    }

    private LinearLayout createCalendarModeToggle() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        row.addView(createCalendarModeButton(getString(R.string.main_calendar_mode_week), CALENDAR_MODE_WEEK), new LinearLayout.LayoutParams(
                0,
                dp(38),
                1
        ));

        LinearLayout.LayoutParams monthParams = new LinearLayout.LayoutParams(0, dp(38), 1);
        monthParams.setMargins(dp(7), 0, 0, 0);
        row.addView(createCalendarModeButton(getString(R.string.main_calendar_mode_month), CALENDAR_MODE_MONTH), monthParams);

        LinearLayout.LayoutParams yearParams = new LinearLayout.LayoutParams(0, dp(38), 1);
        yearParams.setMargins(dp(7), 0, 0, 0);
        row.addView(createCalendarModeButton(getString(R.string.main_calendar_mode_year), CALENDAR_MODE_YEAR), yearParams);
        return row;
    }

    private Button createCalendarModeButton(String label, int mode) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        RegstarUi.type(button, 14);
        button.setMinHeight(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(12), 0, dp(12), 0);
        styleFilterChip(button, calendarMode == mode);
        button.setOnClickListener(view -> {
            if (calendarMode == mode) {
                return;
            }
            calendarMode = mode;
            if (selectedCalendarDate == null) {
                selectedCalendarDate = LocalDate.now();
            }
            displayedCalendarMonth = YearMonth.from(selectedCalendarDate);
            renderCalendar(latestTasks);
        });
        return button;
    }

    private LinearLayout createCalendarPeriodHeader(Map<LocalDate, List<TaskVisibleOccurrence>> tasksByDate) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView previous = createMonthNavButton("\u2039", calendarMode == CALENDAR_MODE_YEAR
                ? getString(R.string.main_calendar_prev_year)
                : calendarMode == CALENDAR_MODE_WEEK
                        ? getString(R.string.main_calendar_prev_week)
                        : getString(R.string.main_calendar_prev_month));
        previous.setOnClickListener(view -> moveCalendarPeriod(-1));
        row.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));

        TextView title = createText(calendarPeriodTitle(),
                17,
                R.color.text_primary,
                true);
        title.setGravity(android.view.Gravity.CENTER);
        row.addView(title, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        TextView next = createMonthNavButton("\u203A", calendarMode == CALENDAR_MODE_YEAR
                ? getString(R.string.main_calendar_next_year)
                : calendarMode == CALENDAR_MODE_WEEK
                        ? getString(R.string.main_calendar_next_week)
                        : getString(R.string.main_calendar_next_month));
        next.setOnClickListener(view -> moveCalendarPeriod(1));
        row.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        card.addView(row, fullWidth());

        int taskCount = periodTaskCount(tasksByDate);
        String periodLabel = calendarMode == CALENDAR_MODE_YEAR
                ? getString(R.string.main_calendar_period_year)
                : calendarMode == CALENDAR_MODE_WEEK
                        ? getString(R.string.main_calendar_period_week)
                        : getString(R.string.main_calendar_period_month);
        TextView meta = createText(taskCount == 0
                        ? getString(R.string.main_calendar_no_tasks_filtered)
                        : taskCount + " " + taskCountWord(taskCount) + " " + periodLabel,
                13,
                R.color.text_secondary,
                false);
        meta.setGravity(android.view.Gravity.CENTER);
        card.addView(meta, fullWidthWithTopMargin(dp(4)));
        return card;
    }

    private TextView createMonthNavButton(String text, String description) {
        TextView button = createText(text, 28, R.color.text_primary, true);
        button.setGravity(android.view.Gravity.CENTER);
        button.setContentDescription(description);
        button.setClickable(true);
        button.setBackground(createRoundedBackground(
                getColor(R.color.secondary_button_background),
                0,
                8
        ));
        RegstarUi.feedback(button);
        return button;
    }

    private LinearLayout createCalendarGrid(Map<LocalDate, List<TaskVisibleOccurrence>> tasksByDate) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(8), dp(8), dp(8), dp(8));

        LinearLayout weekdays = new LinearLayout(this);
        weekdays.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = getResources().getStringArray(R.array.main_weekdays_short_lower);
        for (String label : labels) {
            TextView text = createText(label, 12, R.color.text_secondary, true);
            text.setGravity(android.view.Gravity.CENTER);
            weekdays.addView(text, new LinearLayout.LayoutParams(
                    0,
                    dp(22),
                    1
            ));
        }
        card.addView(weekdays, fullWidth());

        LocalDate firstVisibleDay = firstVisibleCalendarDay(displayedCalendarMonth);
        for (int week = 0; week < 6; week++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int day = 0; day < 7; day++) {
                LocalDate date = firstVisibleDay.plusDays(week * 7L + day);
                row.addView(createDayCell(date, tasksByDate), new LinearLayout.LayoutParams(
                        0,
                        dp(60),
                        1
                ));
            }
            card.addView(row, fullWidthWithTopMargin(dp(1)));
        }
        return card;
    }

    private LinearLayout createCalendarWeekGrid(Map<LocalDate, List<TaskVisibleOccurrence>> tasksByDate) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(8), dp(8), dp(8), dp(8));

        LinearLayout weekdays = new LinearLayout(this);
        weekdays.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = getResources().getStringArray(R.array.main_weekdays_short_lower);
        for (String label : labels) {
            TextView text = createText(label, 12, R.color.text_secondary, true);
            text.setGravity(android.view.Gravity.CENTER);
            weekdays.addView(text, new LinearLayout.LayoutParams(
                    0,
                    dp(22),
                    1
            ));
        }
        card.addView(weekdays, fullWidth());

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LocalDate weekStart = currentWeekStart();
        for (int day = 0; day < 7; day++) {
            LocalDate date = weekStart.plusDays(day);
            row.addView(createDayCell(date, tasksByDate), new LinearLayout.LayoutParams(
                    0,
                    dp(62),
                    1
            ));
        }
        card.addView(row, fullWidthWithTopMargin(dp(1)));
        return card;
    }

    private View createDayCell(LocalDate date, Map<LocalDate, List<TaskVisibleOccurrence>> tasksByDate) {
        boolean inDisplayedMonth = calendarMode == CALENDAR_MODE_WEEK
                || YearMonth.from(date).equals(displayedCalendarMonth);
        boolean selected = date.equals(selectedCalendarDate);
        boolean today = date.equals(LocalDate.now());

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(android.view.Gravity.CENTER);
        cell.setClickable(true);
        cell.setPadding(dp(2), dp(4), dp(2), dp(4));
        cell.setBackground(createRoundedBackground(
                getColor(today ? R.color.calendar_today_background : R.color.card_background),
                selected ? getColor(R.color.chip_selected_stroke) : 0,
                8
        ));
        cell.setOnClickListener(view -> selectCalendarDate(date));

        CalendarTaskSummary summary = summarizeCalendarDayOccurrences(tasksByDate.get(date));
        TextView dayNumber = createText(String.valueOf(date.getDayOfMonth()),
                14,
                inDisplayedMonth || selected ? R.color.text_primary : R.color.text_secondary,
                selected || today);
        dayNumber.setGravity(android.view.Gravity.CENTER);
        cell.addView(dayNumber, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(24)
        ));

        TextView count = createText(String.valueOf(summary.totalTaskCount),
                10,
                summary.totalTaskCount > 0 ? R.color.text_secondary : R.color.calendar_indicator_inactive,
                summary.totalTaskCount > 0);
        count.setGravity(android.view.Gravity.CENTER);
        cell.addView(count, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(12)
        ));

        cell.addView(createDayStatusIndicators(summary), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(10)
        ));
        return cell;
    }

    private LinearLayout createDayStatusIndicators(CalendarTaskSummary summary) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER);
        addStatusIndicator(row, summary.completedCount > 0, R.color.calendar_indicator_completed, 0);
        addStatusIndicator(row, summary.activeCount > 0, R.color.calendar_indicator_active, dp(3));
        addStatusIndicator(row, summary.skippedCount > 0, R.color.calendar_indicator_skipped, dp(3));
        addStatusIndicator(row, summary.overdueCount > 0, R.color.calendar_indicator_overdue, dp(3));
        return row;
    }

    private void addStatusIndicator(LinearLayout row, boolean active, int activeColor, int leftMargin) {
        View indicator = new View(this);
        indicator.setBackground(createCircleBackground(getColor(active
                ? activeColor
                : R.color.calendar_indicator_inactive)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(6), dp(6));
        params.setMargins(leftMargin, 0, 0, 0);
        row.addView(indicator, params);
    }

    private LinearLayout createSelectedDayTaskList(Map<LocalDate, List<TaskVisibleOccurrence>> tasksByDate) {
        LinearLayout card = createCardContainer();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        LocalDate date = selectedCalendarDate == null ? LocalDate.now() : selectedCalendarDate;
        List<TaskVisibleOccurrence> dayTasks = new ArrayList<>();
        List<TaskVisibleOccurrence> rawDayTasks = tasksByDate.get(date);
        if (rawDayTasks != null) {
            dayTasks.addAll(rawDayTasks);
        }
        dayTasks.sort(this::compareOccurrencesByTime);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        TextView title = createText(capitalize(CALENDAR_DAY_HEADER_FORMAT.format(date)),
                17,
                R.color.text_primary,
                true);
        header.addView(title, fullWidth());
        TextView count = createText(dayTasks.size() + " " + taskCountWord(dayTasks.size()),
                13,
                R.color.text_secondary,
                false);
        header.addView(count, fullWidthWithTopMargin(dp(3)));
        card.addView(header, fullWidth());

        if (dayTasks.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(android.view.Gravity.CENTER);
            empty.setPadding(0, dp(18), 0, dp(10));

            TextView emptyTitle = createText(getString(R.string.main_day_empty_title), 15, R.color.text_primary, true);
            emptyTitle.setGravity(android.view.Gravity.CENTER);
            empty.addView(emptyTitle, fullWidth());

            TextView emptyBody = createText(getString(R.string.main_day_empty_body), 13, R.color.text_secondary, false);
            emptyBody.setGravity(android.view.Gravity.CENTER);
            empty.addView(emptyBody, fullWidthWithTopMargin(dp(5)));
            card.addView(empty, fullWidth());
            return card;
        }

        for (TaskVisibleOccurrence entry : dayTasks) {
            card.addView(createCalendarOccurrenceView(entry), fullWidthWithTopMargin(dp(10)));
        }
        return card;
    }

    private View createCalendarOccurrenceView(TaskVisibleOccurrence entry) {
        if (!entry.isHistorical()) {
            return createCalendarTaskView(entry.getMarkdownTask());
        }
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(12), dp(10), dp(12), dp(10));
        item.setBackground(createRoundedBackground(
                getColor(R.color.card_background),
                getColor(R.color.card_stroke),
                8
        ));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TaskOccurrenceRecord record = entry.getHistoryRecord();
        LocalDateTime due = record.getOccurrenceDueAt();
        String time = due == null
                ? getString(R.string.main_no_time)
                : due.toLocalTime().toString();
        TextView timeView = createText(time, 13, R.color.text_secondary, true);
        timeView.setGravity(android.view.Gravity.CENTER);
        row.addView(timeView, new LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = createText(entry.getTitle(), 15, R.color.text_primary, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(title, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));
        item.addView(row, fullWidth());

        String meta = calendarHistoryMeta(record);
        if (!meta.isEmpty()) {
            TextView metaView = createText(meta, 12, R.color.text_secondary, false);
            metaView.setSingleLine(true);
            metaView.setEllipsize(TextUtils.TruncateAt.END);
            item.addView(metaView, fullWidthWithTopMargin(dp(6)));
        }
        return item;
    }

    private String calendarHistoryMeta(TaskOccurrenceRecord record) {
        String source = record.getSourceName() == null ? "" : record.getSourceName().trim();
        String sourcePart = source.isEmpty() ? "" : compactName(source);
        String statusLabel;
        if (record.getOccurrenceStatus() == OccurrenceStatus.COMPLETED) {
            statusLabel = getString(R.string.status_completed_short);
        } else if (record.getOccurrenceStatus() == OccurrenceStatus.SKIPPED) {
            statusLabel = getString(R.string.status_skipped_short);
        } else if (record.getOccurrenceStatus() == OccurrenceStatus.OVERDUE) {
            statusLabel = getString(R.string.status_overdue_short);
        } else {
            statusLabel = getString(R.string.stats_card_history_hint);
        }
        if (sourcePart.isEmpty()) {
            return statusLabel;
        }
        return sourcePart + " · " + statusLabel;
    }

    private View createCalendarTaskView(ObsidianTask task) {
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setTag(R.id.tag_task_row_key, task.getTaskKey());
        wrapper.addView(createSwipeActionBackground(task), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(12), dp(10), dp(12), dp(10));
        item.setBackground(createRoundedBackground(
                getColor(R.color.chip_background),
                getColor(R.color.chip_stroke),
                8
        ));
        item.setClickable(true);
        item.setOnTouchListener(createSwipeTouchListener(
                item,
                () -> {
                    if (isSelectionMode()) {
                        toggleTaskSelection(task);
                    } else {
                        openPreferredTaskEditor(task);
                    }
                },
                () -> {
                    if (task.isSkipped()) {
                        unskipTask(task);
                    } else {
                        skipTask(task);
                    }
                },
                () -> deleteTask(task),
                () -> enterSelectionMode(task),
                task.getSubtasks().isEmpty() ? null : () -> setTaskExpanded(task, true),
                task.getSubtasks().isEmpty() ? null : () -> setTaskExpanded(task, false),
                false
        ));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView completeButton = createCompletionButton(task);
        LinearLayout.LayoutParams completeParams = new LinearLayout.LayoutParams(dp(28), dp(28));
        completeParams.setMargins(0, 0, dp(10), 0);
        row.addView(completeButton, completeParams);

        String time = task.getReminderAt() == null
                ? getString(R.string.main_no_time)
                : task.getReminderAt().toLocalTime().toString();
        TextView timeView = createText(time, 13, R.color.text_secondary, true);
        timeView.setGravity(android.view.Gravity.CENTER);
        timeView.setTag(R.id.tag_reminder_quick_tab_swipe, Boolean.TRUE);
        row.addView(timeView, new LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = createText(task.getTitle(), 15, R.color.text_primary, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setHorizontallyScrolling(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            title.setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY);
            title.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        }
        row.addView(title, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        if (!task.getSubtasks().isEmpty()) {
            ImageView expandButton = createSubtaskExpandChevron(task);
            LinearLayout.LayoutParams expandParams = new LinearLayout.LayoutParams(dp(26), dp(26));
            expandParams.setMargins(dp(8), 0, 0, 0);
            row.addView(expandButton, expandParams);
        }

        item.addView(row, fullWidth());

        String meta = calendarTaskMeta(task);
        if (!meta.isEmpty()) {
            TextView metaView = createText(meta, 12, R.color.text_secondary, false);
            metaView.setSingleLine(true);
            metaView.setEllipsize(TextUtils.TruncateAt.END);
            item.addView(metaView, fullWidthWithTopMargin(dp(6)));
        }

        if (!task.getSubtasks().isEmpty()) {
            item.addView(createSubtaskSummaryRow(task), fullWidthWithTopMargin(dp(8)));
            if (expandedTaskKeys.contains(task.getTaskKey())) {
                item.addView(createSubtaskList(task), fullWidthWithTopMargin(dp(6)));
            }
        }

        wrapper.addView(item, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        return wrapper;
    }

    private Map<LocalDate, List<TaskVisibleOccurrence>> filterCalendarMergedByGroup(
            Map<LocalDate, List<TaskVisibleOccurrence>> merged
    ) {
        String selectedGroup = UserPreferences.getTaskGroup(this);
        if (selectedGroup == null || selectedGroup.trim().isEmpty()) {
            return merged;
        }
        String groupingMode = UserPreferences.getGroupingMode(this);
        Map<LocalDate, List<TaskVisibleOccurrence>> filtered = new HashMap<>();
        for (Map.Entry<LocalDate, List<TaskVisibleOccurrence>> entry : merged.entrySet()) {
            List<TaskVisibleOccurrence> bucketed = TaskCalendarProjection.filterBySelectedBucket(
                    entry.getValue(),
                    selectedGroup,
                    groupingMode,
                    this::compactName
            );
            if (!bucketed.isEmpty()) {
                filtered.put(entry.getKey(), bucketed);
            }
        }
        return filtered;
    }

    private Map<LocalDate, List<TaskVisibleOccurrence>> calendarMergeForSelection(List<ObsidianTask> visibleMarkdown) {
        return TaskCalendarProjection.mergeTasksByDate(
                visibleMarkdown,
                OccurrenceHistoryStore.getAllHistory(this),
                shouldHidePrivateTasks(),
                UserPreferences.getPrivateMarker(this)
        );
    }

    private LocalDate firstVisibleCalendarDay(YearMonth month) {
        LocalDate firstDay = month.atDay(1);
        int mondayBasedOffset = firstDay.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue();
        return firstDay.minusDays(mondayBasedOffset);
    }

    private void selectCalendarDate(LocalDate date) {
        selectedCalendarDate = date;
        YearMonth dateMonth = YearMonth.from(date);
        if (!dateMonth.equals(displayedCalendarMonth)) {
            displayedCalendarMonth = dateMonth;
        }
        renderCalendar(latestTasks);
    }

    private void moveCalendarMonth(int monthDelta) {
        displayedCalendarMonth = displayedCalendarMonth.plusMonths(monthDelta);
        selectedCalendarDate = bestCalendarSelectionForMonth(
                displayedCalendarMonth,
                calendarMergeForSelection(filterVisibleTasks(latestTasks))
        );
        renderCalendar(latestTasks);
    }

    private void moveCalendarPeriod(int delta) {
        if (calendarMode == CALENDAR_MODE_YEAR) {
            displayedCalendarMonth = displayedCalendarMonth.plusYears(delta);
            LocalDate selected = selectedCalendarDate == null ? LocalDate.now() : selectedCalendarDate;
            YearMonth selectedMonth = YearMonth.of(displayedCalendarMonth.getYear(), selected.getMonthValue());
            selectedCalendarDate = selectedMonth.atDay(Math.min(
                    selected.getDayOfMonth(),
                    selectedMonth.lengthOfMonth()
            ));
            renderCalendar(latestTasks);
            return;
        }
        if (calendarMode == CALENDAR_MODE_WEEK) {
            LocalDate selected = selectedCalendarDate == null ? LocalDate.now() : selectedCalendarDate;
            selectedCalendarDate = selected.plusWeeks(delta);
            displayedCalendarMonth = YearMonth.from(selectedCalendarDate);
            renderCalendar(latestTasks);
            return;
        }
        moveCalendarMonth(delta);
    }

    private void openMonthFromYear(YearMonth month) {
        calendarMode = CALENDAR_MODE_MONTH;
        displayedCalendarMonth = month;
        selectedCalendarDate = bestCalendarSelectionForMonth(
                month,
                calendarMergeForSelection(filterVisibleTasks(latestTasks))
        );
        renderCalendar(latestTasks);
    }

    private LocalDate bestCalendarSelectionForMonth(
            YearMonth month,
            Map<LocalDate, List<TaskVisibleOccurrence>> mergedByDate
    ) {
        LocalDate today = LocalDate.now();
        if (YearMonth.from(today).equals(month)) {
            return today;
        }
        LocalDate firstTaskDate = null;
        for (LocalDate taskDate : mergedByDate.keySet()) {
            List<TaskVisibleOccurrence> dayEntries = mergedByDate.get(taskDate);
            if (dayEntries == null || dayEntries.isEmpty()) {
                continue;
            }
            if (!YearMonth.from(taskDate).equals(month)) {
                continue;
            }
            if (firstTaskDate == null || taskDate.isBefore(firstTaskDate)) {
                firstTaskDate = taskDate;
            }
        }
        return firstTaskDate == null ? month.atDay(1) : firstTaskDate;
    }

    private int compareOccurrencesByTime(TaskVisibleOccurrence first, TaskVisibleOccurrence second) {
        int timeCompare = Comparator
                .nullsLast(LocalDateTime::compareTo)
                .compare(first.getDisplayReminderAt(), second.getDisplayReminderAt());
        if (timeCompare != 0) {
            return timeCompare;
        }
        return first.getTitle().compareToIgnoreCase(second.getTitle());
    }

    private CalendarTaskSummary summarizeCalendarDayOccurrences(List<TaskVisibleOccurrence> entries) {
        CalendarTaskSummary summary = new CalendarTaskSummary();
        if (entries == null || entries.isEmpty()) {
            return summary;
        }
        for (TaskVisibleOccurrence entry : entries) {
            addVisibleOccurrenceToSummary(summary, entry);
        }
        return summary;
    }

    private Map<YearMonth, CalendarTaskSummary> summarizeTasksByMonth(
            Map<LocalDate, List<TaskVisibleOccurrence>> tasksByDate
    ) {
        Map<YearMonth, CalendarTaskSummary> summaries = new HashMap<>();
        int displayedYear = displayedCalendarMonth.getYear();
        for (List<TaskVisibleOccurrence> dayEntries : tasksByDate.values()) {
            if (dayEntries == null) {
                continue;
            }
            for (TaskVisibleOccurrence entry : dayEntries) {
                LocalDateTime due = entry.getDisplayReminderAt();
                if (due == null) {
                    continue;
                }
                YearMonth month = YearMonth.from(due);
                if (month.getYear() != displayedYear) {
                    continue;
                }
                CalendarTaskSummary summary = summaries.get(month);
                if (summary == null) {
                    summary = new CalendarTaskSummary();
                    summaries.put(month, summary);
                }
                addVisibleOccurrenceToSummary(summary, entry);
            }
        }
        return summaries;
    }

    private void addVisibleOccurrenceToSummary(CalendarTaskSummary summary, TaskVisibleOccurrence entry) {
        summary.totalTaskCount++;
        TaskStatus status = entry.getCalendarStatus(LocalDateTime.now(), overdueGracePeriod());
        if (status == TaskStatus.COMPLETED) {
            summary.completedCount++;
        } else if (status == TaskStatus.SKIPPED) {
            summary.skippedCount++;
        } else if (status == TaskStatus.OVERDUE) {
            summary.overdueCount++;
        } else {
            summary.activeCount++;
        }
    }

    private String calendarPeriodTitle() {
        if (calendarMode == CALENDAR_MODE_YEAR) {
            return String.valueOf(displayedCalendarMonth.getYear());
        }
        if (calendarMode == CALENDAR_MODE_WEEK) {
            LocalDate start = currentWeekStart();
            LocalDate end = start.plusDays(6);
            return formatWeekRange(start, end);
        }
        return capitalize(CALENDAR_MONTH_FORMAT.format(displayedCalendarMonth.atDay(1)));
    }

    private int periodTaskCount(Map<LocalDate, List<TaskVisibleOccurrence>> tasksByDate) {
        int count = 0;
        if (calendarMode == CALENDAR_MODE_YEAR) {
            int year = displayedCalendarMonth.getYear();
            for (Map.Entry<LocalDate, List<TaskVisibleOccurrence>> entry : tasksByDate.entrySet()) {
                if (entry.getKey().getYear() == year) {
                    count += entry.getValue().size();
                }
            }
            return count;
        }
        if (calendarMode == CALENDAR_MODE_WEEK) {
            LocalDate start = currentWeekStart();
            LocalDate end = start.plusDays(6);
            for (Map.Entry<LocalDate, List<TaskVisibleOccurrence>> entry : tasksByDate.entrySet()) {
                LocalDate date = entry.getKey();
                if (!date.isBefore(start) && !date.isAfter(end)) {
                    count += entry.getValue().size();
                }
            }
            return count;
        }
        for (Map.Entry<LocalDate, List<TaskVisibleOccurrence>> entry : tasksByDate.entrySet()) {
            if (YearMonth.from(entry.getKey()).equals(displayedCalendarMonth)) {
                count += entry.getValue().size();
            }
        }
        return count;
    }

    private LocalDate currentWeekStart() {
        LocalDate date = selectedCalendarDate == null ? LocalDate.now() : selectedCalendarDate;
        int mondayBasedOffset = date.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue();
        return date.minusDays(mondayBasedOffset);
    }

    private String formatWeekRange(LocalDate start, LocalDate end) {
        if (start.getYear() == end.getYear() && start.getMonth() == end.getMonth()) {
            return start.getDayOfMonth()
                    + "-"
                    + capitalize(CALENDAR_WEEK_DAY_FORMAT.format(end))
                    + " "
                    + end.getYear();
        }
        if (start.getYear() == end.getYear()) {
            return capitalize(CALENDAR_WEEK_DAY_FORMAT.format(start))
                    + " - "
                    + CALENDAR_WEEK_DAY_FORMAT.format(end)
                    + " "
                    + end.getYear();
        }
        return capitalize(CALENDAR_WEEK_DAY_FORMAT.format(start))
                + " "
                + start.getYear()
                + " - "
                + CALENDAR_WEEK_DAY_FORMAT.format(end)
                + " "
                + end.getYear();
    }

    private String calendarTaskMeta(ObsidianTask task) {
        List<String> parts = new ArrayList<>();
        if (hasRepeatInfo(task)) {
            parts.add(formatRepeat(task));
        }
        String group = taskGroupLabel(task);
        if (!group.isEmpty()) {
            parts.add(group);
        }
        if (showTaskSourceNames) {
            parts.add(compactName(task.getSourceName()));
        }
        parts.add(formatStatus(taskStatus(task)));
        return TextUtils.join(" \u00B7 ", parts);
    }

    private String taskCountWord(int count) {
        return getResources().getQuantityString(R.plurals.task_count_word, count);
    }

    private static final class CalendarTaskSummary {
        private int totalTaskCount;
        private int completedCount;
        private int activeCount;
        private int skippedCount;
        private int overdueCount;
    }

    private Duration overdueGracePeriod() {
        return Duration.ofMinutes(ActionPreferences.getOverdueGraceMinutes(this));
    }

    private TaskStatus taskStatus(ObsidianTask task) {
        return task.getStatus(LocalDateTime.now(), overdueGracePeriod());
    }

    private List<ObsidianTask> filterVisibleTasks(List<ObsidianTask> tasks) {
        return TaskGrouping.filterVisibleTasks(
                tasks,
                UserPreferences.getTaskFilter(this),
                shouldHidePrivateTasks(),
                UserPreferences.getPrivateMarker(this),
                LocalDateTime.now(),
                overdueGracePeriod()
        );
    }

    private List<ObsidianTask> filterTasksBySelectedGroup(List<ObsidianTask> tasks) {
        return TaskGrouping.filterBySelectedBucket(
                tasks,
                UserPreferences.getTaskGroup(this),
                UserPreferences.getGroupingMode(this),
                this::sourceBucketLabel
        );
    }

    private List<ObsidianTask> tasksForGroupRow(List<ObsidianTask> tasks) {
        return TaskGrouping.filterVisibleTasks(
                tasks,
                UserPreferences.getTaskFilter(this),
                false,
                UserPreferences.getPrivateMarker(this),
                LocalDateTime.now(),
                overdueGracePeriod()
        );
    }

    /**
     * Tasks used only to populate group chips — never pre-filtered by the selected bucket,
     * otherwise the chip row collapses to a single group while a filter is active.
     */
    private List<ObsidianTask> calendarGroupFilterSourceCandidates(List<ObsidianTask> tasks) {
        if (calendarMode == CALENDAR_MODE_YEAR) {
            return TaskGrouping.filterCalendarContextTasks(
                    tasks,
                    shouldHidePrivateTasks(),
                    UserPreferences.getPrivateMarker(this));
        }
        return tasksForGroupRow(tasks);
    }

    private List<ObsidianTask> calendarBaseVisibleTasksBeforeGroupFilter(List<ObsidianTask> tasks) {
        if (calendarMode == CALENDAR_MODE_YEAR) {
            return TaskGrouping.filterCalendarContextTasks(
                    tasks,
                    shouldHidePrivateTasks(),
                    UserPreferences.getPrivateMarker(this));
        }
        return filterVisibleTasks(tasks);
    }

    private int compareTasksForDisplay(ObsidianTask first, ObsidianTask second) {
        int statusCompare = Integer.compare(displayStatusRank(first), displayStatusRank(second));
        if (statusCompare != 0) {
            return statusCompare;
        }

        int timeCompare = Comparator
                .nullsLast(LocalDateTime::compareTo)
                .compare(first.getReminderAt(), second.getReminderAt());
        if (timeCompare != 0) {
            return timeCompare;
        }

        int sourceCompare = compactName(first.getSourceName())
                .compareToIgnoreCase(compactName(second.getSourceName()));
        if (sourceCompare != 0) {
            return sourceCompare;
        }

        return Integer.compare(first.getLineNumber(), second.getLineNumber());
    }

    private int displayStatusRank(ObsidianTask task) {
        if (task.isCompleted()) {
            return 3;
        }
        if (task.isSkipped()) {
            return 2;
        }
        return 0;
    }

    private void updateGroupFilterRow(List<ObsidianTask> tasks) {
        if (groupFilterRow == null) {
            return;
        }

        List<TaskGrouping.Bucket> buckets = TaskGrouping.collectBuckets(
                tasks,
                UserPreferences.getGroupingMode(this),
                this::sourceBucketLabel
        );

        groupFilterRow.removeAllViews();
        String selectedGroup = UserPreferences.getTaskGroup(this);
        if (buckets.isEmpty()) {
            if (selectedGroup != null && !selectedGroup.isEmpty()) {
                UserPreferences.setTaskGroup(this, "");
            }
            if (groupFilterContainerView != null) {
                groupFilterContainerView.setVisibility(View.GONE);
            }
            return;
        }
        if (groupFilterContainerView != null) {
            groupFilterContainerView.setVisibility(View.VISIBLE);
        }
        boolean selectedBucketStillExists = false;
        for (TaskGrouping.Bucket bucket : buckets) {
            if (bucket.getKey().equals(selectedGroup)) {
                selectedBucketStillExists = true;
                break;
            }
        }
        if (selectedGroup != null && !selectedGroup.isEmpty() && !selectedBucketStillExists) {
            UserPreferences.setTaskGroup(this, "");
        }

        addGroupChip(groupFilterRow, getString(R.string.main_all_groups), "", 0);
        for (TaskGrouping.Bucket bucket : buckets) {
            addGroupChip(groupFilterRow, bucket.getLabel(), bucket.getKey(), dp(6));
        }
    }

    private void addGroupChip(LinearLayout row, String label, String group, int leftMargin) {
        Button chip = new Button(this);
        chip.setText(label);
        chip.setAllCaps(false);
        RegstarUi.type(chip, 12);
        chip.setSingleLine(true);
        chip.setMinHeight(0);
        chip.setMinimumWidth(0);
        chip.setPadding(dp(14), 0, dp(14), 0);
        boolean selected = Objects.equals(UserPreferences.getTaskGroup(this), group);
        styleFilterChip(chip, selected);
        chip.setEnabled(!isSelectionMode());
        chip.setAlpha(isSelectionMode() ? 0.55f : 1f);
        chip.setOnClickListener(view -> {
            if (isSelectionMode()) {
                return;
            }
            UserPreferences.setTaskGroup(this, group);
            readAndRenderNote();
        });
        addChip(row, chip, leftMargin);
    }

    private boolean hasMultipleSources(List<ObsidianTask> tasks) {
        String firstSource = null;
        for (ObsidianTask task : tasks) {
            String sourceName = task.getSourceName();
            if (firstSource == null) {
                firstSource = sourceName;
            } else if (!firstSource.equals(sourceName)) {
                return true;
            }
        }
        return false;
    }

    private String taskGroupLabel(ObsidianTask task) {
        return TaskGrouping.bucketFor(
                task,
                UserPreferences.getGroupingMode(this),
                this::sourceBucketLabel
        ).getLabel();
    }

    private String formatGroupMeta(ObsidianTask task) {
        String mode = UserPreferences.getGroupingMode(this);
        if (UserPreferences.GROUPING_TAG.equals(mode)) {
            return getString(R.string.main_group_meta_tag, taskGroupLabel(task));
        }
        if (UserPreferences.GROUPING_FILE.equals(mode)) {
            return getString(R.string.main_group_meta_file, taskGroupLabel(task));
        }
        if (UserPreferences.GROUPING_SMART.equals(mode)) {
            return getString(R.string.main_group_meta_context, taskGroupLabel(task));
        }
        return getString(R.string.main_group_meta_group, taskGroupLabel(task));
    }

    private boolean shouldHidePrivateTasks() {
        String selectedGroup = UserPreferences.getTaskGroup(this);
        return selectedGroup == null || selectedGroup.isEmpty();
    }

    private String sourceBucketLabel(ObsidianTask task) {
        return compactName(task.getSourceName());
    }

    private View createSourceHeader(String sourceName) {
        TextView header = new TextView(this);
        header.setText(sourceName == null || sourceName.isEmpty()
                ? getString(R.string.task_file_name_fallback)
                : sourceName);
        header.setTextColor(getColor(R.color.text_primary));
        header.setText(sourceName == null || sourceName.isEmpty()
                ? getString(R.string.task_file_name_fallback)
                : compactName(sourceName));
        RegstarUi.type(header, 16);
        header.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.setPadding(0, dp(14), 0, dp(8));
        return header;
    }

    private View createLegacyTaskView(ObsidianTask task) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(14), dp(12), dp(14), dp(12));
        item.setBackground(createCardBackground());

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(task.getTitle());
        title.setTextColor(getColor(R.color.text_primary));
        RegstarUi.type(title, 16);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        titleRow.addView(title, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        item.addView(titleRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        TextView meta = new TextView(this);
        meta.setText(formatMeta(task));
        meta.setTextColor(getColor(R.color.text_secondary));
        RegstarUi.type(meta, 14);
        meta.setPadding(0, dp(6), 0, 0);
        item.addView(meta, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(0, 0, 0, dp(10));
        item.setLayoutParams(params);
        return item;
    }

    private GradientDrawable createCardBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(getColor(R.color.card_background));
        drawable.setCornerRadius(dp(8));
        drawable.setStroke(dp(1), getColor(R.color.card_stroke));
        return drawable;
    }

    private View createTaskView(ObsidianTask task) {
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setTag(R.id.tag_task_row_key, task.getTaskKey());
        boolean selected = selectedTaskKeys.contains(task.getTaskKey());

        FrameLayout swipeBackground = createSwipeActionBackground(task);
        wrapper.addView(swipeBackground, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        LinearLayout item = createCardContainer();
        if (selected) {
            item.setBackground(createRoundedBackground(
                    getColor(R.color.chip_selected_background),
                    getColor(R.color.chip_selected_stroke),
                    8
            ));
        }
        item.setClickable(true);
        item.setOnTouchListener(createSwipeTouchListener(
                item,
                () -> {
                    if (isSelectionMode()) {
                        toggleTaskSelection(task);
                    } else {
                        openPreferredTaskEditor(task);
                    }
                },
                () -> {
                    if (task.isSkipped()) {
                        unskipTask(task);
                    } else {
                        skipTask(task);
                    }
                },
                () -> deleteTask(task),
                () -> enterSelectionMode(task),
                task.getSubtasks().isEmpty() ? null : () -> setTaskExpanded(task, true),
                task.getSubtasks().isEmpty() ? null : () -> setTaskExpanded(task, false),
                false
        ));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView completeButton = createCompletionButton(task);
        LinearLayout.LayoutParams completeParams = new LinearLayout.LayoutParams(dp(30), dp(30));
        completeParams.setMargins(0, 0, dp(10), 0);
        titleRow.addView(completeButton, completeParams);

        TextView title = createText(task.getTitle(), 16, R.color.text_primary, true);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setHorizontallyScrolling(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            title.setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY);
            title.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        }
        titleRow.addView(title, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));

        TextView statusChip = createStatusChip(taskStatus(task));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(22)
        );
        statusParams.setMargins(dp(8), 0, 0, 0);
        titleRow.addView(statusChip, statusParams);

        if (!task.getSubtasks().isEmpty()) {
            ImageView expandButton = createSubtaskExpandChevron(task);
            LinearLayout.LayoutParams expandParams = new LinearLayout.LayoutParams(dp(26), dp(26));
            expandParams.setMargins(dp(8), 0, 0, 0);
            titleRow.addView(expandButton, expandParams);
        }

        item.addView(titleRow, fullWidth());
        item.addView(createMetaLine(
                        R.drawable.ic_clock,
                        task.getReminderAt() == null
                                ? getString(R.string.main_not_set)
                                : DATE_TIME_FORMAT.format(task.getReminderAt()),
                        true),
                fullWidthWithTopMargin(dp(10)));

        if (hasRepeatInfo(task)) {
            item.addView(createMetaLine(R.drawable.ic_repeat, formatRepeat(task)), fullWidthWithTopMargin(dp(6)));
        }

        if (showTaskSourceNames) {
            item.addView(createMetaLine(R.drawable.ic_file, compactName(task.getSourceName())), fullWidthWithTopMargin(dp(6)));
        }
        if (!isGroupMetaRedundantWithFileLine(task)) {
            item.addView(createMetaLine(R.drawable.ic_label, formatGroupMeta(task)), fullWidthWithTopMargin(dp(6)));
        }

        String secondary = formatSecondaryTaskMeta(task);
        if (!secondary.isEmpty()) {
            TextView secondaryMeta = createText(secondary, 11, R.color.text_secondary, false);
            secondaryMeta.setMaxLines(2);
            secondaryMeta.setEllipsize(TextUtils.TruncateAt.END);
            item.addView(secondaryMeta, fullWidthWithTopMargin(dp(8)));
        }

        if (!task.getSubtasks().isEmpty()) {
            item.addView(createSubtaskSummaryRow(task), fullWidthWithTopMargin(dp(8)));
            if (expandedTaskKeys.contains(task.getTaskKey())) {
                item.addView(createSubtaskList(task), fullWidthWithTopMargin(dp(6)));
            }
        }

        wrapper.addView(item, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(0, 0, 0, dp(10));
        wrapper.setLayoutParams(params);
        return wrapper;
    }

    private FrameLayout createSwipeActionBackground(ObsidianTask task) {
        FrameLayout background = new FrameLayout(this);
        background.setBackground(createRoundedBackground(
                getColor(R.color.card_background),
                getColor(R.color.card_stroke),
                8
        ));

        TextView skipAction = createSwipeActionLabel(
                task.isSkipped() ? getString(R.string.common_cancel) : getString(R.string.common_skip),
                R.color.status_skipped_background,
                R.color.status_skipped_text
        );
        skipAction.setGravity(android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.LEFT);
        skipAction.setPadding(dp(16), 0, dp(16), 0);
        skipAction.setOnClickListener(view -> {
            if (task.isSkipped()) {
                unskipTask(task);
            } else {
                skipTask(task);
            }
        });
        FrameLayout.LayoutParams skipParams = new FrameLayout.LayoutParams(
                dp(132),
                ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.Gravity.LEFT
        );
        background.addView(skipAction, skipParams);

        TextView deleteAction = createSwipeActionLabel(
                getString(R.string.main_cd_delete),
                R.color.status_overdue_background,
                R.color.status_overdue_text
        );
        deleteAction.setGravity(android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.RIGHT);
        deleteAction.setPadding(dp(16), 0, dp(16), 0);
        deleteAction.setOnClickListener(view -> deleteTask(task));
        FrameLayout.LayoutParams deleteParams = new FrameLayout.LayoutParams(
                dp(132),
                ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.Gravity.RIGHT
        );
        background.addView(deleteAction, deleteParams);
        return background;
    }

    /**
     * Single soft chevron for expanded/collapsed subtasks; fixed hit size, rotation only.
     */
    private ImageView createSubtaskExpandChevron(ObsidianTask task) {
        boolean expanded = expandedTaskKeys.contains(task.getTaskKey());
        ImageView button = new ImageView(this);
        button.setImageResource(R.drawable.ic_subtask_chevron);
        button.setColorFilter(getColor(R.color.text_secondary));
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.setRotation(expanded ? 0f : -90f);
        button.setContentDescription(expanded
                ? getString(R.string.main_subtasks_collapse)
                : getString(R.string.main_subtasks_expand));
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setPadding(dp(2), dp(2), dp(2), dp(2));
        button.setOnClickListener(view -> toggleTaskExpanded(task));
        return button;
    }

    private String formatSubtaskProgress(ObsidianTask task) {
        int total = task.getSubtasks().size();
        int completed = 0;
        for (ObsidianTask subtask : task.getSubtasks()) {
            if (subtask.isCompleted()) {
                completed++;
            }
        }
        return getString(R.string.main_subtask_progress, completed, total);
    }

    private View createSubtaskSummaryRow(ObsidianTask task) {
        TextView progress = createText(formatSubtaskProgress(task), 12, R.color.text_secondary, false);
        progress.setSingleLine(true);
        progress.setEllipsize(TextUtils.TruncateAt.END);
        progress.setPadding(0, dp(2), 0, 0);
        progress.setClickable(false);
        progress.setFocusable(false);
        return progress;
    }

    private void toggleTaskExpanded(ObsidianTask task) {
        if (task == null || task.getSubtasks().isEmpty()) {
            return;
        }
        if (expandedTaskKeys.contains(task.getTaskKey())) {
            expandedTaskKeys.remove(task.getTaskKey());
        } else {
            expandedTaskKeys.add(task.getTaskKey());
        }
        rerenderCurrentSection();
    }

    private void setTaskExpanded(ObsidianTask task, boolean expanded) {
        if (task == null || task.getSubtasks().isEmpty()) {
            return;
        }
        boolean changed;
        if (expanded) {
            changed = expandedTaskKeys.add(task.getTaskKey());
        } else {
            changed = expandedTaskKeys.remove(task.getTaskKey());
        }
        if (changed) {
            rerenderCurrentSection();
        }
    }

    private void rerenderCurrentSection() {
        if (selectedSection == SECTION_CALENDAR) {
            renderCalendar(latestTasks);
        } else if (selectedSection == SECTION_STATS) {
            renderStatistics(latestTasks);
        } else {
            renderTasks(latestTasks);
        }
    }

    private LinearLayout createSubtaskList(ObsidianTask task) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.HORIZONTAL);
        list.setPadding(dp(10), dp(2), 0, 0);
        View rail = new View(this);
        rail.setBackground(createRoundedBackground(
                getColor(R.color.card_stroke),
                0,
                99
        ));
        LinearLayout.LayoutParams railParams = new LinearLayout.LayoutParams(dp(2), ViewGroup.LayoutParams.MATCH_PARENT);
        railParams.setMargins(dp(2), dp(4), dp(8), dp(4));
        list.addView(rail, railParams);

        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        for (ObsidianTask subtask : task.getSubtasks()) {
            items.addView(createSubtaskRow(task, subtask), fullWidthWithBottomMargin(dp(5)));
        }
        list.addView(items, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        ));
        return list;
    }

    /** @param parentTask root task owning this row; used for swipe-up to collapse nested list */
    private View createSubtaskRow(ObsidianTask parentTask, ObsidianTask subtask) {
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setTag(R.id.tag_task_row_key, subtask.getTaskKey());
        wrapper.addView(createSwipeActionBackground(subtask), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dp(9), dp(7), dp(8), dp(7));
        row.setBackground(createRoundedBackground(
                getColor(R.color.background),
                getColor(R.color.chip_stroke),
                8
        ));
        row.setClickable(true);
        row.setOnTouchListener(createSwipeTouchListener(
                row,
                () -> openPreferredTaskEditor(subtask),
                () -> {
                    if (subtask.isSkipped()) {
                        unskipTask(subtask);
                    } else {
                        skipTask(subtask);
                    }
                },
                () -> deleteTask(subtask),
                () -> enterSelectionMode(subtask),
                null,
                () -> setTaskExpanded(parentTask, false),
                true
        ));

        TextView status = createCompletionButton(subtask);
        row.addView(status, new LinearLayout.LayoutParams(dp(24), dp(24)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = createText(subtask.getTitle(), 13, R.color.text_primary, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setHorizontallyScrolling(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            title.setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY);
            title.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        }
        texts.addView(title, fullWidth());
        String meta = subtaskMeta(subtask);
        if (!meta.isEmpty()) {
            TextView metaView = createText(meta, 11, R.color.text_secondary, false);
            metaView.setSingleLine(true);
            metaView.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(metaView, fullWidthWithTopMargin(dp(1)));
        }
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        textParams.setMargins(dp(10), 0, dp(8), 0);
        row.addView(texts, textParams);

        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_subtask_chevron);
        chevron.setColorFilter(getColor(R.color.text_secondary));
        chevron.setScaleType(ImageView.ScaleType.FIT_CENTER);
        chevron.setRotation(-90f);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(dp(22), dp(22));
        chp.gravity = android.view.Gravity.CENTER_VERTICAL;
        row.addView(chevron, chp);

        wrapper.addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        return wrapper;
    }

    private String subtaskMeta(ObsidianTask subtask) {
        List<String> parts = new ArrayList<>();
        if (subtask.getReminderAt() != null) {
            parts.add(DATE_TIME_FORMAT.format(subtask.getReminderAt()));
        }
        if (hasRepeatInfo(subtask)) {
            parts.add(formatRepeat(subtask));
        }
        parts.add(formatStatus(taskStatus(subtask)));
        return TextUtils.join(" \u00B7 ", parts);
    }

    private TextView createSwipeActionLabel(String text, int backgroundColor, int textColor) {
        TextView label = createText(text, 13, textColor, true);
        label.setSingleLine(true);
        label.setBackground(createRoundedBackground(getColor(backgroundColor), 0, 8));
        return label;
    }

    private View.OnTouchListener createSwipeTouchListener(
            View foreground,
            Runnable clickAction,
            Runnable rightAction,
            Runnable leftAction,
            Runnable longPressAction
    ) {
        return createSwipeTouchListener(
                foreground,
                clickAction,
                rightAction,
                leftAction,
                longPressAction,
                null,
                null,
                false
        );
    }

    private View.OnTouchListener createSwipeTouchListener(
            View foreground,
            Runnable clickAction,
            Runnable rightAction,
            Runnable leftAction,
            Runnable longPressAction,
            Runnable swipeDownAction,
            Runnable swipeUpAction,
            boolean deferPullInterceptForThisGesture
    ) {
        int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        int horizontalRevealSlop = Math.max(dp(12), Math.round(touchSlop * 0.55f));
        int actionWidth = dp(132);
        int revealThreshold = dp(56);
        // Expand: swipe down; collapse: swipe up — keep collapse easier than expand on release.
        int verticalExpandThreshold = dp(28);
        int verticalCollapseThreshold = dp(14);
        int verticalCommitUpSlop = Math.max(dp(10), Math.round(touchSlop * 0.52f));
        int verticalCommitDownSlop = Math.max(dp(14), touchSlop);
        int longPressTimeout = ViewConfiguration.getLongPressTimeout();

        return new View.OnTouchListener() {
            private float downX;
            private float downY;
            private float startTranslationX;
            private boolean dragging;
            private boolean horizontalDragging;
            private boolean verticalDragging;
            private boolean longPressed;
            private final Handler longPressHandler = new Handler(Looper.getMainLooper());
            private final Runnable longPressRunnable = () -> {
                longPressed = true;
                foreground.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                if (longPressAction != null) {
                    longPressAction.run();
                }
            };

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = event.getRawX();
                    downY = event.getRawY();
                    startTranslationX = foreground.getTranslationX();
                    dragging = false;
                    horizontalDragging = false;
                    verticalDragging = false;
                    longPressed = false;
                    foreground.animate().cancel();
                    longPressHandler.postDelayed(longPressRunnable, longPressTimeout);
                    // Tasks + multi-select must not disable NSV interception on DOWN, otherwise the list cannot scroll.
                    boolean verticalForParentGestures =
                            swipeDownAction != null || swipeUpAction != null;
                    boolean blockPull =
                            deferPullInterceptForThisGesture
                                    || (verticalForParentGestures
                                    && !(selectedSection == SECTION_TASKS && isSelectionMode()));
                    if (blockPull) {
                        propagateAncestorDisallowIntercept(foreground, true);
                    }
                    return true;
                }

                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    float dx = event.getRawX() - downX;
                    float dy = event.getRawY() - downY;
                    if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                        longPressHandler.removeCallbacks(longPressRunnable);
                    }
                    if (!isSelectionMode() && !dragging) {
                        if (swipeDownAction != null && swipeUpAction != null) {
                            if (dy > Math.round(touchSlop * 0.45f) && dy > Math.abs(dx)) {
                                propagateAncestorDisallowIntercept(foreground, true);
                            } else if (dy < -Math.round(touchSlop * 0.38f)
                                    && (-dy) > Math.abs(dx)) {
                                propagateAncestorDisallowIntercept(foreground, true);
                            }
                        } else if (swipeUpAction != null && swipeDownAction == null) {
                            if (dy < -Math.round(touchSlop * 0.38f)
                                    && (-dy) > Math.abs(dx)) {
                                propagateAncestorDisallowIntercept(foreground, true);
                            }
                        } else if (swipeDownAction != null && swipeUpAction == null) {
                            if (dy > Math.round(touchSlop * 0.45f) && dy > Math.abs(dx)) {
                                propagateAncestorDisallowIntercept(foreground, true);
                            }
                        }
                    }
                    if (isSelectionMode()) {
                        return true;
                    }
                    if (!dragging) {
                        boolean supportsVertical = swipeDownAction != null || swipeUpAction != null;
                        if (Math.abs(dx) > horizontalRevealSlop && Math.abs(dx) > Math.abs(dy) * 1.12f) {
                            dragging = true;
                            horizontalDragging = true;
                            propagateAncestorDisallowIntercept(foreground, true);
                        } else if (swipeDownAction != null && swipeUpAction != null) {
                            boolean downDom = dy > 0 && dy > Math.abs(dx) * 1.06f;
                            boolean upDom = dy < 0 && (-dy) > Math.abs(dx) * 1.06f;
                            boolean commitDown = downDom && dy >= verticalCommitDownSlop;
                            boolean commitUp = upDom && (-dy) >= verticalCommitUpSlop;
                            if (commitDown || commitUp) {
                                dragging = true;
                                verticalDragging = true;
                                propagateAncestorDisallowIntercept(foreground, true);
                            } else {
                                return true;
                            }
                        } else if (swipeUpAction != null && swipeDownAction == null) {
                            boolean upDom = dy < 0 && (-dy) > Math.abs(dx) * 1.06f;
                            if (upDom && (-dy) >= verticalCommitUpSlop) {
                                dragging = true;
                                verticalDragging = true;
                                propagateAncestorDisallowIntercept(foreground, true);
                            } else {
                                return true;
                            }
                        } else if (swipeDownAction != null && swipeUpAction == null) {
                            boolean downDom = dy > 0 && dy > Math.abs(dx) * 1.06f;
                            if (downDom && dy >= verticalCommitDownSlop) {
                                dragging = true;
                                verticalDragging = true;
                                propagateAncestorDisallowIntercept(foreground, true);
                            } else {
                                return true;
                            }
                        } else if (supportsVertical
                                && Math.abs(dy) > touchSlop
                                && Math.abs(dy) > Math.abs(dx) * 1.05f) {
                            dragging = true;
                            verticalDragging = true;
                            propagateAncestorDisallowIntercept(foreground, true);
                        } else {
                            return true;
                        }
                    }

                    if (horizontalDragging) {
                        float target = clamp(startTranslationX + dx, -actionWidth, actionWidth);
                        foreground.setTranslationX(target);
                    }
                    return true;
                }

                if (event.getAction() == MotionEvent.ACTION_CANCEL) {
                    longPressHandler.removeCallbacks(longPressRunnable);
                    propagateAncestorDisallowIntercept(foreground, false);
                    animateSwipeTo(foreground, 0, null);
                    return true;
                }

                if (event.getAction() != MotionEvent.ACTION_UP) {
                    return true;
                }

                longPressHandler.removeCallbacks(longPressRunnable);
                propagateAncestorDisallowIntercept(foreground, false);
                if (longPressed) {
                    return true;
                }

                float dx = event.getRawX() - downX;
                float dy = event.getRawY() - downY;
                if (!dragging && Math.abs(dx) < touchSlop && Math.abs(dy) < touchSlop) {
                    if (Math.abs(foreground.getTranslationX()) > 0.5f) {
                        animateSwipeTo(foreground, 0, null);
                    } else {
                        clickAction.run();
                    }
                    return true;
                }

                if (verticalDragging) {
                    animateSwipeTo(foreground, 0, null);
                    if (dy >= verticalExpandThreshold && swipeDownAction != null) {
                        swipeDownAction.run();
                    } else if (dy <= -verticalCollapseThreshold && swipeUpAction != null) {
                        swipeUpAction.run();
                    }
                    return true;
                }

                float translation = foreground.getTranslationX();
                if (Math.abs(translation) >= actionWidth * 0.92f) {
                    Runnable action = translation > 0 ? rightAction : leftAction;
                    animateSwipeTo(foreground, 0, action);
                } else if (Math.abs(translation) >= revealThreshold) {
                    animateSwipeTo(foreground, translation > 0 ? actionWidth : -actionWidth, null);
                } else {
                    animateSwipeTo(foreground, 0, null);
                }
                return true;
            }
        };
    }

    private void animateSwipeTo(View view, float target, Runnable endAction) {
        view.animate()
                .translationX(target)
                .setDuration(160L)
                .withEndAction(endAction)
                .start();
    }

    private float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private TextView createCompletionButton(ObsidianTask task) {
        TaskStatus status = taskStatus(task);
        TextView button = createText(statusIcon(status), 16, statusIconColor(status), true);
        button.setGravity(android.view.Gravity.CENTER);
        button.setContentDescription(isSelectionMode()
                ? getString(R.string.main_select)
                : statusIconDescription(status));
        button.setBackground(createCircleOutlineBackground(
                getColor(statusIconBackground(status)),
                getColor(statusIconStroke(status))
        ));
        button.setOnLongClickListener(view -> {
            enterSelectionMode(task);
            return true;
        });
        button.setOnClickListener(view -> {
            if (isSelectionMode()) {
                toggleTaskSelection(task);
                return;
            }
            if (status == TaskStatus.COMPLETED) {
                unmarkTaskDone(task);
            } else if (status == TaskStatus.SKIPPED) {
                unskipTask(task);
            } else {
                markTaskDone(task);
            }
        });
        return button;
    }

    private String statusIcon(TaskStatus status) {
        if (status == TaskStatus.COMPLETED) {
            return "\u2713";
        }
        if (status == TaskStatus.SKIPPED) {
            return "\u00D7";
        }
        if (status == TaskStatus.OVERDUE) {
            return "!";
        }
        return "";
    }

    private int statusIconBackground(TaskStatus status) {
        if (status == TaskStatus.COMPLETED) {
            return R.color.status_completed_background;
        }
        if (status == TaskStatus.SKIPPED) {
            return R.color.status_skipped_background;
        }
        if (status == TaskStatus.OVERDUE) {
            return R.color.status_overdue_background;
        }
        return android.R.color.transparent;
    }

    private int statusIconStroke(TaskStatus status) {
        if (status == TaskStatus.COMPLETED) {
            return R.color.status_completed_text;
        }
        if (status == TaskStatus.SKIPPED) {
            return R.color.status_skipped_text;
        }
        if (status == TaskStatus.OVERDUE) {
            return R.color.status_overdue_text;
        }
        return R.color.text_secondary;
    }

    private int statusIconColor(TaskStatus status) {
        return statusIconStroke(status);
    }

    private String statusIconDescription(TaskStatus status) {
        if (status == TaskStatus.COMPLETED) {
            return getString(R.string.main_status_desc_uncomplete);
        }
        if (status == TaskStatus.SKIPPED) {
            return getString(R.string.main_status_desc_unskip);
        }
        if (status == TaskStatus.OVERDUE) {
            return getString(R.string.main_status_desc_complete_overdue);
        }
        return getString(R.string.main_status_desc_complete);
    }

    private TextView createStatusChip(TaskStatus status) {
        int background;
        int textColor;
        String label;
        if (status == TaskStatus.COMPLETED) {
            background = R.color.status_completed_background;
            textColor = R.color.status_completed_text;
            label = capitalize(getString(R.string.status_completed));
        } else if (status == TaskStatus.SKIPPED) {
            background = R.color.status_skipped_background;
            textColor = R.color.status_skipped_text;
            label = capitalize(getString(R.string.status_skipped));
        } else if (status == TaskStatus.OVERDUE) {
            background = R.color.status_overdue_background;
            textColor = R.color.status_overdue_text;
            label = capitalize(getString(R.string.status_overdue));
        } else {
            background = R.color.status_waiting_background;
            textColor = R.color.status_waiting_text;
            label = capitalize(getString(R.string.status_waiting));
        }

        TextView chip = createText(label, 10, textColor, true);
        chip.setGravity(android.view.Gravity.CENTER);
        chip.setPadding(dp(7), 0, dp(7), 0);
        chip.setBackground(createRoundedBackground(getColor(background), 0, 8));
        RegstarUi.feedback(chip);
        return chip;
    }

    private LinearLayout createMetaLine(int iconRes, String value) {
        return createMetaLine(iconRes, value, false);
    }

    /** @param reminderQuickSwipe true for the reminder-time row — reserved for horizontal gesture tuning (main tabs are not switched by swipe). */
    private LinearLayout createMetaLine(int iconRes, String value, boolean reminderQuickSwipe) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        if (reminderQuickSwipe) {
            row.setTag(R.id.tag_reminder_quick_tab_swipe, Boolean.TRUE);
        }
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(getColor(R.color.text_secondary));
        row.addView(icon, new LinearLayout.LayoutParams(dp(15), dp(15)));

        TextView textView = createText(value, 12, R.color.text_secondary, false);
        textView.setMaxLines(1);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        textView.setSingleLine(true);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1
        );
        textParams.setMargins(dp(8), 0, 0, 0);
        row.addView(textView, textParams);
        return row;
    }

    @SuppressWarnings("deprecation")
    private void openTaskEditor(ObsidianTask task) {
        Intent intent = new Intent(this, TaskEditActivity.class);
        if (task != null) {
            intent.putExtra(TaskEditActivity.EXTRA_TASK_KEY, task.getTaskKey());
        }
        startActivityForResult(intent, REQUEST_EDIT_TASK);
    }

    @SuppressWarnings("deprecation")
    private void openTaskEditorForDate(LocalDate date) {
        Intent intent = new Intent(this, TaskEditActivity.class);
        intent.putExtra(TaskEditActivity.EXTRA_DUE_DATE,
                (date == null ? LocalDate.now() : date).toString());
        startActivityForResult(intent, REQUEST_EDIT_TASK);
    }

    private void openPreferredTaskEditor(ObsidianTask task) {
        if (task != null && EditPreferences.MODE_MARKDOWN.equals(EditPreferences.getEditMode(this))) {
            openMarkdownEditor(task);
            return;
        }
        openTaskEditor(task);
    }

    @SuppressWarnings("deprecation")
    private void openMarkdownEditor(ObsidianTask task) {
        Intent intent = new Intent(this, MarkdownFileEditActivity.class);
        if (task != null) {
            intent.putExtra(MarkdownFileEditActivity.EXTRA_TASK_KEY, task.getTaskKey());
        }
        startActivityForResult(intent, REQUEST_EDIT_TASK);
    }

    private void bulkMarkSelectedDone() {
        List<String> taskKeys = selectedTaskKeyList();
        if (taskKeys.isEmpty()) {
            exitSelectionMode();
            return;
        }

        NoteStore.BulkEditResult result = NoteStore.markTasksDone(this, taskKeys);
        for (String taskKey : result.getUpdatedTaskKeys()) {
            ReminderScheduler.cancelReminder(this, taskKey);
        }
        finishBulkOperation(result, getString(R.string.main_bulk_done_action));
    }

    private void bulkSkipSelected() {
        List<String> taskKeys = selectedTaskKeyList();
        if (taskKeys.isEmpty()) {
            exitSelectionMode();
            return;
        }

        NoteStore.BulkEditResult result = NoteStore.markTasksSkipped(this, taskKeys);
        for (String taskKey : result.getUpdatedTaskKeys()) {
            ReminderScheduler.cancelReminder(this, taskKey);
        }
        finishBulkOperation(result, getString(R.string.status_skipped_short));
    }

    private void bulkSnoozeSelected() {
        List<ObsidianTask> tasks = selectedTasks();
        if (tasks.isEmpty()) {
            exitSelectionMode();
            return;
        }

        int updatedCount = 0;
        int skippedCount = 0;
        List<String> snoozedTaskKeys = new ArrayList<>();
        for (ObsidianTask task : tasks) {
            if (task.isCompleted() || task.isSkipped()) {
                skippedCount++;
                continue;
            }
            Duration snoozeDuration = effectiveSnoozeDuration(task);
            ReminderScheduler.scheduleSnooze(
                    this,
                    task.getTaskKey(),
                    notificationIdFor(task),
                    task.getLineNumber(),
                    task.getTitle(),
                    snoozeDuration,
                    task.getRepeatIntervalMillis(),
                    task.getRepeatMode()
            );
            snoozedTaskKeys.add(task.getTaskKey());
            updatedCount++;
        }

        NoteStore.BulkEditResult recordResult = null;
        if (ActionPreferences.shouldRecordSnoozeCount(this) && !snoozedTaskKeys.isEmpty()) {
            recordResult = NoteStore.incrementSnoozeCounts(this, snoozedTaskKeys);
        }

        selectedTaskKeys.clear();
        selectionRangeAnchorKey = null;
        resetRangeSelectionGestureState();
        refreshTopAppBar();
        updateFabVisibility();
        readAndRenderNote();
        String message = getString(R.string.main_bulk_snoozed, updatedCount, taskCountWord(updatedCount));
        if (skippedCount > 0) {
            message += ", " + getString(R.string.main_bulk_skipped_count, skippedCount);
        }
        if (recordResult != null && recordResult.hasFailures()) {
            message += ", " + getString(R.string.main_bulk_counter_partial);
        }
        showSnackbar(message, null, null);
    }

    private void confirmBulkDeleteSelected() {
        List<ObsidianTask> tasks = selectedTasks();
        if (tasks.isEmpty()) {
            exitSelectionMode();
            return;
        }

        Set<String> sourceNames = new LinkedHashSet<>();
        for (ObsidianTask task : tasks) {
            sourceNames.add(task.getSourceName());
        }
        String message = getString(R.string.main_bulk_delete_message, tasks.size(), taskCountWord(tasks.size()));
        if (sourceNames.size() > 1) {
            message += "\n" + getString(R.string.main_bulk_delete_cross_file);
        }

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.main_bulk_delete_title))
                .setMessage(message)
                .setNegativeButton(getString(R.string.common_cancel), null)
                .setPositiveButton(getString(R.string.main_cd_delete), (dialog, which) -> bulkDeleteSelected())
                .show();
    }

    private void bulkDeleteSelected() {
        List<String> taskKeys = selectedTaskKeyList();
        if (taskKeys.isEmpty()) {
            exitSelectionMode();
            return;
        }

        NoteStore.BulkEditResult result = NoteStore.deleteTaskLines(this, taskKeys);
        for (String taskKey : result.getUpdatedTaskKeys()) {
            ReminderScheduler.cancelReminder(this, taskKey);
        }
        finishBulkOperation(result, getString(R.string.main_bulk_deleted_action));
    }

    private List<String> selectedTaskKeyList() {
        return new ArrayList<>(selectedTaskKeys);
    }

    private void finishBulkOperation(NoteStore.BulkEditResult result, String successAction) {
        selectedTaskKeys.clear();
        selectionRangeAnchorKey = null;
        resetRangeSelectionGestureState();
        if (result.hasUpdates()) {
            NoteChangeMonitor.syncNow(this, true);
        }
        refreshTopAppBar();
        updateFabVisibility();
        readAndRenderNote();
        showSnackbar(formatBulkResult(result, successAction), null, null);
    }

    private String formatBulkResult(NoteStore.BulkEditResult result, String successAction) {
        StringBuilder message = new StringBuilder();
        message.append(result.getUpdatedCount())
                .append(' ')
                .append(taskCountWord(result.getUpdatedCount()))
                .append(' ')
                .append(successAction);
        if (result.getSkippedCount() > 0) {
            message.append(", ").append(getString(R.string.main_bulk_skipped_count, result.getSkippedCount()));
        }
        int failed = result.getFailedCount() + result.getNotFoundCount();
        if (failed > 0) {
            message.append(", ").append(getString(R.string.main_bulk_failed_count, failed));
        }
        return message.toString();
    }

    private void markTaskDone(ObsidianTask task) {
        TaskEditResult result = NoteStore.markTaskDone(this, task.getTaskKey());
        if (result.shouldStopReminder()) {
            ReminderScheduler.cancelReminder(this, task.getTaskKey());
            NoteChangeMonitor.syncNow(this, true);
            readAndRenderNote();
        }
        showSnackbar(result.getMessage(), null, null);
    }

    private void unmarkTaskDone(ObsidianTask task) {
        TaskEditResult result = NoteStore.unmarkTaskDone(this, task.getTaskKey());
        if (result.isUpdated()) {
            NoteChangeMonitor.syncNow(this, true);
            readAndRenderNote();
        }
        showSnackbar(result.isUpdated() ? getString(R.string.main_unmark_done) : result.getMessage(), null, null);
    }

    private void snoozeTask(ObsidianTask task) {
        ReminderScheduler.scheduleSnooze(
                this,
                task.getTaskKey(),
                notificationIdFor(task),
                task.getLineNumber(),
                task.getTitle(),
                effectiveSnoozeDuration(task),
                task.getRepeatIntervalMillis(),
                task.getRepeatMode()
        );
        if (ActionPreferences.shouldRecordSnoozeCount(this)) {
            NoteStore.incrementSnoozeCount(this, task.getTaskKey());
        }
        showSnackbar(getString(R.string.main_snoozed), null, null);
        readAndRenderNote();
    }

    private Duration effectiveSnoozeDuration(ObsidianTask task) {
        if (task != null && task.getSnoozeDuration() != null && !task.getSnoozeDuration().isZero()) {
            return task.getSnoozeDuration();
        }
        return Duration.ofMinutes(ActionPreferences.getSnoozeMinutes(this));
    }

    private void skipTask(ObsidianTask task) {
        TaskEditResult result = NoteStore.markTaskSkipped(this, task.getTaskKey());
        if (result.shouldStopReminder()) {
            ReminderScheduler.cancelReminder(this, task.getTaskKey());
            NoteChangeMonitor.syncNow(this, true);
            readAndRenderNote();
        }
        if (result.isUpdated()) {
            showSnackbar(
                    getString(R.string.task_skipped_message),
                    getString(R.string.common_cancel),
                    () -> unskipTask(task)
            );
        } else {
            showSnackbar(result.getMessage(), null, null);
        }
    }

    private void unskipTask(ObsidianTask task) {
        TaskEditResult result = NoteStore.unmarkTaskSkipped(this, task.getTaskKey());
        if (result.isUpdated()) {
            NoteChangeMonitor.syncNow(this, true);
            readAndRenderNote();
        }
        showSnackbar(result.isUpdated() ? getString(R.string.main_unskip_done) : result.getMessage(), null, null);
    }

    private void deleteTask(ObsidianTask task) {
        NoteStore.TaskBlockSnapshot snapshot = null;
        try {
            snapshot = NoteStore.captureTaskBlockSnapshot(this, task.getTaskKey());
        } catch (IOException | RuntimeException exception) {
            ErrorLog.record(this, getString(R.string.main_delete_undo_prepare_error), exception);
        }

        TaskEditResult result = NoteStore.deleteTaskBlock(this, task.getTaskKey());
        if (result.isUpdated()) {
            ReminderScheduler.cancelReminder(this, task.getTaskKey());
            NoteChangeMonitor.syncNow(this, true);
            readAndRenderNote();
            if (snapshot != null) {
                NoteStore.TaskBlockSnapshot finalSnapshot = snapshot;
                showSnackbar(
                        getString(R.string.task_deleted_message),
                        getString(R.string.common_cancel),
                        () -> undoDeleteTask(finalSnapshot)
                );
            } else {
                showSnackbar(getString(R.string.task_deleted_message), null, null);
            }
            return;
        }
        showSnackbar(result.getMessage(), null, null);
    }

    private void undoDeleteTask(NoteStore.TaskBlockSnapshot snapshot) {
        TaskEditResult result = NoteStore.restoreTaskBlock(this, snapshot);
        if (result.isUpdated()) {
            NoteChangeMonitor.syncNow(this, true);
            readAndRenderNote();
            showSnackbar(getString(R.string.main_delete_undone), null, null);
            return;
        }
        showSnackbar(result.getMessage(), null, null);
    }

    private void openNoteForTask(ObsidianTask task) {
        Uri uri = null;
        try {
            NoteStore.TaskDocumentMatch match = NoteStore.findTaskDocument(this, task.getTaskKey());
            if (match != null) {
                uri = match.getUri();
            }
        } catch (IOException | RuntimeException exception) {
            ErrorLog.record(this, getString(R.string.main_open_note_find_error), exception);
        }

        if (uri == null) {
            uri = TaskSourceManager.getActiveSourceUri(this);
        }
        if (uri == null) {
            Toast.makeText(this, getString(R.string.source_not_selected), Toast.LENGTH_LONG).show();
            return;
        }
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            Toast.makeText(this, getString(R.string.source_open_direct_picker_only), Toast.LENGTH_LONG).show();
            return;
        }

        Intent openNoteIntent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "text/markdown")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            startActivity(openNoteIntent);
        } catch (RuntimeException exception) {
            ErrorLog.record(this, getString(R.string.main_open_note_error), exception);
            Toast.makeText(this, getString(R.string.main_open_note_error), Toast.LENGTH_LONG).show();
        }
    }

    private int notificationIdFor(ObsidianTask task) {
        int hash = Objects.hash(task.getTaskKey());
        if (hash == Integer.MIN_VALUE) {
            hash = 0;
        }

        int id = Math.abs(hash);
        return id == 0 ? task.getLineNumber() + 1 : id;
    }

    private String formatMeta(ObsidianTask task) {
        StringBuilder builder = new StringBuilder();
        builder.append(formatStatus(taskStatus(task)));
        if (!task.getSourceName().isEmpty()) {
            builder.append(" \u00B7 ").append(task.getSourceName());
        }
        if (task.getReminderAt() != null) {
            builder.append(" \u00B7 ").append(getString(
                    R.string.task_remind_prefix,
                    DATE_TIME_FORMAT.format(task.getReminderAt())
            ));
        } else {
            builder.append(" \u00B7 ").append(getString(R.string.task_time_not_set));
        }

        if (hasRepeatInfo(task)) {
            builder.append(" \u00B7 ").append(formatRepeat(task));
        }

        if (task.getPriority() != TaskPriority.NONE) {
            builder.append(" \u00B7 ").append(formatPriority(task.getPriority()));
        }

        if (!task.getTags().isEmpty()) {
            builder.append(" \u00B7 ").append(formatTags(task.getTags()));
        }

        return builder.toString();
    }

    private String formatStatus(TaskStatus status) {
        if (status == TaskStatus.COMPLETED) {
            return getString(R.string.status_completed);
        }
        if (status == TaskStatus.SKIPPED) {
            return getString(R.string.status_skipped);
        }
        if (status == TaskStatus.OVERDUE) {
            return getString(R.string.status_overdue);
        }
        return getString(R.string.status_waiting);
    }

    private boolean isGroupMetaRedundantWithFileLine(ObsidianTask task) {
        if (!showTaskSourceNames || task == null) {
            return false;
        }
        String fileLabel = compactName(task.getSourceName());
        String bucket = taskGroupLabel(task);
        return fileLabel != null && fileLabel.equals(bucket);
    }

    private String formatRepeat(ObsidianTask task) {
        return TaskRepeatDisplayFormatter.formatShortCardLine(task);
    }

    private boolean hasRepeatInfo(ObsidianTask task) {
        return task != null && !TaskRepeatDisplayFormatter.formatShortCardLine(task).isEmpty();
    }

    private String formatPriority(TaskPriority priority) {
        if (priority == TaskPriority.URGENT) {
            return getString(R.string.task_priority_urgent);
        }
        if (priority == TaskPriority.HIGH) {
            return getString(R.string.task_priority_high);
        }
        if (priority == TaskPriority.MEDIUM) {
            return getString(R.string.task_priority_medium);
        }
        if (priority == TaskPriority.LOW) {
            return getString(R.string.task_priority_low);
        }
        return getString(R.string.task_priority_none);
    }

    private String formatTags(List<String> tags) {
        StringBuilder builder = new StringBuilder(getString(R.string.task_tags_prefix));
        for (String tag : tags) {
            builder.append(" #").append(tag);
        }
        return builder.toString();
    }

    private String formatDuration(Duration duration) {
        long minutes = duration.toMinutes();
        if (minutes % (24 * 60) == 0) {
            long days = minutes / (24 * 60);
            return getString(R.string.main_duration_days, days);
        }
        if (minutes % 60 == 0) {
            long hours = minutes / 60;
            return getString(R.string.main_duration_hours, hours);
        }
        return getString(R.string.main_duration_minutes, minutes);
    }

    private void setNextReminder(ScheduledReminder reminder) {
        if (nextReminderTimeText == null && nextReminderText == null) {
            return;
        }

        if (nextReminderTimeText != null) {
            if (!hasNotificationPermission()) {
                nextReminderTitleText.setText(getString(R.string.next_reminder_permission_required));
                nextReminderTimeText.setText(getString(R.string.next_reminder_notifications_disabled));
                nextReminderMetaText.setText("");
                return;
            }

            if (reminder == null) {
                nextReminderTitleText.setText(getString(R.string.next_reminder_none));
                nextReminderTimeText.setText("");
                nextReminderMetaText.setText("");
                return;
            }

            nextReminderTitleText.setText(reminder.getTitle());
            nextReminderTimeText.setText(DATE_TIME_FORMAT.format(reminder.getTriggerAt()));
            nextReminderMetaText.setText(formatRelativeReminder(reminder.getTriggerAt()));
            return;
        }

        if (!hasNotificationPermission()) {
            nextReminderText.setText(getString(R.string.next_reminder_disabled_summary));
            return;
        }

        if (reminder == null) {
            nextReminderText.setText(getString(R.string.next_reminder_missing_summary));
            return;
        }

        nextReminderText.setText(getString(
                R.string.next_reminder_summary,
                DATE_TIME_FORMAT.format(reminder.getTriggerAt()),
                reminder.getTitle()
        ));
    }

    private String formatRelativeReminder(LocalDateTime triggerAt) {
        LocalDateTime now = LocalDateTime.now();
        if (triggerAt.toLocalDate().equals(now.toLocalDate())) {
            return getString(R.string.task_relative_today);
        }
        if (triggerAt.toLocalDate().equals(now.toLocalDate().plusDays(1))) {
            return getString(R.string.task_relative_tomorrow);
        }
        return "";
    }

    private void renderEmptyState(String message) {
        taskList.removeAllViews();
        displayOrderTaskKeys.clear();

        TextView empty = new TextView(this);
        empty.setText(message);
        empty.setTextColor(getColor(R.color.text_secondary));
        RegstarUi.type(empty, 14);
        empty.setPadding(0, dp(12), 0, 0);
        taskList.addView(empty, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
    }

    private void requestNotificationPermissionIfNeeded() {
        if (!hasNotificationPermission() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission();
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || hasNotificationPermission()) {
            updateNotificationPermissionUi();
            return;
        }

        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
    }

    private void requestExactAlarmPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || ReminderScheduler.canScheduleExactAlarms(this)) {
            updateExactAlarmPermissionUi();
            return;
        }

        Intent intent = new Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:" + getPackageName())
        );
        startActivity(intent);
    }

    private boolean hasNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void updateNotificationPermissionUi() {
        if (notificationPermissionButton == null) {
            return;
        }
        boolean needsPermissionButton = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !hasNotificationPermission();
        notificationPermissionButton.setVisibility(needsPermissionButton ? View.VISIBLE : View.GONE);
    }

    private void updateExactAlarmPermissionUi() {
        if (exactAlarmPermissionButton == null) {
            return;
        }
        boolean needsPermissionButton = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && !ReminderScheduler.canScheduleExactAlarms(this);
        exactAlarmPermissionButton.setVisibility(needsPermissionButton ? View.VISIBLE : View.GONE);
    }

    private void updateActiveFilterButton() {
        if (allFilterButton != null) {
            String filter = UserPreferences.getTaskFilter(this);
            styleFilterChip(allFilterButton, UserPreferences.FILTER_ALL.equals(filter));
            styleFilterChip(activeFilterButton, UserPreferences.FILTER_ACTIVE.equals(filter));
            styleFilterChip(overdueFilterButton, UserPreferences.FILTER_OVERDUE.equals(filter));
            styleFilterChip(completedFilterButton, UserPreferences.FILTER_COMPLETED.equals(filter));
            return;
        }

        if (activeFilterButton == null) {
            return;
        }

        activeFilterButton.setText(UserPreferences.isActiveOnly(this)
                ? getString(R.string.filter_chip_active_only)
                : getString(R.string.filter_chip_all_tasks));
    }

    private void styleFilterChip(Button chip, boolean selected) {
        if (chip == null) {
            return;
        }
        chip.setTextColor(getColor(selected ? R.color.chip_selected_text : R.color.chip_text));
        chip.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        chip.setBackground(createRoundedBackground(
                getColor(selected ? R.color.chip_selected_background : R.color.chip_background),
                getColor(selected ? R.color.chip_selected_stroke : R.color.chip_stroke),
                8
        ));
        RegstarUi.feedback(chip);
    }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private LinearLayout.LayoutParams fullWidthWithBottomMargin() {
        LinearLayout.LayoutParams params = fullWidth();
        params.setMargins(0, 0, 0, dp(12));
        return params;
    }

    private LinearLayout.LayoutParams fullWidthWithBottomMargin(int bottomMargin) {
        LinearLayout.LayoutParams params = fullWidth();
        params.setMargins(0, 0, 0, bottomMargin);
        return params;
    }

    private LinearLayout.LayoutParams fullWidthWithTopMargin(int topMargin) {
        LinearLayout.LayoutParams params = fullWidth();
        params.setMargins(0, topMargin, 0, 0);
        return params;
    }

    private String capitalize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text.substring(0, 1).toUpperCase(Locale.getDefault()) + text.substring(1);
    }

    private GradientDrawable createRoundedBackground(int color, int strokeColor, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(RegstarUi.radius(radiusDp)));
        if (strokeColor != 0) {
            drawable.setStroke(dp(1), strokeColor);
        }
        return drawable;
    }

    private GradientDrawable createTopRoundedBackground(int color, int strokeColor, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        float radius = dp(RegstarUi.radius(radiusDp));
        drawable.setCornerRadii(new float[]{
                radius, radius,
                radius, radius,
                0f, 0f,
                0f, 0f
        });
        if (strokeColor != 0) {
            drawable.setStroke(dp(1), strokeColor);
        }
        return drawable;
    }

    private GradientDrawable createRightRoundedBackground(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        float radius = dp(RegstarUi.radius(radiusDp));
        drawable.setCornerRadii(new float[]{
                0f, 0f,
                radius, radius,
                radius, radius,
                0f, 0f
        });
        return drawable;
    }

    private GradientDrawable createCircleBackground(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private GradientDrawable createCircleOutlineBackground(int color, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        drawable.setStroke(dp(2), strokeColor);
        return drawable;
    }

    private String compactSourceName(TaskParseResult parseResult) {
        if (parseResult != null && !parseResult.getTasks().isEmpty()) {
            return compactName(parseResult.getTasks().get(0).getSourceName());
        }
        return compactName(noteUri == null ? "" : noteUri.toString());
    }

    private String compactName(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) {
            return getString(R.string.task_file_name_fallback);
        }

        String value = rawName.trim();
        int queryIndex = value.indexOf('?');
        if (queryIndex >= 0) {
            value = value.substring(0, queryIndex);
        }
        int encodedSlash = Math.max(value.lastIndexOf("%2F"), value.lastIndexOf("%2f"));
        if (encodedSlash >= 0 && encodedSlash + 3 < value.length()) {
            value = value.substring(encodedSlash + 3);
        }
        int slash = Math.max(value.lastIndexOf('/'), value.lastIndexOf('\\'));
        if (slash >= 0 && slash + 1 < value.length()) {
            value = value.substring(slash + 1);
        }
        int colon = value.lastIndexOf(':');
        if (colon >= 0 && colon + 1 < value.length()) {
            value = value.substring(colon + 1);
        }
        return value.isEmpty() ? rawName : value;
    }

    private String formatSecondaryTaskMeta(ObsidianTask task) {
        StringBuilder builder = new StringBuilder();
        if (task.getPriority() != TaskPriority.NONE) {
            builder.append(formatPriority(task.getPriority()));
        }
        if (!task.getTags().isEmpty()) {
            if (builder.length() > 0) {
                builder.append(" \u00B7 ");
            }
            builder.append(formatTags(task.getTags()));
        }
        return builder.toString();
    }

    private void setStatus(String message) {
        if (sourceTitleText != null) {
            sourceTitleText.setText(getString(R.string.source_title));
            sourceMetaText.setText(message == null ? "" : message);
            sourceStatsText.setText("");
            if (sourceStatsRow != null) {
                sourceStatsRow.removeAllViews();
            }
            sourceErrorText.setText("");
            sourceErrorText.setVisibility(View.GONE);
            return;
        }
        if (statusText != null) {
            statusText.setText(message);
        }
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}


