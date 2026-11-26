package com.plainphone.app;

/** The text colours of the two grounds Stage content sits on: pale windows and dark glass. */
final class StagePalette {

    final boolean light;
    final int ink;
    final int dim;
    final int hair;
    /** A quiet fill, for chips and secondary controls. */
    final int soft;

    private StagePalette(boolean light, int ink, int dim, int hair, int soft) {
        this.light = light;
        this.ink = ink;
        this.dim = dim;
        this.hair = hair;
        this.soft = soft;
    }

    static final StagePalette LIGHT = new StagePalette(true, 0xFF1B2030, 0xFF6A7488, 0x14000000, 0x14283250);
    static final StagePalette DARK = new StagePalette(false, 0xFFFFFFFF, 0xA6FFFFFF, 0x1FFFFFFF, 0x24FFFFFF);
}
