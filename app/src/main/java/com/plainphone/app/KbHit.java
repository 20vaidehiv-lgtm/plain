package com.plainphone.app;

import android.content.Intent;

import java.io.File;

/** One row of keyboard search: what it shows, what a tap inserts, and what its arrow opens. */
final class KbHit {

    enum Kind { FILE, CONTENT, CONTACT, NOTE, TODO, WEB, RECENT, LOCKED, PLUGIN, PERMISSION, HINT, RESULT }

    final Kind kind;
    final String title, subtitle;
    /** Text a plain tap inserts; null = a tap opens instead (WEB, LOCKED, PERMISSION). */
    final String insert;
    /** FILE / CONTENT only; enables the "/" and paperclip buttons. */
    final File file;
    /** What the arrow (and WEB / LOCKED tap) launches, or null. */
    final Intent open;
    final String section;
    /** PERMISSION only: "files" or "contacts". */
    final String access;
    /** LOCKED only: the section whose PIN unlocks it from the keyboard, or null (open Plain instead). */
    final Lock lock;
    /** RESULT only: which of the home search's sources the row came from, and the query that found it. */
    SearchResult.Kind from;
    String query;

    private KbHit(Kind kind, String title, String subtitle, String insert, File file, Intent open,
                  String section, String access, Lock lock) {
        this.kind = kind;
        this.title = title;
        this.subtitle = subtitle;
        this.insert = insert;
        this.file = file;
        this.open = open;
        this.section = section;
        this.access = access;
        this.lock = lock;
    }

    static KbHit file(File file, String subtitle) {
        return new KbHit(Kind.FILE, file.getName(), subtitle, file.getName(), file, null, "FILES", null, null);
    }

    static KbHit content(File file, String subtitle, String snippet) {
        return new KbHit(Kind.CONTENT, file.getName(), subtitle, snippet, file, null, "INSIDE DOCUMENTS", null, null);
    }

    static KbHit contact(String name, String subtitle, String insert, Intent open) {
        return new KbHit(Kind.CONTACT, name, subtitle, insert, null, open, "CONTACTS", null, null);
    }

    static KbHit note(String title, String preview, String text, Intent open) {
        return new KbHit(Kind.NOTE, title, preview, text, null, open, "NOTES", null, null);
    }

    static KbHit todo(String text, String subtitle, Intent open) {
        return new KbHit(Kind.TODO, text, subtitle, text, null, open, "TO-DO", null, null);
    }

    static KbHit web(String title, String subtitle, Intent open) {
        return new KbHit(Kind.WEB, title, subtitle, null, null, open, "SEARCH THE WEB", null, null);
    }

    static KbHit recent(String query, Intent open) {
        return new KbHit(Kind.RECENT, query, "Recent", null, null, open, "RECENT", null, null);
    }

    static KbHit locked(String title, Lock lock, Intent open) {
        return new KbHit(Kind.LOCKED, title, lock == null ? "Open Plain to unlock" : "Tap to unlock with PIN",
                null, null, open, lock == Lock.TODOS ? "TO-DO" : "NOTES", null, lock);
    }

    /** A Plain plugin by name. {@code lock} is set while its PIN gate is closed: a tap asks for the PIN
     *  on the keyboard first, then opens it ({@code open} always goes through Plain, which gates it again). */
    static KbHit plugin(String label, String subtitle, Lock lock, Intent open) {
        return new KbHit(Kind.PLUGIN, label, subtitle, null, null, open, "PLUGINS", null, lock);
    }

    static KbHit permission(String title, String access) {
        return new KbHit(Kind.PERMISSION, title, "Tap to allow", null, null, null, "DEVICE", access, null);
    }

    /**
     * A row of the home search's own sources (apps, commands, calculator, settings...). A tap opens it in
     * an invisible Activity, which runs the same search again and picks this row, so it behaves exactly
     * as it does at home. {@code insert} is what a tap types instead (a calculator answer), or null.
     */
    static KbHit result(SearchResult r, String section, String query, String insert) {
        KbHit h = new KbHit(Kind.RESULT, r.title, r.subtitle, insert, null, null, section, null, null);
        h.from = r.kind;
        h.query = query;
        return h;
    }

    static KbHit hint(String text) {
        return new KbHit(Kind.HINT, text, null, null, null, null, null, null, null);
    }
}
