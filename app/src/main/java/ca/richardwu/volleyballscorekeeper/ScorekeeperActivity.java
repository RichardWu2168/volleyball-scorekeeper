package ca.richardwu.volleyballscorekeeper;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Chronometer;
import android.widget.Spinner;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;

public final class ScorekeeperActivity extends Activity {
    private static final int EXPORT_JSON = 1;
    private static final String[] BREAK_LABELS = {
        "Other Interruption", "Our Team Timeout", "Opponent Timeout",
        "Technical Timeout", "Injury Interruption"
    };
    private static final String[] BREAK_CATEGORIES = {
        "other_interruption", "team_timeout", "team_timeout",
        "technical_timeout", "injury_interruption"
    };
    private static final int INK = 0xff15262f;
    private static final int MUTED = 0xff455c67;
    private static final int TEAL = 0xff17504b;
    private static final int BLUE = 0xff304f78;

    private SharedPreferences storage;
    private SetRecord current;
    private String exportId;
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
            getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        }
        storage = getSharedPreferences("saved-sets", MODE_PRIVATE);
        if (state != null) {
            exportId = state.getString("export_id");
            current = readSet(state.getString("set_id"));
        }
        if (current == null) showHome();
        else showSet();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (current != null) state.putString("set_id", current.id);
        state.putString("export_id", exportId);
    }

    @Override
    public void onBackPressed() {
        if (current != null || page.getTag() != null) showHome();
        else super.onBackPressed();
    }

    private SetRecord readSet(String id) {
        String data = id == null ? null : storage.getString(id, null);
        if (data == null) return null;
        try {
            return SetRecord.fromStorage(new JSONObject(data));
        } catch (JSONException error) {
            return null;
        }
    }

    private boolean saveSet(SetRecord set) throws JSONException {
        return storage.edit().putString(set.id, set.toStorage().toString()).commit();
    }

    private boolean changeSet(Runnable change) {
        SetRecord previous = readSet(current.id);
        try {
            change.run();
            if (!saveSet(current)) throw new IOException("The phone could not save this change.");
            showSet();
            return true;
        } catch (IllegalArgumentException | IllegalStateException | IOException | JSONException error) {
            if (previous != null) current = previous;
            message(error.getMessage());
            return false;
        }
    }

    private void showHome() {
        current = null;
        showPage("Volleyball Scorekeeper", false);
        page.addView(button("New Set", TEAL, this::newSet));
        heading("Saved Sets");
        ArrayList<SetRecord> records = new ArrayList<>();
        for (String id : storage.getAll().keySet()) {
            SetRecord record = readSet(id);
            if (record != null) records.add(record);
        }
        records.sort(Comparator.comparing(record -> record.baseName, String.CASE_INSENSITIVE_ORDER));
        if (records.isEmpty()) body("Your sets will appear here after you save them.");
        for (SetRecord set : records) {
            String status = set.finished() ? "Finished" : set.started() ? "In progress" : "Waiting to score";
            page.addView(button(set.baseName + "\n" + status + "  •  "
                    + set.score("A") + "–" + set.score("B"), BLUE, () -> {
                current = set;
                showSet();
            }));
        }
    }

    private void newSet() {
        showSetup(null);
    }

    private void showSetup(SetRecord previous) {
        current = null;
        showPage("Set Setup", false);
        page.setTag("setup");
        EditText teamA = field("Our Team", previous == null ? "" : previous.teamA,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText teamB = field("Opponent", previous == null ? "" : previous.teamB,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        int winsA = previous == null ? 0 : previous.setsWonA;
        int winsB = previous == null ? 0 : previous.setsWonB;
        if (previous != null && previous.score("A") > previous.score("B")) winsA++;
        if (previous != null && previous.score("B") > previous.score("A")) winsB++;
        EditText setsA = field("Sets won by our team before this set", Integer.toString(winsA), InputType.TYPE_CLASS_NUMBER);
        EditText setsB = field("Sets won by the opponent before this set", Integer.toString(winsB), InputType.TYPE_CLASS_NUMBER);
        EditText scoreA = field("Starting score for our team", "0", InputType.TYPE_CLASS_NUMBER);
        EditText scoreB = field("Starting score for the opponent", "0", InputType.TYPE_CLASS_NUMBER);
        String suggested = previous == null ? "" : previous.baseName.replaceFirst(
                "(?i)_Set\\d+$", "_Set" + (winsA + winsB + 1));
        java.util.regex.Matcher previousGame = java.util.regex.Pattern.compile("(?i)_Game(\\d+)_")
                .matcher(previous == null ? "" : previous.baseName);
        EditText gameNumber = field("Game number", previousGame.find() ? previousGame.group(1) : "1",
                InputType.TYPE_CLASS_NUMBER);
        EditText filename = field("JSON filename (optional)", suggested, InputType.TYPE_CLASS_TEXT);

        body("Leave the filename blank to use today's date, game number, opponent and set. Enter a filename to keep a different date or spelling.");
        page.addView(button("Save Set", TEAL, () -> {
            try {
                String a = input(teamA);
                String b = input(teamB);
                if (a.isEmpty() || b.isEmpty()) throw new IllegalArgumentException("Enter both team names.");
                int wa = number(setsA, 9);
                int wb = number(setsB, 9);
                String name = input(filename).replaceFirst("(?i)\\.json$", "");
                if (name.isEmpty()) {
                    String day = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd", Locale.ROOT));
                    String opponent = b.replaceAll("[^\\p{L}\\p{N}_-]+", "");
                    if (opponent.isEmpty()) opponent = "Opponent";
                    int game = number(gameNumber, 999);
                    if (game == 0) throw new IllegalArgumentException("Game number must be at least 1.");
                    name = day + "_Game" + game + "_" + opponent + "_Set" + (wa + wb + 1);
                }
                if (!name.matches("[^<>:\"/\\\\|?*\\p{Cntrl}]{1,140}")
                        || name.endsWith(".") || name.endsWith(" ")
                        || name.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?")) {
                    throw new IllegalArgumentException("Enter a filename that Windows can use.");
                }
                for (String id : storage.getAll().keySet()) {
                    SetRecord saved = readSet(id);
                    if (saved != null && saved.baseName.equalsIgnoreCase(name)) {
                        throw new IllegalArgumentException("A set with this filename already exists.");
                    }
                }
                SetRecord set = new SetRecord(name, a, b, wa, wb, number(scoreA, 99), number(scoreB, 99));
                if (!saveSet(set)) throw new IOException("The phone could not save this set.");
                current = set;
                showSet();
            } catch (IllegalArgumentException | IOException | JSONException error) {
                message(error.getMessage());
            }
        }));
        page.addView(button("Saved Sets", BLUE, this::showHome));
    }

    private void showSet() {
        int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        long now = SystemClock.elapsedRealtime();
        boolean validMarker = current.canScoreOnBoot(boot, now);
        boolean live = current.started() && !current.finished() && validMarker;
        showPage("Set " + current.setNumber + " (" + current.setsWonA + "-" + current.setsWonB + ")", live);
        body(current.baseName + ".json");

        boolean breakOpen = current.hasOpenBreak();
        addScoreboard(live && !breakOpen);
        if (validMarker && !current.finished()) {
            if (breakOpen) {
                SetRecord.Break active = current.breaks().get(current.breaks().size() - 1);
                Chronometer timer = new Chronometer(this);
                timer.setBase(active.start());
                timer.setFormat("Break  %s");
                page.addView(timer);
                timer.start();
                page.addView(button("Resume Play", TEAL, () -> {
                    long tap = SystemClock.elapsedRealtime();
                    changeSet(() -> current.endBreak(boot, tap));
                }));
                page.addView(button("Break Category", BLUE,
                        () -> editBreak(current.breaks().size() - 1, true)));
            } else {
                page.addView(button("Start Break", BLUE, () -> {
                    long tap = SystemClock.elapsedRealtime();
                    changeSet(() -> current.startBreak(boot, tap));
                }));
            }
        }
        if (!current.breaks().isEmpty()) {
            page.addView(button("Review Breaks (" + current.breaks().size() + ")", BLUE, this::reviewBreaks));
        }
        if (!current.finished()) {
            page.addView(button("Swap Sides", BLUE, () -> changeSet(() -> current.swapSides())));
        }

        if (!current.started()) {
            body(validMarker ? "Camera start marked" : "Start recording on the DJI, then mark the camera start.");
            if (current.breaks().isEmpty()) page.addView(button(validMarker ? "Mark Camera Start Again" : "Mark Camera Start", TEAL, () -> {
                long mark = SystemClock.elapsedRealtime();
                long wall = System.currentTimeMillis();
                changeSet(() -> current.mark(mark, wall, boot));
            }));
            Button start = button("Start Scoring", BLUE,
                    () -> changeSet(() -> current.start(boot, SystemClock.elapsedRealtime())));
            start.setEnabled(validMarker && !breakOpen);
            page.addView(start);
        } else if (!current.finished()) {
            if (!validMarker) body("The phone restarted. You can finish and export the points already saved.");
            Button undo = button("Undo Last Point", BLUE, () -> changeSet(() -> current.undo()));
            undo.setEnabled(current.pointCount() > 0);
            page.addView(undo);
            page.addView(button("Finish Set", TEAL, () -> new AlertDialog.Builder(this)
                    .setTitle("Finish this set?")
                    .setMessage(breakOpen
                            ? "This set has a break with no end marker. Review it before trimming on Windows."
                            : "The score will be saved and ready to export.")
                    .setNegativeButton("Keep Scoring", null)
                    .setPositiveButton("Finish Set", (dialog, which) -> changeSet(() -> current.finish()))
                    .show()));
        } else {
            body("Finished · " + current.pointCount() + " recorded points");
            if (current.pointCount() > 0) {
                body(String.format(Locale.ROOT, "Last point in video  %.1f s", current.lastVideoTimeMs() / 1000.0));
            }
            String offset = String.format(Locale.ROOT, "%+.1f s", current.adjustmentMs() / 1000.0);
            page.addView(button("Sync Adjustment  " + offset, BLUE, this::editAdjustment));
            page.addView(button("Export JSON", TEAL, this::exportJson));
            page.addView(button("Set Up Next Set", BLUE, () -> showSetup(current)));
        }
        page.addView(button("Saved Sets", BLUE, this::showHome));
        page.addView(button("Delete Saved Set", 0xff9b2d38, this::confirmDeleteSet));
    }

    private void confirmDeleteSet() {
        SetRecord set = current;
        new AlertDialog.Builder(this)
                .setTitle("Delete saved set?")
                .setMessage("Remove " + set.baseName + " from Saved Sets? "
                        + "Any JSON files you already exported will stay where you saved them.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    if (storage.edit().remove(set.id).commit()) {
                        showHome();
                    } else {
                        message("The phone could not delete this set.");
                    }
                })
                .show();
    }

    private void addScoreboard(boolean live) {
        boolean swapped = current.sidesSwapped();
        ScoreTile leftTile = scoreTile(!swapped, live);
        ScoreTile rightTile = scoreTile(swapped, live);
        LinearLayout row = new LinearLayout(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                TextView leftName = leftTile.title();
                TextView rightName = rightTile.title();
                int lines = Math.max(1, Math.max(leftName.getLineCount(), rightName.getLineCount()));
                if (leftName.getMinLines() != lines || rightName.getMinLines() != lines) {
                    leftName.setMinLines(lines);
                    rightName.setMinLines(lines);
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                }
            }
        };
        row.setBaselineAligned(false);
        row.addView(leftTile.view(),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        right.leftMargin = dp(10);
        row.addView(rightTile.view(), right);
        page.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private record ScoreTile(LinearLayout view, TextView title) {}

    private ScoreTile scoreTile(boolean ourTeam, boolean live) {
        String name = ourTeam ? current.teamA : current.teamB;
        String team = ourTeam ? "A" : "B";
        int points = current.score(team);

        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(10), dp(12), dp(10), dp(12));
        int[] colors = ourTeam
                ? new int[]{0xff254f83, 0xff102947}
                : new int[]{0xff22766b, 0xff124e49};
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        fill.setCornerRadius(dp(16));
        tile.setBackground(live
                ? new RippleDrawable(ColorStateList.valueOf(0x55ffffff), fill, null)
                : fill);

        Typeface heavy = Typeface.create("sans-serif-black", Typeface.NORMAL);
        TextView title = text(name, 18, 0xffffffff);
        title.setTypeface(heavy);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView score = text(Integer.toString(points), 72, 0xffffffff);
        score.setTypeface(heavy);
        score.setGravity(Gravity.CENTER);
        score.setSingleLine(true);
        score.setFontFeatureSettings("'tnum'");
        tile.addView(score, new LinearLayout.LayoutParams(-1, -2));

        if (live) {
            title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            score.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tile.setContentDescription(name + ", score " + points + ". Add one point.");
            tile.setFocusable(true);
            tile.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(Button.class.getName());
                }
            });
            tile.setOnClickListener(view -> {
                long tap = SystemClock.elapsedRealtime();
                int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
                changeSet(() -> current.addPoint(team, boot, tap));
            });
        }
        return new ScoreTile(tile, title);
    }

    private int breakCategory(SetRecord.Break interval) {
        return switch (interval.category()) {
            case "team_timeout" -> "A".equals(interval.team()) ? 1 : 2;
            case "technical_timeout" -> 3;
            case "injury_interruption" -> 4;
            default -> 0;
        };
    }

    private record TimelineEntry(long timeMs, String label, int breakIndex) {}

    private void reviewBreaks() {
        ArrayList<TimelineEntry> timeline = new ArrayList<>();
        SetRecord.Break[] intervals = current.breaks().toArray(new SetRecord.Break[0]);
        for (int i = 0; i < intervals.length; i++) {
            SetRecord.Break interval = intervals[i];
            long startMs = current.breakTime(interval.start());
            String end = interval.end() == null ? "missing end"
                    : secondsText(current.breakTime(interval.end())) + " s";
            timeline.add(new TimelineEntry(startMs,
                    BREAK_LABELS[breakCategory(interval)] + " · " + end, i));
        }
        int a = current.startingA;
        int b = current.startingB;
        for (SetRecord.Point point : current.points()) {
            if (point.team().equals("A")) a++;
            else b++;
            String team = point.team().equals("A") ? current.teamA : current.teamB;
            timeline.add(new TimelineEntry(current.breakTime(point.elapsedMs()),
                    team + " · " + a + "–" + b, -1));
        }
        timeline.sort(Comparator.comparingLong(TimelineEntry::timeMs));
        String[] rows = new String[timeline.size()];
        for (int i = 0; i < timeline.size(); i++) {
            TimelineEntry entry = timeline.get(i);
            rows[i] = secondsText(entry.timeMs()) + " s  " + entry.label();
        }
        new AlertDialog.Builder(this).setTitle("Review Points and Breaks")
                .setItems(rows, (dialog, position) -> {
                    int breakIndex = timeline.get(position).breakIndex();
                    if (breakIndex >= 0) editBreak(breakIndex, false);
                }).setNegativeButton("Close", null).show();
    }

    private void editBreak(int index, boolean categoryOnly) {
        SetRecord.Break interval = current.breaks().get(index);
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(18), dp(8), dp(18), dp(8));
        Spinner category = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, BREAK_LABELS);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        category.setAdapter(adapter);
        category.setSelection(breakCategory(interval));
        fields.addView(category);

        EditText start = breakTimeField(current.breakTime(interval.start()), "Start in seconds");
        EditText end = breakTimeField(interval.end() == null ? null : current.breakTime(interval.end()),
                "End in seconds (blank if unknown)");
        if (!categoryOnly) {
            fields.addView(text("Start in seconds from video start", 14, MUTED));
            fields.addView(start);
            fields.addView(text("End in seconds from video start", 14, MUTED));
            fields.addView(end);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(categoryOnly ? "Break Category" : "Edit Break")
                .setView(fields).setNegativeButton("Cancel", null).setPositiveButton("Save", null);
        if (!categoryOnly) {
            builder.setNeutralButton("Delete", (dialog, button) -> new AlertDialog.Builder(this)
                    .setTitle("Delete this break?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (confirm, which) -> changeSet(() -> current.removeBreak(index)))
                    .show());
        }
        AlertDialog editor = builder.create();
        editor.setOnShowListener(dialog -> editor.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    try {
                        long startMs = parseBreakTime(start);
                        Long endMs = input(end).isEmpty() ? null : parseBreakTime(end);
                        int choice = category.getSelectedItemPosition();
                        String team = choice == 1 ? "A" : choice == 2 ? "B" : null;
                        if (changeSet(() -> current.updateBreak(
                                index, BREAK_CATEGORIES[choice], team, startMs, endMs))) {
                            editor.dismiss();
                        }
                    } catch (ArithmeticException | NumberFormatException error) {
                        message("Enter times in seconds, with up to three decimal places.");
                    }
                }));
        editor.show();
    }

    private EditText breakTimeField(Long ms, String hint) {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setHint(hint);
        if (ms != null) field.setText(secondsText(ms));
        return field;
    }

    private static String secondsText(long ms) {
        return BigDecimal.valueOf(ms, 3).stripTrailingZeros().toPlainString();
    }

    private static long parseBreakTime(EditText field) {
        return new BigDecimal(input(field)).movePointRight(3).longValueExact();
    }

    private void editAdjustment() {
        EditText offset = new EditText(this);
        offset.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        offset.setText(String.format(Locale.ROOT, "%.1f", current.adjustmentMs() / 1000.0));
        offset.setSelectAllOnFocus(true);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Sync Adjustment")
                .setMessage("Enter seconds. Positive moves points later in the video. Negative moves them earlier.")
                .setView(offset)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                long ms = new BigDecimal(input(offset)).movePointRight(3).longValueExact();
                if (ms < -Integer.MAX_VALUE || ms > Integer.MAX_VALUE || ms % 100 != 0) {
                    throw new NumberFormatException();
                }
                SetRecord snapshot = SetRecord.fromStorage(current.toStorage());
                snapshot.setAdjustment(ms);
                if (!saveSet(snapshot)) throw new IOException("The phone could not save this adjustment.");
                current = snapshot;
                dialog.dismiss();
                showSet();
            } catch (ArithmeticException | NumberFormatException error) {
                offset.setError("Enter seconds with up to one decimal place.");
            } catch (IllegalArgumentException | IOException | JSONException error) {
                offset.setError(error.getMessage());
            }
        }));
        dialog.show();
    }

    private void exportJson() {
        Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        save.addCategory(Intent.CATEGORY_OPENABLE);
        save.setType("application/json");
        save.putExtra(Intent.EXTRA_TITLE, current.baseName + ".json");
        save.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                Uri.parse("content://com.android.providers.downloads.documents/root/downloads"));
        exportId = current.id;
        try {
            startActivityForResult(save, EXPORT_JSON);
        } catch (ActivityNotFoundException error) {
            exportId = null;
            message("Android could not open the file picker.");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EXPORT_JSON) return;
        SetRecord set = readSet(exportId);
        exportId = null;
        if (result != RESULT_OK || data == null || data.getData() == null || set == null) return;
        try {
            byte[] json = (set.toDesktopJson().toString(2) + "\n").getBytes(StandardCharsets.UTF_8);
            try (OutputStream stream = getContentResolver().openOutputStream(data.getData(), "wt")) {
                if (stream == null) throw new IOException("Android could not open the destination file.");
                stream.write(json);
            }
            message("JSON exported. Set video_file on your PC before batching.");
        } catch (IOException | JSONException | IllegalArgumentException error) {
            message("Export failed. Your set is still saved on this phone.");
        }
    }

    private void showPage(String title, boolean keepAwake) {
        if (keepAwake) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xfff2f5f7);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            }
            return insets;
        });
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(14), dp(18), dp(18));
        page.setFocusableInTouchMode(true);
        scroll.addView(page);
        setContentView(scroll);
        scroll.requestApplyInsets();
        TextView header = text(title, 28, INK);
        header.setTypeface(null, Typeface.BOLD);
        header.setPadding(0, 0, 0, dp(10));
        page.addView(header);
    }

    private EditText field(String label, String value, int inputType) {
        TextView caption = text(label, 14, MUTED);
        page.addView(caption);
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        caption.setLabelFor(field.getId());
        field.setSingleLine(true);
        field.setInputType(inputType);
        field.setText(value);
        page.addView(field);
        return field;
    }

    private Button button(String name, int color, Runnable action) {
        Button button = new Button(this);
        button.setText(name);
        button.setTextColor(0xffffffff);
        button.setAllCaps(false);
        button.setMinHeight(dp(52));
        button.setBackground(background(color));
        button.setBackgroundTintList(new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{0xff687a83, color}));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(8);
        button.setLayoutParams(layout);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private GradientDrawable background(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(12));
        return shape;
    }

    private void heading(String value) {
        TextView heading = text(value, 18, INK);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(0, dp(14), 0, 0);
        page.addView(heading);
    }

    private void body(String value) {
        TextView body = text(value, 15, MUTED);
        body.setPadding(0, dp(6), 0, dp(6));
        page.addView(body);
    }

    private TextView text(String value, int size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    private void message(String value) {
        Toast.makeText(this, value, Toast.LENGTH_LONG).show();
    }

    private int dp(int pixels) {
        return Math.round(pixels * getResources().getDisplayMetrics().density);
    }

    private static String input(EditText field) { return field.getText().toString().trim(); }

    private static int number(EditText field, int max) {
        try {
            int value = Integer.parseInt(input(field));
            if (value >= 0 && value <= max) return value;
        } catch (NumberFormatException ignored) {
            // Show the allowed range below.
        }
        throw new IllegalArgumentException("Enter a number from 0 to " + max + " for the score fields.");
    }
}
