package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** GitHub REST calls for {@link GithubPanel} and {@link DevAccountsActivity}. */
final class Github {

    private Github() {}

    static final String[] HOSTS = {"api.github.com"};
    private static final String API = "https://api.github.com";

    static CloudService service() {
        return new CloudService(DevAccount.GITHUB, "GitHub", CloudService.CODE_GROUP, "#ffffff",
                "Personal access token",
                "Developer settings, Tokens. Read access to repositories; Actions write to re-run.", null) {
            @Override Found connect(String token, String extra) throws Exception {
                String login = Http.getObject(API + "/user", token, HOSTS, headers()).optString("login");
                if (login.isEmpty()) throw new Http.HttpException(401, "", java.util.Collections.emptyMap());
                return new Found(login, "");
            }

            @Override CloudReport report(Context c, DevAccount a, String token) throws Exception {
                return Github.report(c, a, token);
            }
        };
    }

    static Map<String, String> headers() {
        Map<String, String> h = new HashMap<>();
        h.put("Accept", "application/vnd.github+json");
        h.put("X-GitHub-Api-Version", "2022-11-28");
        return h;
    }

    /** Repos to offer in the WATCHING list: {@code {full_name, full_name}}. */
    static List<String[]> watchCandidates(Context ctx, DevAccount a, String token) throws Exception {
        List<String[]> out = new ArrayList<>();
        JSONArray arr = Http.getArray(API + "/user/repos?per_page=100&sort=pushed",
                token, HOSTS, headers());
        for (int i = 0; i < arr.length(); i++) {
            String full = arr.getJSONObject(i).optString("full_name");
            if (!full.isEmpty()) out.add(new String[]{full, full});
        }
        return out;
    }

    /** Runs the 3 search queries and the per-watched-repo Actions lookups concurrently —
     *  serially these could be dozens of round trips (one per watched repo) and take
     *  tens of seconds; fanned out, wall time is roughly one round trip. */
    static List<ServiceData.Section> sections(Context ctx, DevAccount a, String token) throws Exception {
        String login = a.label;
        String oneYearAgo = java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusYears(1).toString();
        ExecutorService pool = Executors.newFixedThreadPool(
                Math.max(1, Math.min(3 + a.watch.size(), 8)));
        try {
            Future<ServiceData.Section> prs = pool.submit(() -> searchSection("My open PRs",
                    "is:open is:pr author:" + login + " created:>=" + oneYearAgo, token));
            Future<ServiceData.Section> reviews = pool.submit(() -> searchSection("Review requested",
                    "is:open is:pr review-requested:" + login, token));
            Future<ServiceData.Section> assigned = pool.submit(() -> searchSection("Assigned issues",
                    "is:open is:issue assignee:" + login, token));

            List<Future<String[]>> actionFutures = new ArrayList<>();
            for (String repo : a.watch) actionFutures.add(pool.submit(() -> actionRow(repo, token)));

            List<ServiceData.Section> out = new ArrayList<>();
            out.add(get(prs));
            out.add(get(reviews));
            out.add(get(assigned));

            if (!a.watch.isEmpty()) {
                ServiceData.Section actions = new ServiceData.Section("Actions");
                for (int i = 0; i < a.watch.size(); i++) {
                    String repo = a.watch.get(i);
                    String[] row;
                    try {
                        row = actionFutures.get(i).get();
                    } catch (Exception e) {
                        row = new String[]{"unavailable", null, null};
                    }
                    Boolean ok = row[1] == null ? null : Boolean.valueOf(row[1]);
                    actions.add(repo, row[0], ok, row[2]);
                }
                out.add(actions);
            }
            return out;
        } finally {
            pool.shutdown();
        }
    }

