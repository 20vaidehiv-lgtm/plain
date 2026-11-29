package com.plainphone.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Feed, monitors, and how each service's answers are read (shapes follow the published APIs). */
public class CloudServicesTest {

    private static final long NOW = 1_800_000_000_000L;
    private static final long DAY = 24L * 3600 * 1000;

    private static CloudEvent event(String id, long time) {
        return new CloudEvent(id, CloudReport.DEPLOY, CloudReport.Health.OK, id, "", null, null, time);
    }

    private static CloudReport.Issue issue(String title) {
        return new CloudReport.Issue(CloudReport.Health.BAD, title, "", null).of(CloudReport.DEPLOY, "r");
    }

    @Test
    public void problemsAreAnnouncedWhenTheyStartAndEndButNotOnTheFirstRead() {
        CloudHistory.Changes first = CloudHistory.diff(null,
                Collections.singletonList(issue("a")), "acc", "vercel", NOW);
        assertTrue(first.started.isEmpty());
        assertEquals(1, first.open.size());
        CloudHistory.Changes second = CloudHistory.diff(first.open,
                Arrays.asList(issue("a"), issue("b")), "acc", "vercel", NOW);
        assertEquals(1, second.started.size());
        assertEquals("b", second.started.get(0).title);
        CloudHistory.Changes third = CloudHistory.diff(second.open,
                Collections.singletonList(issue("b")), "acc", "vercel", NOW);
        assertTrue(third.started.isEmpty());
        assertEquals("Resolved: a", third.ended.get(0).title);
        assertEquals(CloudReport.DEPLOY, third.ended.get(0).category);
    }

    @Test
    public void anIncompleteReadEndsNothing() {
        CloudHistory.Changes first = CloudHistory.diff(null,
                Collections.singletonList(issue("a")), "acc", "vercel", NOW);
        CloudHistory.Changes partial = CloudHistory.diff(first.open, new ArrayList<>(), true, "acc",
                "vercel", NOW);
        assertTrue(partial.ended.isEmpty());
        CloudHistory.Changes again = CloudHistory.diff(partial.open,
                Collections.singletonList(issue("a")), "acc", "vercel", NOW);
        assertTrue(again.started.isEmpty());
    }

    @Test
    public void theFeedKeepsOneEventPerIdNewestFirstForThirtyDays() {
        List<CloudEvent> merged = CloudHistory.merge(
                Arrays.asList(event("a", NOW - 5000), event("old", NOW - 31 * DAY)),
                Arrays.asList(event("a", NOW - 1000), event("b", NOW - 2000)), NOW);
        assertEquals(2, merged.size());
        assertEquals("a", merged.get(0).id);
        assertEquals(NOW - 1000, merged.get(0).time);
    }

    @Test
    public void anEventSurvivesBeingStored() throws Exception {
        CloudEvent e = new CloudEvent("i", CloudReport.CODE, CloudReport.Health.WARN, "t", "d",
                "https://x.test", "res", NOW).from("acc", "github");
        CloudEvent back = CloudEvent.fromJson(e.toJson());
        assertEquals("res", back.resource);
        assertEquals("github", back.service);
        assertEquals(CloudReport.Health.WARN, back.health);
        assertNull(CloudEvent.fromJson(event("n", 1).toJson()).url);
    }

    @Test
    public void aSiteIsDownAfterTwoFailuresAndSaysSoOnce() {
        CloudMonitors.Monitor m = new CloudMonitors.Monitor("m", "https://example.test/");
        assertNull(m.record(new CloudMonitors.Sample(1, 10, true)));
        assertNull(m.record(new CloudMonitors.Sample(2, 10, false)));
        assertEquals(Boolean.TRUE, m.record(new CloudMonitors.Sample(3, 10, false)));
        assertNull(m.record(new CloudMonitors.Sample(4, 10, false)));
        assertEquals(Boolean.FALSE, m.record(new CloudMonitors.Sample(5, 10, true)));
        assertEquals("example.test", m.name());
        for (int i = 0; i < 400; i++) m.record(new CloudMonitors.Sample(10 + i, 10, true));
        assertEquals(CloudMonitors.KEEP, m.samples.size());
    }

    @Test
    public void onlyHttpsAddressesAreWatched() {
        assertEquals("https://example.com", CloudMonitors.normalise(" example.com "));
        assertNull(CloudMonitors.normalise("http://example.com"));
        assertNull(CloudMonitors.normalise("two words.com"));
        assertNull(CloudMonitors.normalise("localhost"));
    }

