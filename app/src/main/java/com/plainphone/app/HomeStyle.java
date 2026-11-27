package com.plainphone.app;

/** The looks the home screen can take. */
enum HomeStyle {
    MINIMAL("Minimal", "The original: black, white, one list."),
    STAGE("Stage", "Tiled windows, a rail and a dock over a wallpaper you choose.");

    final String label;
    final String description;

    HomeStyle(String label, String description) {
        this.label = label;
        this.description = description;
    }

    /** The stored name back to a style; anything unknown is Minimal. */
    static HomeStyle parse(String stored) {
        for (HomeStyle style : values()) if (style.name().equals(stored)) return style;
        return MINIMAL;
    }
}