    static CloudReport report(Context ctx, DevAccount a, String token) throws Exception {
        CloudReport r = new CloudReport();
        r.sections = sections(ctx, a, token);
        judge(r);
        for (int i = 0; i < a.watch.size() && i < WATCHED; i++) {
            String repo = a.watch.get(i);
            try {
                runs(r, repo, Http.getObject(API + "/repos/" + repo + "/actions/runs?per_page=5", token,
                        HOSTS, headers()).optJSONArray("workflow_runs"));
            } catch (Exception ignored) {
                r.partial = true;
            }
        }
        try {
            activity(r, Http.getArray(API + "/users/" + Http.q(a.label) + "/events?per_page=30", token,
                    HOSTS, headers()));
        } catch (Exception ignored) {
        }
        try {
            Contributions c = contributions(token);
            r.heatmap = c.grid;
            r.heatmapTotal = c.total;
            double[] daily = lastDays(c.grid, 30);
            r.trend = daily;
            r.charts.add(new CloudReport.Chart("Contributions, last 30 days", true, daily,
                    CloudReport.dayTips(daily, "contribution", "contributions"), "30 days ago", "today"));
        } catch (Exception ignored) {
            // The numbers above stand on their own when the calendar cannot be read.
        }
        return r;
    }

    /** Watched repositories whose runs are read for the feed. */
    private static final int WATCHED = 8;
    private static final int LOG_LINES = 300;

