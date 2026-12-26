package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RangesTest {
    private static void fabric(String range, String version, Boolean expected) {
        assertEquals(Optional.ofNullable(expected), Ranges.fabric(List.of(range)).accepts(version),
                range + " / " + version);
    }

    private static void maven(String range, String version, Boolean expected) {
        assertEquals(Optional.ofNullable(expected), Ranges.maven(range).accepts(version), range + " / " + version);
    }

    @Test
    void fabricOperatorsCompareNumbersNotText() {
        fabric(">=1.20", "1.20.1", true);
        fabric(">=1.20.10", "1.20.9", false);
        fabric(">1.20", "1.20.0", false);
        fabric("<=1.20.1", "1.20.1", true);
        fabric("<1.21", "1.20.6", true);
        fabric("1.20", "1.20.0", true);
        fabric("=1.20.1", "1.20.2", false);
        fabric("*", "whatever", true);
    }

    @Test
    void fabricShortcuts() {
        fabric("1.20.x", "1.20.6", true);
        fabric("1.20.x", "1.21", false);
        fabric("1.20.*", "1.20", true);
        fabric("~1.20.1", "1.20.4", true);
        fabric("~1.20.1", "1.21", false);
        fabric("~1.20.1", "1.20", false);
        fabric("^0.5.8", "0.9", true);
        fabric("^1.2.3", "2.0.0", false);
    }

    @Test
    void fabricCombinesBySpaceAndByList() {
        fabric(">=1.20 <1.20.3", "1.20.2", true);
        fabric(">=1.20 <1.20.3", "1.20.4", false);
        assertEquals(Optional.of(true), Ranges.fabric(List.of("1.19.x", "1.20.x")).accepts("1.20.1"));
        assertEquals(Optional.of(false), Ranges.fabric(List.of("1.19.x", "1.18.x")).accepts("1.20.1"));
    }

    @Test
    void preReleasesComeBeforeReleasesAndBuildsDoNotCount() {
        fabric(">=2.0.0", "2.0.0-beta.1", false);
        fabric(">=2.0.0-", "2.0.0-beta.1", true);
        fabric(">=2.0.0-beta.2", "2.0.0-beta.10", true);
        fabric(">=0.92.2", "0.92.2+1.20.1", true);
    }

    @Test
    void whatCannotBeReadIsUnsure() {
        fabric(">=0.5.0", "mc1.20.1-0.5.8", null);
        fabric("mc1.20.1-0.5.8", "mc1.20.1-0.5.8", true);
        fabric(">=abc", "1.0", null);
        assertEquals(Optional.of(true), Ranges.fabric(List.of(">=abc", "1.x")).accepts("1.0"));
        maven("[1.0,2.0)", "banana", null);
        maven("[1.0", "1.0", null);
    }

    @Test
    void mavenIntervals() {
        maven("[1.20,1.21)", "1.20.1", true);
        maven("[1.20,1.21)", "1.21", false);
        maven("(,1.0]", "1.0", true);
        maven("(1.0,)", "1.0", false);
        maven("[47,)", "47.4.10", true);
        maven("[1.20.1]", "1.20.1", true);
        maven("[1.20.1]", "1.20.2", false);
        maven("[1,2),[3,4)", "3.5", true);
        maven("[1,2),[3,4)", "2.5", false);
        maven("*", "anything", true);
        maven("", "anything", true);
        maven("1.0", "0.1", true);
    }

    @Test
    void mavenQualifiersAtABoundaryAreUnsure() {
        maven("[2.0,)", "2.0-beta", null);
        maven("[2.0,)", "2.1-beta", true);
        maven("[2.0,)", "1.20.1-2.3.4", false);
    }

    @Test
    void theRangeKeepsItsText() {
        assertEquals("[1,2)", Ranges.maven("[1,2)").text());
        assertEquals("1.x || 2.x", Ranges.fabric(List.of("1.x", "2.x")).text());
    }

    @Test
    void aBuildNumberAtAMavenBoundaryIsUnsure() {
        maven("(,0.1.9]", "0.1.9+1.21.1", null);
        maven("(2.2,)", "2.2+mc1.20.1", null);
        maven("[1,2)", "1.5+build", true);
    }
}
