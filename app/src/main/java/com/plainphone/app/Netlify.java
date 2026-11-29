package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Netlify: sites and their deploys. */
final class Netlify extends CloudService {

    private static final String[] HOSTS = {"api.netlify.com"};
    private static final String API = "https://api.netlify.com/api/v1";
    private static final int SITES = 8;

    Netlify() {
        super("netlify", "Netlify", HOSTING, "#00c7b7", "Personal access token",
                "User settings, Applications, Personal access tokens.", null);
    }

    @Override Found connect(String token, String extra) throws Exception {
        JSONObject user = Http.getObject(API + "/user", token, HOSTS, null);
        String name = str(user, "slug");
        if (name.isEmpty()) name = str(user, "full_name");
        return new Found(name.isEmpty() ? "Netlify" : name, "");
    }

    @Override CloudReport report(Context c, DevAccount a, String token) throws Exception {
        CloudReport r = new CloudReport();
        JSONArray sites = Http.getArray(API + "/sites?per_page=" + SITES, token, HOSTS, null);
        List<Long> times = new ArrayList<>(), failed = new ArrayList<>();
        for (int i = 0; i < sites.length() && i < SITES; i++) {
            JSONObject site = at(sites, i);
            JSONArray deploys;
            try {
                deploys = Http.getArray(API + "/sites/" + part(str(site, "id")) + "/deploys?per_page=20",
                        token, HOSTS, null);
            } catch (Exception e) {
                r.section("Sites").add(str(site, "name"), "unavailable", Boolean.FALSE, null);
                r.partial = true;
                continue;
            }
            site(r, site, deploys, times, failed);
        }
        totals(r, sites.length(), times, failed, System.currentTimeMillis());
        return r;
    }

    /** One site's deploys, newest first. */
    static void site(CloudReport r, JSONObject site, JSONArray deploys, List<Long> times,
                     List<Long> failedTimes) {
        String siteId = str(site, "id"), name = str(site, "name");
        String admin = str(site, "admin_url");
        boolean judged = false;
        for (int i = 0; i < deploys.length(); i++) {
            JSONObject d = at(deploys, i);
            String id = str(d, "id"), state = str(d, "state");
            boolean failed = "error".equals(state), ready = "ready".equals(state);
            long when = time(str(d, "created_at"));
            times.add(when);
            if (failed) failedTimes.add(when);
            String url = admin.isEmpty() ? null : admin + "/deploys/" + id;
            String detail = failed ? str(d, "error_message") : str(d, "branch") + " · " + state;
            r.events.add(new CloudEvent("netlify|" + id, CloudReport.DEPLOY,
                    failed ? CloudReport.Health.BAD : ready ? CloudReport.Health.OK : CloudReport.Health.UNKNOWN,
                    (failed ? "Deploy failed · " : ready ? "Deployed · " : "Deploying · ") + name, detail,
                    url, siteId, when));
            if ((failed || ready) && !judged) {
                judged = true;
                r.section("Sites").add(name, state + " · " + Fmt.age(when), ready,
                        str(site, "ssl_url").isEmpty() ? url : str(site, "ssl_url"));
                if (failed) {
                    CloudReport.Issue issue = new CloudReport.Issue(CloudReport.Health.BAD,
                            name + " deploy failed", detail, url).of(CloudReport.DEPLOY, siteId);
                    issue.listed = true;
                    r.issues.add(issue);
                }
                r.actions.add(new CloudReport.Action(siteId, "Build " + name,
                        "Netlify builds the site again from its repository.",
                        token -> Http.send("POST", API + "/sites/" + part(siteId) + "/builds", token,
                                HOSTS, null, null)));
            } else if (ready && judged) {
                // The newest earlier good deploy is what a rollback goes to.
                boolean offered = false;
                for (CloudReport.Action act : r.actions) {
                    if (act.resource.equals(siteId) && act.label.startsWith("Restore")) offered = true;
                }
                if (!offered) {
                    r.actions.add(new CloudReport.Action(siteId, "Restore " + name + " from " + Fmt.age(when),
                            "That earlier deploy becomes the live site.",
                            token -> Http.send("POST", API + "/sites/" + part(siteId) + "/deploys/"
                                    + part(id) + "/restore", token, HOSTS, null, null)));
                }
            }
        }
    }

    static void totals(CloudReport r, int sites, List<Long> times, List<Long> failed, long now) {
        double[] week = CloudReport.perDay(times, 7, now);
        r.value = String.valueOf(Math.round(CloudReport.sum(week)));
        r.label = "deploys, 7 days";
        r.trend = CloudReport.perDay(times, 14, now);
        r.kpi("Sites", sites);
        r.kpi("Deploys 7 d", r.value);
        r.kpi("Failed 7 d", Math.round(CloudReport.sum(CloudReport.perDay(failed, 7, now))));
        r.charts.add(new CloudReport.Chart("Deploys per day", true, r.trend,
                CloudReport.dayTips(r.trend, "deploy", "deploys"), "14 days ago", "today"));
    }
}