    /** Feed entries, logs and re-runs from a repository's newest workflow runs. */
    static void runs(CloudReport r, String repo, JSONArray runs) {
        boolean judged = false;
        for (int i = 0; runs != null && i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run == null || !"completed".equals(run.optString("status"))) continue;
            long id = run.optLong("id");
            boolean failed = "failure".equals(run.optString("conclusion"));
            r.events.add(new CloudEvent("gh-run|" + id + "|" + run.optInt("run_attempt", 1),
                    CloudReport.DEPLOY, failed ? CloudReport.Health.BAD : CloudReport.Health.OK,
                    run.optString("name", "run") + " " + run.optString("conclusion") + " · " + repo,
                    run.optString("head_branch"), run.optString("html_url", null), repo,
                    millis(run.optString("updated_at"))));
            if (judged) continue;
            judged = true;
            r.logs.add(new CloudReport.LogSource(repo, repo + " · " + run.optString("name", "run"),
                    token -> jobLog(token, repo, id)));
            if (failed) {
                for (CloudReport.Issue issue : r.issues) {
                    if (repo.equals(issue.resource)) issue.listed = true;
                }
                r.actions.add(new CloudReport.Action(repo, "Re-run failed jobs of " + repo,
                        "GitHub runs the failed jobs again.",
                        token -> Http.send("POST", API + "/repos/" + repo + "/actions/runs/" + id
                                + "/rerun-failed-jobs", token, HOSTS, null, headers())));
            }
        }
    }

    /** The log of a run's failed job, or of its first job. */
    private static List<CloudReport.LogLine> jobLog(String token, String repo, long runId) throws Exception {
        JSONArray jobs = Http.getObject(API + "/repos/" + repo + "/actions/runs/" + runId + "/jobs", token,
                HOSTS, headers()).optJSONArray("jobs");
        long job = 0;
        for (int i = 0; jobs != null && i < jobs.length(); i++) {
            JSONObject j = jobs.getJSONObject(i);
            if (job == 0 || "failure".equals(j.optString("conclusion"))) job = j.optLong("id");
            if ("failure".equals(j.optString("conclusion"))) break;
        }
        if (job == 0) return new ArrayList<>();
        // The log lives on a storage server: follow by hand so the token stays with GitHub.
        String where = Http.redirect(API + "/repos/" + repo + "/actions/jobs/" + job + "/logs", token,
                HOSTS, headers());
        if (where == null) return new ArrayList<>();
        return lines(Http.get(where, null, null, null).body);
    }

    /** The last lines of a job log, each starting with its time. */
    static List<CloudReport.LogLine> lines(String log) {
        String[] all = log.split("\r?\n");
        List<CloudReport.LogLine> out = new ArrayList<>();
        for (int i = Math.max(0, all.length - LOG_LINES); i < all.length; i++) {
            String text = all[i];
            long time = 0;
            int space = text.indexOf(' ');
            if (space > 18) {
                time = millis(text.substring(0, space));
                if (time > 0) text = text.substring(space + 1);
            }
            String level = text.startsWith("##[error]") ? "bad" : text.startsWith("##[warning]") ? "warn" : "info";
            String words = text.replaceFirst("^##\\[[a-z-]+\\]", "");
            if (!words.isEmpty()) out.add(new CloudReport.LogLine(time, level, words));
        }
        return out;
    }

    /** Pushes, pull requests and releases from the user's own activity. */
    static void activity(CloudReport r, JSONArray events) {
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            if (e == null) continue;
            JSONObject payload = e.optJSONObject("payload");
            JSONObject where = e.optJSONObject("repo");
            if (payload == null || where == null) continue;
            String repo = where.optString("name"), type = e.optString("type");
            String title, detail = repo, url = "https://github.com/" + repo;
            if ("PushEvent".equals(type)) {
                title = "Pushed to " + payload.optString("ref").replaceFirst("^refs/heads/", "");
            } else if ("PullRequestEvent".equals(type)) {
                JSONObject pr = payload.optJSONObject("pull_request");
                String action = payload.optString("action");
                if (pr != null && pr.optBoolean("merged")) action = "merged";
                title = "PR #" + payload.optInt("number") + " " + action;
                url = url + "/pull/" + payload.optInt("number");
            } else if ("ReleaseEvent".equals(type)) {
                JSONObject release = payload.optJSONObject("release");
                title = "Released " + (release == null ? "" : release.optString("tag_name"));
            } else {
                continue;
            }
            r.events.add(new CloudEvent("gh|" + e.optString("id"), CloudReport.CODE, CloudReport.Health.OK,
                    title, detail, url, repo, millis(e.optString("created_at"))));
        }
    }

    /** Headline, numbers and problems from the sections. */
    static void judge(CloudReport r) {
        int prs = 0, reviews = 0, issues = 0;
        for (ServiceData.Section s : r.sections) {
            for (ServiceData.Row row : s.rows) {
                if ("unavailable".equals(row.subtitle)) r.partial = true;
            }
            if ("My open PRs".equals(s.header)) prs = s.rows.size();
            else if ("Review requested".equals(s.header)) reviews = s.rows.size();
            else if ("Assigned issues".equals(s.header)) issues = s.rows.size();
            else if ("Actions".equals(s.header)) {
                for (ServiceData.Row row : s.rows) {
                    if (Boolean.FALSE.equals(row.ok)) {
                        r.issues.add(new CloudReport.Issue(CloudReport.Health.BAD, row.title,
                                row.subtitle, row.url).of(CloudReport.DEPLOY, row.title));
                    }
                }
            }
        }
        r.value = count(reviews);
        r.label = reviews == 1 ? "review requested" : "reviews requested";
        r.kpis.add(new CloudReport.Kpi("To review", count(reviews)));
        r.kpis.add(new CloudReport.Kpi("My PRs", count(prs)));
        r.kpis.add(new CloudReport.Kpi("Issues", count(issues)));
    }

    /** The searches ask for 20 results, so 20 means "at least". */
    private static String count(int n) {
        return n >= 20 ? "20+" : String.valueOf(n);
    }

    /** The newest {@code days} days of a contribution grid, oldest first. */
    static double[] lastDays(int[][] grid, int days) {
        double[] out = new double[days];
        int at = days - 1;
        for (int w = grid.length - 1; w >= 0 && at >= 0; w--) {
            for (int d = 6; d >= 0 && at >= 0; d--) {
                if (grid[w][d] >= 0) out[at--] = grid[w][d];
            }
        }
        return out;
    }

    /** Unwrap a {@link Future} back to its checked exception so callers keep seeing
     *  the original {@link Http.HttpException} etc., not {@link ExecutionException}. */
    private static <T> T get(Future<T> f) throws Exception {
        try {
            return f.get();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw e;
        }
    }

    /** One Actions row: {@code {subtitle, ok ("true"/"false"/null), url}}. */
    private static String[] actionRow(String repo, String token) {
        try {
            JSONObject o = Http.getObject(
                    API + "/repos/" + repo + "/actions/runs?per_page=1",
                    token, HOSTS, headers());
            JSONArray runs = o.optJSONArray("workflow_runs");
            if (runs == null || runs.length() == 0) {
                return new String[]{"no runs", null, null};
            }
            JSONObject run = runs.getJSONObject(0);
            String status = run.optString("status");
            String concl = run.optString("conclusion", "");
            boolean done = "completed".equals(status);
            boolean ok = "success".equals(concl);
            String state = done ? concl : status;
            return new String[]{
                    run.optString("name", "run") + " · " + state + " · "
                            + Fmt.age(millis(run.optString("updated_at"))),
                    done ? String.valueOf(ok) : null,
                    run.optString("html_url", null)};
        } catch (Exception e) {
            return new String[]{"unavailable", null, null};
        }
    }

    private static ServiceData.Section searchSection(String header, String q, String token)
            throws Exception {
        ServiceData.Section sec = new ServiceData.Section(header);
        JSONObject o = Http.getObject(
                API + "/search/issues?per_page=20&q=" + Http.q(q), token, HOSTS, headers());
        JSONArray items = o.optJSONArray("items");
        if (items == null) return sec;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            String repo = repoOf(it.optString("repository_url"));
            sec.add(it.optString("title"),
                    repo + " #" + it.optInt("number") + " · "
                            + Fmt.age(millis(it.optString("updated_at"))),
                    null, it.optString("html_url", null));
        }
        return sec;
    }

    /** One year of contribution counts, laid out like the github.com heatmap. */
    static final class Contributions {
        final int total;
        final int[][] grid; // [week][weekday 0=Sun..6=Sat], -1 = no such day

        Contributions(int total, int[][] grid) {
            this.total = total;
            this.grid = grid;
        }
    }

    private static final String GRAPHQL_CONTRIBUTIONS = "query { viewer { contributionsCollection { "
            + "contributionCalendar { totalContributions weeks { contributionDays { "
            + "contributionCount weekday } } } } } }";

    static Contributions contributions(String token) throws Exception {
        JSONObject body = new JSONObject().put("query", GRAPHQL_CONTRIBUTIONS);
        JSONObject resp = Http.postObject(API + "/graphql", token, HOSTS, body, headers());
        JSONObject cal = resp.getJSONObject("data").getJSONObject("viewer")
                .getJSONObject("contributionsCollection").getJSONObject("contributionCalendar");
        JSONArray weeks = cal.getJSONArray("weeks");

        int[][] grid = new int[weeks.length()][7];
        for (int[] row : grid) Arrays.fill(row, -1);
        for (int w = 0; w < weeks.length(); w++) {
            JSONArray days = weeks.getJSONObject(w).getJSONArray("contributionDays");
            for (int d = 0; d < days.length(); d++) {
                JSONObject day = days.getJSONObject(d);
                int weekday = day.optInt("weekday", -1);
                if (weekday >= 0 && weekday < 7) grid[w][weekday] = day.optInt("contributionCount");
            }
        }
        return new Contributions(cal.optInt("totalContributions"), grid);
    }

    private static String repoOf(String repositoryUrl) {
        // https://api.github.com/repos/owner/name  ->  owner/name
        int at = repositoryUrl.indexOf("/repos/");
        return at >= 0 ? repositoryUrl.substring(at + 7) : repositoryUrl;
    }

    private static long millis(String iso) {
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (Exception e) {
            return 0;
        }
    }
}