    @Test
    public void everyServiceHasItsOwnKind() {
        Set<String> kinds = new HashSet<>();
        for (CloudService s : CloudService.all()) assertTrue(kinds.add(s.kind));
        assertEquals(11, kinds.size());
        assertNotNull(CloudService.of(DevAccount.SUPABASE));
    }

    @Test
    public void netlifyReportsTheNewestFailureAndOffersToGoBack() throws Exception {
        CloudReport r = new CloudReport();
        JSONArray deploys = new JSONArray()
                .put(new JSONObject().put("id", "d2").put("state", "error").put("error_message", "boom")
                        .put("created_at", "2027-01-02T00:00:00Z"))
                .put(new JSONObject().put("id", "d1").put("state", "ready")
                        .put("created_at", "2027-01-01T00:00:00Z"))
                .put(new JSONObject().put("id", "d0").put("state", "ready")
                        .put("created_at", "2026-12-31T00:00:00Z"));
        Netlify.site(r, new JSONObject().put("id", "s").put("name", "site"), deploys, new ArrayList<>(),
                new ArrayList<>());
        assertEquals(1, r.issues.size());
        assertEquals("boom", r.issues.get(0).detail);
        assertEquals(3, r.events.size());
        assertEquals(2, r.actions.size());   // build, and restore d1 only
    }

    @Test
    public void renderLogsComeOutOldestFirstWithLevels() throws Exception {
        List<CloudReport.LogLine> lines = Render.lines(new JSONArray()
                .put(new JSONObject().put("timestamp", "2027-01-01T00:00:02Z").put("message", "b")
                        .put("labels", new JSONArray().put(new JSONObject().put("name", "level")
                                .put("value", "error"))))
                .put(new JSONObject().put("timestamp", "2027-01-01T00:00:01Z").put("message", "a")));
        assertEquals("a", lines.get(0).text);
        assertEquals("bad", lines.get(1).level);
    }

    @Test
    public void railwayRefusalsAreErrorsAndCrashesAreProblems() throws Exception {
        try {
            Railway.data(new JSONObject().put("errors", new JSONArray().put(new JSONObject())));
            throw new AssertionError("refusal accepted");
        } catch (Http.HttpException expected) {
            assertEquals(403, expected.status);
        }
        CloudReport r = new CloudReport();
        Railway.project(r, "p", "api", new JSONArray().put(new JSONObject().put("node",
                new JSONObject().put("id", "d").put("status", "CRASHED")
                        .put("createdAt", "2027-01-01T00:00:00.000Z"))), new ArrayList<>());
        assertEquals(CloudReport.Health.BAD, r.health());
        assertEquals(2, r.actions.size());
        assertEquals(2, r.logs.size());
    }

    @Test
    public void flyCountsRunningMachinesAndFailingChecks() throws Exception {
        CloudReport r = new CloudReport();
        int[] count = {0, 0};
        Fly.app(r, "app", "deployed", new JSONArray()
                .put(new JSONObject().put("id", "1").put("state", "started"))
                .put(new JSONObject().put("id", "2").put("state", "stopped").put("checks",
                        new JSONArray().put(new JSONObject().put("name", "http").put("status", "critical")))),
                count);
        assertEquals(2, count[0]);
        assertEquals(1, count[1]);
        assertEquals(1, r.issues.size());
    }

    @Test
    public void neonOnlyComplainsAboutTheNewestOperationAndSuspendsOnlyRunningComputes() throws Exception {
        CloudReport r = new CloudReport();
        Neon.operations(r, "db", new JSONArray()
                .put(new JSONObject().put("id", "2").put("action", "start_compute").put("status", "finished"))
                .put(new JSONObject().put("id", "1").put("action", "start_compute").put("status", "failed")));
        assertTrue(r.issues.isEmpty());
        assertEquals(2, r.events.size());
        Neon.endpoints(r, "u", "db", new JSONArray()
                .put(new JSONObject().put("id", "a").put("current_state", "active"))
                .put(new JSONObject().put("id", "b").put("current_state", "idle")));
        assertEquals(3, r.actions.size());
    }

    @Test
    public void upstashChartsTheSeries() throws Exception {
        CloudReport r = new CloudReport();
        JSONArray series = new JSONArray()
                .put(new JSONObject().put("x", "2027-01-01 10:00:00 +0000 UTC").put("y", 1))
                .put(new JSONObject().put("x", "2027-01-01 11:00:00 +0000 UTC").put("y", 2));
        long commands = Upstash.database(r, new JSONObject().put("database_name", "cache").put("state", "active"),
                new JSONObject().put("daily_net_commands", 7).put("throughput", series));
        assertEquals(7, commands);
        assertEquals(1, r.charts.size());
        assertEquals("11:00 UTC: 2", r.charts.get(0).tips[1]);
    }

