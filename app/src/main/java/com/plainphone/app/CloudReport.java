package com.plainphone.app;

import java.util.ArrayList;
import java.util.List;

/** What the Cloud pages show about one account, worked out from the service's answers. */
final class CloudReport {

    enum Health { OK, UNKNOWN, WARN, BAD }

    /** Kinds of events and problems, used by the feed's filters and the alert rules. */
    static final String DEPLOY = "deploy", CODE = "code", DATA = "data", QUOTA = "quota",
            ERROR = "error", UPTIME = "uptime", OTHER = "other";

    static final class Issue {
        final Health health;
        final String title, detail, url;
        String category = OTHER;
        /** What the problem is about, to find its log and actions. */
        String resource;
        /** The service already lists a matching event, so the feed does not need one from this. */
        boolean listed;

        Issue(Health health, String title, String detail, String url) {
            this.health = health;
            this.title = title;
            this.detail = detail;
            this.url = url;
        }

        Issue of(String category, String resource) {
            this.category = category;
            this.resource = resource;
            return this;
        }
    }

    static final class Kpi {
        final String label, value;

        Kpi(String label, String value) {
            this.label = label;
            this.value = value;
        }
    }

    static final class Chart {
        final String title;
        final boolean bars;
        final double[] values;
        /** What a touched point says, one per value. */
        final String[] tips;
        /** Which bars stand for failures; may be null. */
        boolean[] bad;
        final String from, to;

        Chart(String title, boolean bars, double[] values, String[] tips, String from, String to) {
            this.title = title;
            this.bars = bars;
            this.values = values;
            this.tips = tips;
            this.from = from;
            this.to = to;
        }
    }

    static final class Meter {
        final String label, value;
        final double part;

        Meter(String label, String value, double part) {
            this.label = label;
            this.value = value;
            this.part = Math.max(0, Math.min(1, part));
        }
    }

    /** Something that changes the service. Always confirmed by the user before it runs. */
    static final class Action {
        interface Call {
            void run(String token) throws Exception;
        }

        final String resource, label, question;
        final Call call;

        Action(String resource, String label, String question, Call call) {
            this.resource = resource;
            this.label = label;
            this.question = question;
            this.call = call;
        }
    }

    static final class LogLine {
        final long time;
        /** "info", "warn" or "bad". */
        final String level;
        final String text;

        LogLine(long time, String level, String text) {
            this.time = time;
            this.level = level;
            this.text = text;
        }
    }

    /** Where the log of one thing can be read from. */
    static final class LogSource {
        interface Fetch {
            List<LogLine> read(String token) throws Exception;
        }

        final String resource, name;
        final Fetch fetch;

        LogSource(String resource, String name, Fetch fetch) {
            this.resource = resource;
            this.name = name;
            this.fetch = fetch;
        }
    }

    /** A meter this full is worth a warning. */
    static final double NEARLY_FULL = 0.8;

    /** The headline number and what it counts. */
    String value = "-";
    String label = "";
    /** Recent history of the headline, oldest first; may be null. */
    double[] trend;
    final List<Issue> issues = new ArrayList<>();
    final List<Kpi> kpis = new ArrayList<>();
    final List<Chart> charts = new ArrayList<>();
    final List<Meter> meters = new ArrayList<>();
    final List<CloudEvent> events = new ArrayList<>();
    final List<Action> actions = new ArrayList<>();
    final List<LogSource> logs = new ArrayList<>();
    List<ServiceData.Section> sections = new ArrayList<>();
    /** Some request failed, so a problem missing from this report may still be there. */
    boolean partial;
    /** GitHub's year of contributions; null elsewhere. */
    int[][] heatmap;
    int heatmapTotal;

    Health health() {
        Health worst = Health.OK;
        for (Issue i : issues) worst = worse(worst, i.health);
        return worst;
    }

    static Health worse(Health a, Health b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }

    ServiceData.Section section(String header) {
        for (ServiceData.Section s : sections) if (s.header.equals(header)) return s;
        ServiceData.Section s = new ServiceData.Section(header);
        sections.add(s);
        return s;
    }

    void kpi(String label, Object value) {
        kpis.add(new Kpi(label, String.valueOf(value)));
    }

    private static final long DAY = 24L * 3600 * 1000;

    /**
     * How many of {@code times} fall in each of the last {@code days} 24-hour stretches up to
     * {@code now}, oldest first.
     */
    static double[] perDay(List<Long> times, int days, long now) {
        double[] out = new double[days];
        for (long t : times) {
            if (t <= 0 || t > now) continue;
            long back = (now - t) / DAY;
            if (back < days) out[days - 1 - (int) back]++;
        }
        return out;
    }

    /** Tips for {@link #perDay} values: "last 24 h: 3 deploys", "2 days ago: 1 deploy". */
    static String[] dayTips(double[] values, String one, String many) {
        String[] out = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            int back = values.length - 1 - i;
            String when = back == 0 ? "last 24 h" : back == 1 ? "1 day ago" : back + " days ago";
            long n = Math.round(values[i]);
            out[i] = when + ": " + n + " " + (n == 1 ? one : many);
        }
        return out;
    }

    static double sum(double[] values) {
        double total = 0;
        for (double v : values) total += v;
        return total;
    }
}
