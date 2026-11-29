package com.plainphone.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;

public class CloudReportTest {

    private static final long DAY = 24L * 3600 * 1000;
    private static final long NOW = 1_800_000_000_000L;

    private static JSONObject deploy(String project, String state, long ago) throws Exception {
        return new JSONObject().put("name", project).put("state", state).put("created", NOW - ago)
                .put("buildingAt", NOW - ago).put("ready", NOW - ago + 40_000);
    }

    @Test
    public void countsPerDayOldestFirstAndDropsWhatIsOutside() {
        double[] days = CloudReport.perDay(
                Arrays.asList(NOW, NOW - DAY / 2, NOW - DAY, NOW - 5 * DAY, NOW + DAY, 0L), 3, NOW);
        assertArrayEquals(new double[]{0, 1, 2}, days, 0);
    }

    @Test
    public void aProjectFailsOnlyWhenItsNewestFinishedDeployFailed() throws Exception {
        CloudReport r = new CloudReport();
        Vercel.summarise(r, new JSONArray()
                .put(deploy("site", "BUILDING", 1000))
                .put(deploy("site", "ERROR", 2000))
                .put(deploy("docs", "READY", 3000))
                .put(deploy("docs", "ERROR", 4000)), NOW);
        assertEquals(1, r.issues.size());
        assertEquals("site build failed", r.issues.get(0).title);
        assertEquals(CloudReport.Health.BAD, r.health());
        assertEquals("4", r.value);
        assertEquals("2", r.kpis.get(1).value);
        assertEquals(14, r.trend.length);
    }

    @Test
    public void noDeploymentsIsHealthyAndHasNoCharts() {
        CloudReport r = new CloudReport();
        Vercel.summarise(r, new JSONArray(), NOW);
        assertEquals("0", r.value);
        assertEquals(CloudReport.Health.OK, r.health());
        assertTrue(r.charts.isEmpty());
    }

    @Test
    public void githubCountsReviewsAndReportsFailedActions() {
        CloudReport r = new CloudReport();
        ServiceData.Section reviews = new ServiceData.Section("Review requested");
        for (int i = 0; i < 20; i++) reviews.add("pr", "repo");
        ServiceData.Section actions = new ServiceData.Section("Actions");
        actions.add("a/b", "ci · failure", Boolean.FALSE, "https://example.test");
        actions.add("a/c", "ci · success", Boolean.TRUE, null);
        r.sections.add(reviews);
        r.sections.add(actions);
        Github.judge(r);
        assertEquals("20+", r.value);
        assertEquals(1, r.issues.size());
        assertEquals("a/b", r.issues.get(0).title);
    }

    @Test
    public void githubTakesTheNewestDaysSkippingDaysThatDoNotExist() {
        int[][] grid = {{1, 2, 3, 4, 5, 6, 7}, {8, 9, -1, -1, -1, -1, -1}};
        assertArrayEquals(new double[]{7, 8, 9}, Github.lastDays(grid, 3), 0);
    }

    @Test
    public void supabaseHeadlineIsTheSizeAndFullConnectionsWarn() {
        CloudReport r = new CloudReport();
        r.sections.add(new ServiceData.Section("Health").add("Status", "ACTIVE_HEALTHY"));
        r.sections.add(new ServiceData.Section("Database").add("Size", "412 MB").add("Connections", "50 / 60"));
        Supabase.summarise(r);
        assertEquals("412 MB", r.value);
        assertEquals(CloudReport.Health.WARN, r.health());
        assertEquals(1, r.meters.size());
    }

    @Test
    public void supabaseStatusDecidesHowBadItIs() {
        CloudReport paused = new CloudReport();
        Supabase.judge(paused, "INACTIVE");
        assertEquals(CloudReport.Health.WARN, paused.health());
        CloudReport broken = new CloudReport();
        Supabase.judge(broken, "ACTIVE_UNHEALTHY");
        assertEquals(CloudReport.Health.BAD, broken.health());
        CloudReport unread = new CloudReport();
        Supabase.judge(unread, "unavailable");
        assertEquals(CloudReport.Health.UNKNOWN, unread.health());
    }
}
