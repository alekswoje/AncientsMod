package com.aleks.ancientsmod.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RollRangesTest {

    @Test
    void aRangeThatStandsInForTheNumberStays() {
        for (String line : new String[] {
                "Monsters that Hit you deal (10-20)% less",
                "+(1.0-2.0) to maximum Life",
                "Fires (2-3) additional Arrows",
                "after 4 seconds, gain (10-20)% less Damage",
                "Kills: (0 / 14,200)"}) {
            assertEquals(line, RollRanges.stripRun("  ", line));
        }
    }

    @Test
    void aRangeAfterItsRolledNumberIsHidden() {
        assertEquals("", RollRanges.stripRun("  +4.7 to maximum Life", " (4-6)"));
        assertEquals("", RollRanges.stripRun("", " (10-20, 2-4)"));
        assertEquals("12% less Damage", RollRanges.stripRun("", "12% less Damage (10-20)"));
        assertEquals("12% less Damage for 4 seconds", RollRanges.stripRun("", "12% less Damage (10-20) for 4 seconds"));
    }
}
