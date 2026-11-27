package com.plainphone.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class StageModelTest {

    private static StageModel two() {
        StageModel m = new StageModel();
        m.open("shell");
        m.open("perf");
        return m;
    }

    @Test
    public void theFirstTwoWindowsStackAndTheNewestIsOnTopWithFocus() {
        StageModel m = two();
        assertEquals(StageModel.TOP, m.box("shell"));
        assertEquals(StageModel.BOTTOM, m.box("perf"));
        assertEquals(Arrays.asList("shell", "perf"), m.shown());
        assertEquals("perf", m.focus);
    }

    @Test
    public void aThirdWindowFloatsOverTheOthersWhenNothingIsFree() {
        StageModel m = two();
        m.open("web");
        assertEquals(Arrays.asList("shell", "perf", "web"), m.shown());
        assertNull(m.freeBox());
        assertTrue(m.rail.isEmpty());
    }

    @Test
    public void focusingRaisesAWindow() {
        StageModel m = two();
        m.focus("shell");
        assertEquals(Arrays.asList("perf", "shell"), m.shown());
    }

    @Test
    public void aMinimisedWindowComesBackToItsPlace() {
        StageModel m = two();
        StageModel.Box moved = new StageModel.Box(0, 0, 0.5f, 0.4f);
        m.place("shell", moved);
        m.minimize("shell");
        assertEquals(Arrays.asList("shell"), m.rail);
        assertEquals("perf", m.focus);
        m.open("shell");
        assertEquals(moved, m.box("shell"));
    }

    @Test
    public void theLargestFreeAreaIsOffered() {
        StageModel m = two();
        m.minimize("shell");
        assertEquals(StageModel.TOP, m.freeBox());
        m.open("web");
        assertEquals(StageModel.TOP, m.box("web"));
    }

    @Test
    public void fillingTheStageParksTheOtherWindows() {
        StageModel m = two();
        m.place("shell", new StageModel.Box(0.01f, 0.02f, 0.97f, 0.95f));
        assertEquals(StageModel.FULL, m.box("shell"));
        assertEquals(Collections.singletonList("shell"), m.shown());
        assertEquals(Collections.singletonList("perf"), m.rail);
    }

    @Test
    public void maximisingTwiceRestoresThePlaceFromBefore() {
        StageModel m = two();
        m.maximize("perf");
        assertTrue(m.fills("perf"));
        assertEquals(Collections.singletonList("shell"), m.rail);
        m.maximize("perf");
        assertEquals(StageModel.BOTTOM, m.box("perf"));
    }

    @Test
    public void openingOverAFullWindowMakesRoom() {
        StageModel m = two();
        m.maximize("shell");
        m.open("web");
        assertEquals(StageModel.TOP, m.box("shell"));
        assertEquals(StageModel.BOTTOM, m.box("web"));
    }

    @Test
    public void sizesAreKeptWithinTheStage() {
        StageModel m = two();
        m.place("shell", new StageModel.Box(0.9f, -1f, 0.05f, 0.4f));
        StageModel.Box b = m.box("shell");
        assertEquals(new StageModel.Box(1 - StageModel.MIN_W, 0, StageModel.MIN_W, 0.4f), b);
    }

    @Test
    public void theLayoutButtonTilesThenMaximisesThenBringsTheRestBack() {
        StageModel m = two();
        m.focus("shell");
        m.cycleLayout();
        assertEquals(new StageModel.Box(0, 0, 0.5f, 1), m.box("shell"));
        assertEquals(new StageModel.Box(0.5f, 0, 0.5f, 1), m.box("perf"));
        m.cycleLayout();
        assertTrue(m.fills("shell"));
        assertEquals(Collections.singletonList("perf"), m.rail);
        m.cycleLayout();
        assertEquals(StageModel.TOP, m.box("shell"));
        assertEquals(StageModel.BOTTOM, m.box("perf"));
        assertTrue(m.rail.isEmpty());
    }

    @Test
    public void closingForgetsTheWindowsComputerAndState() {
        StageModel m = two();
        m.hosts.put("shell", "desk");
        m.extras.put("shell", "7");
        m.close("shell");
        assertEquals(Arrays.asList("perf"), m.windows());
        assertEquals(0, m.hosts.size() + m.extras.size());
        assertEquals("perf", m.focus);
    }

    @Test
    public void survivesARoundTripAndIgnoresRubbish() {
        StageModel m = two();
        m.place("shell", new StageModel.Box(0.1f, 0.1f, 0.6f, 0.5f));
        m.minimize("perf");
        m.hosts.put("shell", "desk");
        m.extras.put("web", "https://example.com/a\nb");
        m.layout = StageModel.SIDE_BY_SIDE;
        StageModel back = StageModel.parse(m.serialize() + "nonsense\nwin\tx\toops\n");
        assertEquals(m.shown(), back.shown());
        assertEquals(m.box("shell"), back.box("shell"));
        assertEquals(m.rail, back.rail);
        assertEquals("desk", back.hosts.get("shell"));
        assertEquals("https://example.com/a b", back.extras.get("web"));
        assertEquals(StageModel.SIDE_BY_SIDE, back.layout);
        assertEquals("shell", back.focus);
    }

    @Test
    public void readsTheTwoSlotLayoutSavedBefore() {
        StageModel m = StageModel.parse("layout\t0\nfocus\tshell\nslot\t0\tshell\nslot\t1\tperf\nrail\tweb\n");
        assertEquals(StageModel.TOP, m.box("shell"));
        assertEquals(StageModel.BOTTOM, m.box("perf"));
        assertEquals(Collections.singletonList("web"), m.rail);
        assertEquals("shell", m.focus);
    }
}
