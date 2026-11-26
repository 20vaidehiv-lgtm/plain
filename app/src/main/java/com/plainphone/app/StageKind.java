package com.plainphone.app;

/** How each kind of window looks in Stage: its name, icon and tile colours. */
enum StageKind {
    SHELL("shell", "Shell", StageIcon.TERMINAL, 0xFF2B3440, 0xFF0F141B),
    SCREEN("screen", "Screen", StageIcon.MONITOR, 0xFF4C8DFF, 0xFF2753D6),
    PERF("perf", "Processes", StageIcon.PULSE, 0xFF2FCB8E, 0xFF128F63),
    WEB("web", "Web", StageIcon.GLOBE, 0xFFFF9A4D, 0xFFE5571C),
    NOTES("notes", "Notes", StageIcon.PENCIL, 0xFFFFD25A, 0xFFF0A100),
    TODO("todo", "To-do", StageIcon.CHECK_CIRCLE, 0xFFFF9A4D, 0xFFE5571C),
    RECORDER("recorder", "Recorder", StageIcon.MIC, 0xFFFF6B6B, 0xFFD83A4A),
    VAULT("vault", "Vault", StageIcon.LOCK, 0xFF6D5EF5, 0xFF3B2DB8),
    CHESS("chess", "Chess", StageIcon.PAWN, 0xFF2B3440, 0xFF0F141B),
    MAP("map", "Map", StageIcon.GLOBE, 0xFF2FCB8E, 0xFF128F63),
    STATS("stats", "Stats", StageIcon.PULSE, 0xFF4C8DFF, 0xFF2753D6),
    GITHUB("github", "GitHub", StageIcon.FILE_CODE, 0xFF2B3440, 0xFF0F141B),
    VERCEL("vercel", "Vercel", StageIcon.CHIP, 0xFF2B3440, 0xFF0F141B),
    SUPABASE("supabase", "Supabase", StageIcon.SERVER, 0xFF2FCB8E, 0xFF128F63),
    ART("art", "Home art", StageIcon.IMAGE, 0xFFB46BFF, 0xFF6D5EF5);

    final String id;
    final String label;
    final String icon;
    final int top;
    final int bottom;

    StageKind(String id, String label, String icon, int top, int bottom) {
        this.id = id;
        this.label = label;
        this.icon = icon;
        this.top = top;
        this.bottom = bottom;
    }

    /** Whether the window is pale frosted glass rather than dark. */
    boolean light() {
        return this == NOTES || this == TODO || this == RECORDER || this == VAULT || this == STATS;
    }

    static StageKind of(String id) {
        for (StageKind k : values()) if (k.id.equals(id)) return k;
        return null;
    }

    /** Whether a window of this kind talks to a paired computer. */
    boolean needsHost() {
        PanelKind k = PanelKind.byId(id);
        return k != null && k.needsDevice;
    }

    /** The kind of service account it needs, or null. */
    String accountKind() {
        PanelKind k = PanelKind.byId(id);
        return k == null ? null : k.accountKind;
    }
}