    @Test
    public void cloudflareAddsHoursAcrossZones() throws Exception {
        JSONObject sum = new JSONObject().put("requests", 100).put("cachedRequests", 25).put("responseStatusMap",
                new JSONArray().put(new JSONObject().put("edgeResponseStatus", 503).put("requests", 4)));
        JSONObject answer = new JSONObject().put("data", new JSONObject().put("viewer", new JSONObject()
                .put("zones", new JSONArray().put(new JSONObject().put("httpRequests1hGroups", new JSONArray()
                        .put(new JSONObject().put("sum", sum).put("dimensions",
                                new JSONObject().put("datetime", "2027-01-01T10:00:00Z"))))))));
        Cloudflare.Traffic t = new Cloudflare.Traffic();
        t.add(answer);
        t.add(answer);
        t.add(new JSONObject().put("data", JSONObject.NULL));
        assertEquals(200, t.requests);
        assertEquals(8, t.classes[3]);
        CloudReport r = new CloudReport();
        t.into(r);
        assertEquals("200", r.value);
        assertEquals("25%", r.kpis.get(1).value);
        assertEquals(200, r.charts.get(0).values[0], 0);
    }

    @Test
    public void sentryTraceListsExceptionAndFrames() throws Exception {
        JSONObject frame = new JSONObject().put("filename", "a.ts").put("function", "pay")
                .put("lineNo", 4).put("inApp", true);
        List<CloudReport.LogLine> lines = SentryService.trace(new JSONObject().put("title", "TypeError")
                .put("entries", new JSONArray().put(new JSONObject().put("type", "exception").put("data",
                        new JSONObject().put("values", new JSONArray().put(new JSONObject()
                                .put("type", "TypeError").put("value", "x is undefined").put("stacktrace",
                                        new JSONObject().put("frames", new JSONArray().put(frame)))))))));
        assertEquals(3, lines.size());
        assertEquals("at pay (a.ts:4)", lines.get(2).text);
        assertEquals("warn", lines.get(2).level);
    }

    @Test
    public void githubLogLinesLoseTheirTimeAndMarkers() {
        List<CloudReport.LogLine> lines = Github.lines(
                "2027-01-01T10:00:00.1234567Z ##[error]Process failed\r\nplain\n");
        assertEquals(2, lines.size());
        assertEquals("Process failed", lines.get(0).text);
        assertEquals("bad", lines.get(0).level);
        assertTrue(lines.get(0).time > 0);
        assertEquals("plain", lines.get(1).text);
    }

    @Test
    public void githubFailedRunsCanBeReRun() throws Exception {
        CloudReport r = new CloudReport();
        r.issues.add(issue("o/r"));
        r.issues.get(0).of(CloudReport.DEPLOY, "o/r");
        Github.runs(r, "o/r", new JSONArray()
                .put(new JSONObject().put("id", 2).put("status", "in_progress"))
                .put(new JSONObject().put("id", 1).put("status", "completed").put("conclusion", "failure")
                        .put("updated_at", "2027-01-01T00:00:00Z")));
        assertEquals(1, r.events.size());
        assertEquals(1, r.actions.size());
        assertTrue(r.issues.get(0).listed);
    }

    @Test
    public void vercelOffersRollbackToTheDeployBeforeTheLiveOne() throws Exception {
        JSONArray list = new JSONArray();
        for (int i = 0; i < 3; i++) {
            list.put(new JSONObject().put("uid", "u" + i).put("name", "site").put("projectId", "p")
                    .put("state", "READY").put("target", "production").put("created", NOW - i * DAY));
        }
        CloudReport r = new CloudReport();
        Vercel.summarise(r, list, NOW);
        assertEquals(3, r.events.size());
        assertEquals(2, r.actions.size());
        assertEquals("u1", r.actions.get(1).resource);
    }

    @Test
    public void supabaseLogsTurnOldestFirstFromMicroseconds() throws Exception {
        List<CloudReport.LogLine> lines = Supabase.lines(new JSONArray()
                .put(new JSONObject().put("timestamp", NOW * 1000 + 5000).put("event_message", "ERROR: b"))
                .put(new JSONObject().put("timestamp", NOW * 1000).put("event_message", "a")));
        assertEquals("a", lines.get(0).text);
        assertEquals(NOW, lines.get(0).time);
        assertEquals("bad", lines.get(1).level);
    }
}
