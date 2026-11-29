package com.plainphone.app;

import org.json.JSONException;
import org.json.JSONObject;

/** One line of the activity feed. */
final class CloudEvent {

    /** The same for the same happening, however often it is read. */
    final String id;
    String accountId = "";
    /** The account's service kind, or "uptime". */
    String service = "";
    final String category;
    final CloudReport.Health health;
    final String title, detail, url, resource;
    final long time;

    CloudEvent(String id, String category, CloudReport.Health health, String title, String detail,
               String url, String resource, long time) {
        this.id = id;
        this.category = category;
        this.health = health;
        this.title = title == null ? "" : title;
        this.detail = detail == null ? "" : detail;
        this.url = url == null || url.isEmpty() ? null : url;
        this.resource = resource;
        this.time = time;
    }

    CloudEvent from(String accountId, String service) {
        this.accountId = accountId;
        this.service = service;
        return this;
    }

    boolean problem() {
        return health == CloudReport.Health.BAD || health == CloudReport.Health.WARN;
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id).put("account", accountId).put("service", service).put("category", category)
                .put("health", health.name()).put("title", title).put("detail", detail)
                .put("time", time);
        if (url != null) o.put("url", url);
        if (resource != null) o.put("resource", resource);
        return o;
    }

    static CloudEvent fromJson(JSONObject o) throws JSONException {
        CloudReport.Health health;
        try {
            health = CloudReport.Health.valueOf(o.optString("health"));
        } catch (IllegalArgumentException e) {
            health = CloudReport.Health.UNKNOWN;
        }
        return new CloudEvent(o.getString("id"), o.optString("category", CloudReport.OTHER), health,
                o.optString("title"), o.optString("detail"), o.optString("url", null),
                o.optString("resource", null), o.optLong("time"))
                .from(o.optString("account"), o.optString("service"));
    }
}
