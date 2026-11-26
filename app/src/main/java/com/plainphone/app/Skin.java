package com.plainphone.app;

import android.app.Activity;
import android.graphics.Color;

/**
 * The colours of the home style the visible screen is drawn in. Shared widgets read from
 * {@link #cur()} instead of using literals. {@link #MINIMAL} holds exactly the values the app has
 * always used, so that look does not change.
 */
final class Skin {

    final boolean stage;
    /** Screen and row background; transparent in Stage so the wallpaper shows through. */
    final int bg;
    /** Dialogs and sheets, which must hide what is behind them. */
    final int surface;
    /** Grouped containers and quiet buttons. */
    final int card;
    final int ink;
    /** Secondary text. */
    final int dim;
    /** Divider lines. */
    final int hair;
    /** Container borders. */
    final int outline;
    /** Borders of inputs and buttons. */
    final int stroke;
    /** The pill behind a pressed row. */
    final int press;
    /** The pressed fill of a button. */
    final int buttonPress;
    /** Fill of a selected chip or main button, and the text drawn on it. */
    final int accent;
    final int onAccent;

    private Skin(boolean stage, int bg, int surface, int card, int ink, int dim, int hair, int outline,
                 int stroke, int press, int buttonPress, int accent, int onAccent) {
        this.stage = stage;
        this.bg = bg;
        this.surface = surface;
        this.card = card;
        this.ink = ink;
        this.dim = dim;
        this.hair = hair;
        this.outline = outline;
        this.stroke = stroke;
        this.press = press;
        this.buttonPress = buttonPress;
        this.accent = accent;
        this.onAccent = onAccent;
    }

    static final Skin MINIMAL = new Skin(false,
            Color.BLACK, Color.BLACK, Color.BLACK, Color.WHITE, 0xFF888888, 0xFF1C1C1C, 0xFF2C2C2C,
            Color.WHITE, 0xFF262626, Color.DKGRAY, Color.WHITE, Color.BLACK);

    static final Skin STAGE = new Skin(true,
            Color.TRANSPARENT, 0xF51E243C, 0x8C141A30, Color.WHITE, 0xA6FFFFFF, 0x1FFFFFFF, 0x38FFFFFF,
            0x47FFFFFF, 0x24FFFFFF, 0xFF6D5EF5, 0xFF6D5EF5, Color.WHITE);

    private static volatile Skin current = MINIMAL;

    static Skin cur() {
        return current;
    }

    static void activate(Skin skin) {
        current = skin;
    }

    /** {@code minimal} in the Minimal look, {@code stage} in Stage; for shades only one widget uses. */
    static int pick(int minimal, int stage) {
        return current.stage ? stage : minimal;
    }

    /** The skin a screen is drawn in. The classic home list stays Minimal even while Stage is chosen. */
    static Skin forActivity(Activity activity) {
        if (Config.getHomeStyle(activity) != HomeStyle.STAGE) return MINIMAL;
        if (activity instanceof MainActivity && !HomeSwitch.showsStage(activity)) return MINIMAL;
        return STAGE;
    }
}
