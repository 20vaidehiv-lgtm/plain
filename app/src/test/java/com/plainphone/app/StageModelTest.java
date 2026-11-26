package com.plainphone.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;

public class StageModelTest {

    private static StageModel two() {
        StageModel m = new StageModel();
        m.open("shell");
        m.open("perf");
        return m;
    }

    @Test
    public void openingFillsEmptySlotsInOrderAndFocusesTheNewWindow() {
        StageModel m = two();
        assertArrayEquals(new String[]{"shell", "perf"}, m.slots);
        assertEquals("perf", m.focus);
    }

    @Test
    public void openingWhenFullReplacesTheUnfocusedWindowWhichIsParked() {
        StageModel m = two();
        m.focus("shell");
        m.open("web");
        assertArrayEquals(new String[]{"shell", "web"}, m.slots);
        assertEquals(Arrays.asList("perf"), m.rail);
    }

    @Test
    public void minimisingLeavesTheSlotEmptyAndTheNextWindowFillsIt() {
        StageModel m = two();
        m.minimize("shell");
        assertNull(m.slots[0]);
        assertEquals("perf", m.slots[1]);
        assertEquals(Arrays.asList("shell"), m.rail);
        m.open("web");
        assertEquals("web", m.slots[0]);
    }

    @Test
    public void aWantedSlotIsUsed() {
        StageModel m = two();
        m.minimize("shell");
        m.minimize("perf");
        m.open("web", 1);
        assertNull(m.slots[0]);
        assertEquals("web", m.slots[1]);
    }

    @Test
    public void singleLayoutShowsTheFocusedSlotAndListsTheOtherInTheRail() {
        StageModel m = two();
        m.layout = StageModel.SINGLE;
        m.focus("shell");
        assertEquals(Arrays.asList(0), m.visibleSlots());
        assertEquals(Arrays.asList("perf"), m.railItems());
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
        m.minimize("perf");
        m.hosts.put("shell", "desk");
        m.extras.put("web", "https://example.com/a\nb");
        m.layout = StageModel.SIDE_BY_SIDE;
        StageModel back = StageModel.parse(m.serialize() + "nonsense\nslot\t9\tx\n");
        assertArrayEquals(m.slots, back.slots);
        assertEquals(m.rail, back.rail);
        assertEquals("desk", back.hosts.get("shell"));
        assertEquals("https://example.com/a b", back.extras.get("web"));
        assertEquals(StageModel.SIDE_BY_SIDE, back.layout);
        assertEquals("shell", back.focus);
    }
}
