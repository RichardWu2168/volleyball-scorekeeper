package ca.richardwu.volleyballscorekeeper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class SetRecord {
    record Point(String team, long elapsedMs) {}
    record Break(String category, String team, long start, Long end, boolean pregame) {}
    private final List<Break> breaks = new ArrayList<>();

    final String id;
    final String baseName;
    final String teamA;
    final String teamB;
    final int setNumber;
    final int setsWonA;
    final int setsWonB;
    final int startingA;
    final int startingB;

    private long markerMs = -1;
    private long markerWallMs;
    private int markerBoot = -1;
    private boolean started;
    private boolean finished;
    private boolean sidesSwapped;
    private long adjustmentMs;
    private final List<Point> points = new ArrayList<>();

    SetRecord(String baseName, String teamA, String teamB, int setsWonA, int setsWonB,
              int startingA, int startingB) {
        this(UUID.randomUUID().toString(), baseName, teamA, teamB, setsWonA, setsWonB,
                startingA, startingB);
    }

    private SetRecord(String id, String baseName, String teamA, String teamB, int setsWonA,
                      int setsWonB, int startingA, int startingB) {
        this.id = id;
        this.baseName = baseName;
        this.teamA = teamA;
        this.teamB = teamB;
        this.setsWonA = setsWonA;
        this.setsWonB = setsWonB;
        this.startingA = startingA;
        this.startingB = startingB;
        this.setNumber = setsWonA + setsWonB + 1;
    }

    boolean marked() { return markerMs >= 0; }
    boolean started() { return started; }
    boolean finished() { return finished; }
    boolean sidesSwapped() { return sidesSwapped; }
    void swapSides() { sidesSwapped = !sidesSwapped; }
    int pointCount() { return points.size(); }
    long adjustmentMs() { return adjustmentMs; }

    void mark(long elapsedMs, long wallMs, int boot) {
        if (started || !breaks.isEmpty()) throw new IllegalStateException("The camera start is locked for this set.");
        markerMs = elapsedMs;
        markerWallMs = wallMs;
        markerBoot = boot;
    }

    boolean canScoreOnBoot(int boot, long now) {
        return marked() && markerBoot == boot && now >= markerMs
                && (points.isEmpty() || now >= points.get(points.size() - 1).elapsedMs());
    }

    void start(int boot, long now) {
        if (finished || hasOpenBreak() || !canScoreOnBoot(boot, now)) {
            throw new IllegalStateException("Mark the camera start before scoring.");
        }
        started = true;
    }

    void addPoint(String team, int boot, long now) {
        if (!started || finished || !canScoreOnBoot(boot, now)) {
            throw new IllegalStateException("The camera marker is unavailable on this phone session.");
        }
        if (hasOpenBreak()) throw new IllegalStateException("Resume play before awarding a point.");
        points.add(new Point(team, now));
    }

    List<Break> breaks() { return new ArrayList<>(breaks); }
    List<Point> points() { return new ArrayList<>(points); }

    boolean hasOpenBreak() {
        return !breaks.isEmpty() && breaks.get(breaks.size() - 1).end() == null;
    }

    void startBreak(int boot, long now) {
        if (finished || hasOpenBreak() || !canScoreOnBoot(boot, now)) {
            throw new IllegalStateException("Mark the camera start before recording a break.");
        }
        videoTime(now, adjustmentMs);
        breaks.add(new Break("other_interruption", null, now, null, !started));
    }

    void endBreak(int boot, long now) {
        if (finished || !hasOpenBreak() || !canScoreOnBoot(boot, now)) {
            throw new IllegalStateException("No active break is available to resume.");
        }
        int index = breaks.size() - 1;
        Break current = breaks.get(index);
        updateBreak(index, current.category(), current.team(), breakTime(current.start()), breakTime(now));
    }

    long breakTime(long elapsed) { return videoTime(elapsed, adjustmentMs); }

    void updateBreak(int index, String category, String team, long startMs, Long endMs) {
        if (startMs < 0 || startMs > Integer.MAX_VALUE || (endMs != null
                && (endMs <= startMs || endMs > Integer.MAX_VALUE))) {
            throw new IllegalArgumentException("Enter a valid start and end on the video timeline.");
        }
        long start = markerMs + startMs - adjustmentMs;
        Long end = endMs == null ? null : markerMs + endMs - adjustmentMs;
        if ((index > 0 && breaks.get(index - 1).end() > start)
                || (index + 1 < breaks.size()
                    && (end == null || end > breaks.get(index + 1).start()))) {
            throw new IllegalArgumentException("Breaks cannot overlap.");
        }
        breaks.set(index, new Break(category, team, start, end, breaks.get(index).pregame()));
    }

    void removeBreak(int index) { breaks.remove(index); }

    void undo() {
        if (started && !finished && !points.isEmpty()) points.remove(points.size() - 1);
    }

    void finish() {
        if (!started) throw new IllegalStateException("Start scoring before finishing the set.");
        finished = true;
    }

    int score(String team) {
        int score = team.equals("A") ? startingA : startingB;
        for (Point point : points) if (point.team().equals(team)) score++;
        return score;
    }

    long lastVideoTimeMs() {
        return points.isEmpty() ? 0 : videoTime(points.get(points.size() - 1), adjustmentMs);
    }

    void setAdjustment(long newAdjustmentMs) {
        for (Point point : points) videoTime(point, newAdjustmentMs);
        for (Break interval : breaks) {
            videoTime(interval.start(), newAdjustmentMs);
            if (interval.end() != null) videoTime(interval.end(), newAdjustmentMs);
        }
        adjustmentMs = newAdjustmentMs;
    }

    private long videoTime(Point point, long adjustment) {
        return videoTime(point.elapsedMs(), adjustment);
    }

    private long videoTime(long elapsed, long adjustment) {
        long time = elapsed - markerMs + adjustment;
        if (time < 0 || time > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("This timestamp is outside the video timeline.");
        }
        return time;
    }

    JSONObject toDesktopJson() throws JSONException {
        if (!finished) throw new IllegalStateException("Finish the set before exporting.");
        JSONObject out = new JSONObject();
        out.put("video_file", "");
        out.put("team_a_name", teamA);
        out.put("team_b_name", teamB);
        out.put("team_a_sets_won", setsWonA);
        out.put("team_b_sets_won", setsWonB);
        out.put("starting_score_a", startingA);
        out.put("starting_score_b", startingB);
        JSONArray events = new JSONArray();
        int scoreA = startingA;
        int scoreB = startingB;
        events.put(event(0, "START", scoreA, scoreB));
        for (Point point : points) {
            if (point.team().equals("A")) scoreA++;
            else scoreB++;
            events.put(event(videoTime(point, adjustmentMs), point.team(), scoreA, scoreB));
        }
        out.put("events", events);
        out.put("breaks", breaksJson(true));
        JSONObject sync = new JSONObject();
        sync.put("camera_start_marker_utc", Instant.ofEpochMilli(markerWallMs).toString());
        sync.put("adjustment_ms", adjustmentMs);
        out.put("sync", sync);
        out.put("set_number", setNumber);
        return out;
    }

    private JSONArray breaksJson(boolean forExport) throws JSONException {
        JSONArray records = new JSONArray();
        for (Break interval : breaks) {
            JSONObject item = new JSONObject().put("category", interval.category())
                    .put("pregame", interval.pregame())
                    .put("start_ms", forExport ? breakTime(interval.start()) : interval.start());
            if (interval.team() != null) item.put("team", interval.team());
            if (interval.end() == null) item.put("end_ms", JSONObject.NULL);
            else item.put("end_ms", forExport ? breakTime(interval.end()) : interval.end());
            records.put(item);
        }
        return records;
    }

    private static JSONObject event(long time, String team, int a, int b) throws JSONException {
        return new JSONObject().put("time", time).put("team", team)
                .put("score_a", a).put("score_b", b);
    }

    JSONObject toStorage() throws JSONException {
        JSONArray savedPoints = new JSONArray();
        for (Point point : points) {
            savedPoints.put(new JSONObject().put("team", point.team())
                    .put("elapsed_ms", point.elapsedMs()));
        }
        return new JSONObject().put("id", id).put("base_name", baseName)
                .put("team_a", teamA).put("team_b", teamB)
                .put("sets_won_a", setsWonA).put("sets_won_b", setsWonB)
                .put("starting_a", startingA).put("starting_b", startingB)
                .put("marker_ms", markerMs).put("marker_wall_ms", markerWallMs)
                .put("marker_boot", markerBoot).put("started", started).put("finished", finished)
                .put("sides_swapped", sidesSwapped)
                .put("adjustment_ms", adjustmentMs).put("points", savedPoints)
                .put("breaks", breaksJson(false));
    }

    static SetRecord fromStorage(JSONObject saved) throws JSONException {
        SetRecord set = new SetRecord(saved.getString("id"), saved.getString("base_name"),
                saved.getString("team_a"), saved.getString("team_b"), saved.getInt("sets_won_a"),
                saved.getInt("sets_won_b"), saved.getInt("starting_a"), saved.getInt("starting_b"));
        set.markerMs = saved.getLong("marker_ms");
        set.markerWallMs = saved.getLong("marker_wall_ms");
        set.markerBoot = saved.getInt("marker_boot");
        set.started = saved.getBoolean("started");
        set.finished = saved.getBoolean("finished");
        set.sidesSwapped = saved.optBoolean("sides_swapped", false);
        set.adjustmentMs = saved.getLong("adjustment_ms");
        JSONArray savedPoints = saved.getJSONArray("points");
        for (int index = 0; index < savedPoints.length(); index++) {
            JSONObject point = savedPoints.getJSONObject(index);
            set.points.add(new Point(point.getString("team"), point.getLong("elapsed_ms")));
        }
        JSONArray savedBreaks = saved.optJSONArray("breaks");
        if (savedBreaks != null) {
            for (int index = 0; index < savedBreaks.length(); index++) {
                JSONObject item = savedBreaks.getJSONObject(index);
                set.breaks.add(new Break(item.getString("category"), item.optString("team", null),
                        item.getLong("start_ms"), item.isNull("end_ms") ? null : item.getLong("end_ms"),
                        item.optBoolean("pregame", false)));
            }
        }
        return set;
    }
}
