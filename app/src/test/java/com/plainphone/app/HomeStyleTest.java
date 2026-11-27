package com.plainphone.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HomeStyleTest {

    @Test
    public void storedNamesRoundTripAndUnknownOnesAreMinimal() {
        for (HomeStyle style : HomeStyle.values()) assertEquals(style, HomeStyle.parse(style.name()));
        assertEquals(HomeStyle.MINIMAL, HomeStyle.parse(null));
        assertEquals(HomeStyle.MINIMAL, HomeStyle.parse("PROMPT"));   // a style from an earlier attempt
    }

    @Test
    public void wallpaperNamesRoundTripAndUnknownOnesGetTheDefault() {
        for (StageWallpaper w : StageWallpaper.values()) assertEquals(w, StageWallpaper.parse(w.name()));
        assertEquals(StageWallpaper.ECLIPSE, StageWallpaper.parse(null));
        assertEquals(StageWallpaper.ECLIPSE, StageWallpaper.parse("MARBLE"));
    }

    @Test
    public void stageIsAbandonedOnlyAfterRepeatedUnsettledStarts() {
        assertFalse(HomeSwitch.shouldFallBack(0));
        assertFalse(HomeSwitch.shouldFallBack(HomeSwitch.MAX_FAILED_STARTS - 1));
        assertTrue(HomeSwitch.shouldFallBack(HomeSwitch.MAX_FAILED_STARTS));
    }
}
