package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One kind of cloud service: how to connect it and how to read it. */
abstract class CloudService {

    final String kind, name, group, colour;
    /** What to paste, and where the least permission needed is explained. */
    final String tokenLabel, tokenHelp;
    /** A second thing to ask for, or null. */
    final String extraLabel;

    CloudService(String kind, String name, String group, String colour, String tokenLabel,
                 String tokenHelp, String extraLabel) {
        this.kind = kind;
        this.name = name;
        this.group = group;
        this.colour = colour;
        this.tokenLabel = tokenLabel;
        this.tokenHelp = tokenHelp;
        this.extraLabel = extraLabel;
    }

    /** The account found for a pasted token: what to call it, and what else to remember. */
    static final class Found {
        final String label, base;

        Found(String label, String base) {
            this.label = label;
            this.base = base == null ? "" : base;
        }
    }

    /** The secret to store for what was typed; services with two parts join them. */
    String secret(String token, String extra) {
        return token;
    }

    /** Checks the secret against the service. Blocking. Throws if it is refused. */
    abstract Found connect(String secret, String extra) throws Exception;

    /** Everything the pages show about an account. Blocking. */
    abstract CloudReport report(Context c, DevAccount a, String secret) throws Exception;

    // --- the catalogue ------------------------------------------------------------

    static final String HOSTING = "Hosting and edge", DATA_GROUP = "Data", CODE_GROUP = "Code and errors";

    private static List<CloudService> all;

    static synchronized List<CloudService> all() {
        if (all == null) {
            List<CloudService> list = new ArrayList<>();
            list.add(new Cloudflare());
            list.add(Vercel.service());
            list.add(new Netlify());
            list.add(new Railway());
            list.add(new Render());
            list.add(new Fly());
            list.add(new Neon());
            list.add(Supabase.service());
            list.add(new Upstash());
            list.add(Github.service());
            list.add(new SentryService());
            all = Collections.unmodifiableList(list);
        }
        return all;
    }

    static CloudService of(String kind) {
        for (CloudService s : all()) if (s.kind.equals(kind)) return s;
        return null;
    }

    // --- shared helpers -----------------------------------------------------------

    /** Epoch milliseconds of an ISO-8601 time, or 0. */
    static long time(String iso) {
        if (iso == null || iso.isEmpty()) return 0;
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (Exception e) {
            try {
                return OffsetDateTime.parse(iso).toInstant().toEpochMilli();
            } catch (Exception ignored) {
                return 0;
            }
        }
    }

    /** The array under {@code key}, never null. */
    static JSONArray array(JSONObject o, String key) {
        JSONArray a = o == null ? null : o.optJSONArray(key);
        return a == null ? new JSONArray() : a;
    }

    /** The object at {@code i}, or an empty one. */
    static JSONObject at(JSONArray a, int i) {
        JSONObject o = a.optJSONObject(i);
        return o == null ? new JSONObject() : o;
    }

    /** A string, with JSON null read as empty. */
    static String str(JSONObject o, String key) {
        return o == null || o.isNull(key) ? "" : o.optString(key);
    }

    /** "warn" or "bad" for a log severity word, else "info". */
    static String level(String severity) {
        String s = severity == null ? "" : severity.toLowerCase(java.util.Locale.ROOT);
        if (s.startsWith("err") || s.startsWith("fatal") || s.startsWith("crit")
                || s.equals("stderr")) {
            return "bad";
        }
        return s.startsWith("warn") ? "warn" : "info";
    }

    static Map<String, String> header(String name, String value) {
        Map<String, String> h = new HashMap<>();
        h.put(name, value);
        return h;
    }

    static Map<String, String> basic(String userAndPassword) {
        return header("Authorization", "Basic " + java.util.Base64.getEncoder()
                .encodeToString(userAndPassword.getBytes(StandardCharsets.UTF_8)));
    }

    /** A path part that came from the service, made safe to put in an address. */
    static String part(String raw) {
        return Http.q(raw).replace("+", "%20");
    }
}
