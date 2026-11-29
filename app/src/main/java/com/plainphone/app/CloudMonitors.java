package com.plainphone.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;

/**
 * Uptime checks run by the phone itself: a plain GET of each watched address, with no token or
 * cookie, and the outcome kept for the last day and a half.
 */
final class CloudMonitors {

    private CloudMonitors() {}

    /** Checks kept per site: 36 hours of one every 15 minutes. */
    static final int KEEP = 144;
    /** Failed checks in a row before a site counts as down: one can be the phone's own network. */
    static final int FAILS_FOR_DOWN = 2;
    private static final int TIMEOUT_MS = 10_000;
    private static final String PREFS = "cloud";

    static final class Sample {
        final long time;
        final int ms;
        final boolean up;

        Sample(long time, int ms, boolean up) {
            this.time = time;
            this.ms = ms;
            this.up = up;
        }
    }

    static final class Monitor {
        final String id, url;
        /** Days until the certificate expires, or -1 if unknown. */
        int certDays = -1;
        final List<Sample> samples = new ArrayList<>();

        Monitor(String id, String url) {
            this.id = id;
            this.url = url;
        }

        String name() {
            return url.replaceFirst("^https://", "").replaceFirst("/$", "");
        }

        boolean down() {
            int n = samples.size();
            if (n < FAILS_FOR_DOWN) return false;
            for (int i = n - FAILS_FOR_DOWN; i < n; i++) if (samples.get(i).up) return false;
            return true;
        }

        /** Share of kept checks that succeeded, 0 to 1; 1 when there are none. */
        double uptime() {
            if (samples.isEmpty()) return 1;
            int up = 0;
            for (Sample s : samples) if (s.up) up++;
            return up / (double) samples.size();
        }

        /** Appends a check; returns true or false when the site just went down or came back. */
        Boolean record(Sample s) {
            boolean before = down();
            samples.add(s);
            while (samples.size() > KEEP) samples.remove(0);
            boolean after = down();
            return before == after ? null : after;
        }
    }

    /** The address to watch for what was typed, or null if it cannot be one. Only HTTPS. */
    static String normalise(String typed) {
        String s = typed == null ? "" : typed.trim();
        if (s.isEmpty() || s.contains(" ") || s.startsWith("http://")) return null;
        if (!s.startsWith("https://")) s = "https://" + s;
        try {
            URL u = new URL(s);
            return u.getHost() == null || u.getHost().indexOf('.') < 0 ? null : s;
        } catch (java.net.MalformedURLException e) {
            return null;
        }
    }

    static synchronized List<Monitor> all(Context c) {
        List<Monitor> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("monitors", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Monitor m = new Monitor(o.getString("id"), o.getString("url"));
                m.certDays = o.optInt("cert", -1);
                JSONArray s = o.optJSONArray("samples");
                for (int j = 0; s != null && j < s.length(); j++) {
                    JSONArray one = s.getJSONArray(j);
                    m.samples.add(new Sample(one.getLong(0), one.getInt(1), one.getInt(2) == 1));
                }
                out.add(m);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static void save(Context c, List<Monitor> monitors) {
        JSONArray a = new JSONArray();
        try {
            for (Monitor m : monitors) {
                JSONArray s = new JSONArray();
                for (Sample x : m.samples) s.put(new JSONArray().put(x.time).put(x.ms).put(x.up ? 1 : 0));
                a.put(new JSONObject().put("id", m.id).put("url", m.url).put("cert", m.certDays)
                        .put("samples", s));
            }
        } catch (JSONException ignored) {
        }
        prefs(c).edit().putString("monitors", a.toString()).apply();
    }

    static synchronized void add(Context c, String url) {
        List<Monitor> list = all(c);
        for (Monitor m : list) if (m.url.equals(url)) return;
        list.add(new Monitor(DevAccount.newId(), url));
        save(c, list);
    }

    static synchronized void remove(Context c, String id) {
        List<Monitor> list = all(c);
        list.removeIf(m -> m.id.equals(id));
        save(c, list);
    }

    /**
     * Checks every site once. Blocking. Returns the events for sites that just went down or came
     * back.
     */
    static List<CloudEvent> checkAll(Context c) {
        List<CloudEvent> events = new ArrayList<>();
        for (Monitor watched : all(c)) {
            int[] cert = {-1};
            Sample s = check(watched.url, cert);
            synchronized (CloudMonitors.class) {
                // Read again: the list may have been edited while the check ran.
                List<Monitor> list = all(c);
                for (Monitor m : list) {
                    if (!m.id.equals(watched.id)) continue;
                    if (cert[0] >= 0) m.certDays = cert[0];
                    Boolean changed = m.record(s);
                    if (changed != null) {
                        events.add(new CloudEvent("up|" + m.id + "|" + s.time, CloudReport.UPTIME,
                                changed ? CloudReport.Health.BAD : CloudReport.Health.OK,
                                m.name() + (changed ? " is down" : " is back"),
                                changed ? FAILS_FOR_DOWN + " failed checks in a row" : s.ms + " ms",
                                m.url, m.id, s.time).from("", CloudReport.UPTIME));
                    }
                }
                save(c, list);
            }
        }
        CloudHistory.add(c, events);
        return events;
    }

    private static Sample check(String url, int[] certDays) {
        long start = System.currentTimeMillis();
        boolean up = false;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(TIMEOUT_MS);
            c.setReadTimeout(TIMEOUT_MS);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", "plain-uptime/1");
            int status = c.getResponseCode();
            up = status < 400;
            if (c instanceof HttpsURLConnection) {
                Certificate[] chain = ((HttpsURLConnection) c).getServerCertificates();
                if (chain.length > 0 && chain[0] instanceof X509Certificate) {
                    long left = ((X509Certificate) chain[0]).getNotAfter().getTime() - start;
                    certDays[0] = (int) Math.max(0, left / (24L * 3600 * 1000));
                }
            }
        } catch (Exception ignored) {
            // Unreachable, timed out or a bad certificate: down.
        } finally {
            if (c != null) c.disconnect();
        }
        return new Sample(start, (int) (System.currentTimeMillis() - start), up);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
