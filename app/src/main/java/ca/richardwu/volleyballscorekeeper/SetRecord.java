package ca.richardwu.volleyballscorekeeper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class SetRecord {
    private record Point(String team, long elapsedMs) {}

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
        if (started) throw new IllegalStateException("The camera start is locked for this set.");
        markerMs = elapsedMs;
        markerWallMs = wallMs;
        markerBoot = boot;
    }

    boolean canScoreOnBoot(int boot, long now) {
        return marked() && markerBoot == boot && now >= markerMs
                && (points.isEmpty() || now >= points.get(points.size() - 1).elapsedMs());
    }

    void start(int boot, long now) {
        if (finished || !canScoreOnBoot(boot, now)) {
            throw new IllegalStateException("Mark the camera start before scoring.");
        }
        started = true;
    }

    void addPoint(String team, int boot, long now) {
        if (!started || finished || !canScoreOnBoot(boot, now)) {
            throw new IllegalStateException("The camera marker is unavailable on this phone session.");
        }
        points.add(new Point(team, now));
    }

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
        adjustmentMs = newAdjustmentMs;
    }

    private long videoTime(Point point, long adjustment) {
        long time = point.elapsedMs() - markerMs + adjustment;
        if (time < 0 || time > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("This adjustment puts a point outside the video timeline.");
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
        JSONObject sync = new JSONObject();
        sync.put("camera_start_marker_utc", Instant.ofEpochMilli(markerWallMs).toString());
        sync.put("adjustment_ms", adjustmentMs);
        out.put("sync", sync);
        out.put("set_number", setNumber);
        return out;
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
                .put("adjustment_ms", adjustmentMs).put("points", savedPoints);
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
        return set;
    }
}
