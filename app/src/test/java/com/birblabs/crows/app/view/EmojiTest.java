package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.regex.Pattern;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class EmojiTest {
    private static final Pattern IMAGE =
            Pattern.compile("<img class=\"emoji\" alt=\"([^\"]*)\" src=\"data:image/png;base64,[^\"]+\">");

    private static String shapes(String html) {
        return IMAGE.matcher(Emoji.html(html)).replaceAll("[$1]");
    }

    @Test
    void turnsAnEmojiIntoItsPicture() {
        assertEquals("<p>a [&#x1f600;] b</p>", shapes("<p>a \uD83D\uDE00 b</p>"));
    }

    @Test
    void keepsComposedEmojiInOnePicture() {
        // A flag, a family joined by zero width joiners, a skin tone and a keycap.
        var flag = "\uD83C\uDDE7\uD83C\uDDF7";
        var family = "\uD83D\uDC69\u200D\uD83D\uDC69\u200D\uD83D\uDC67";
        var wave = "\uD83D\uDC4B\uD83C\uDFFD";
        var keycap = "1\uFE0F\u20E3";

        for (var emoji : new String[] {flag, family, wave, keycap}) {
            var shaped = shapes(emoji);
            assertTrue(shaped.matches("\\[[^\\[\\]]+]"), emoji + " became " + shaped);
        }
    }

    @Test
    void findsAJoinedEmojiHoweverItsSelectorsAreWritten() {
        // Eye in a speech bubble, fully qualified, and a rainbow flag typed without its selector.
        var eye = new String(new int[] {0x1F441, 0xFE0F, 0x200D, 0x1F5E8, 0xFE0F}, 0, 5);
        var flag = new String(new int[] {0x1F3F3, 0x200D, 0x1F308}, 0, 3);

        assertEquals(1, Emoji.html(eye).split("<img", -1).length - 1);
        assertEquals(1, Emoji.html(flag).split("<img", -1).length - 1);
    }

    @Test
    void goesThroughALongPlainTextAtOnce() {
        var text = "<p>" + "Plain words about a mod, version 1.20.1 - #1 * 2. ".repeat(40_000) + "</p>";

        var written = assertTimeoutPreemptively(Duration.ofSeconds(3), () -> Emoji.html(text));

        assertEquals(text, written);
    }

    @Test
    void leavesPlainTextAndTextSymbolsAlone() {
        assertEquals("<p>1 # 2024 \u00A9 \u00AE</p>", shapes("<p>1 # 2024 \u00A9 \u00AE</p>"));
        assertTrue(shapes("\u00A9\uFE0F").startsWith("["), "asked for as emoji");
        assertTrue(shapes("\u2764\uFE0F").startsWith("["), "a heart asked for as emoji");
    }

    @Test
    void neverLeavesACharacterTheWebViewWouldSpoil() {
        // Mathematical bold A and a private use character of a high plane are not emoji.
        var page = Emoji.html("<p title=\"\uD835\uDC00\">a\uD835\uDC00b\uDBC0\uDC00c</p>");

        assertTrue(page.startsWith("<p title=\"&#x1d400;\">a"), page);
        var text = page.replaceAll("<[^>]*>", "");
        assertFalse(text.contains("&#x1d400;") || text.contains("&#x100000;"), text);
        assertTrue(text.contains("b\uFFFDc"), "no font draws the second: " + text);
    }

    @Test
    void drawsARareLetterAsItsOutline() {
        var letter = Emoji.html("\uD835\uDC00");

        assumeTrue(!letter.equals("\uFFFD"), "no font on this computer has the letter");
        assertTrue(letter.matches("<svg class=\"glyph\" viewbox=\"[^\"]+\" style=\"[^\"]+\" aria-label=\"&#x1d400;\">"
                + "<path fill=\"currentColor\" d=\"M[^\"]+\"></path></svg>"), letter);
    }

    @Test
    void doesNotTouchAttributesAndKeepsMarkup() {
        assertEquals("<a href=\"https://x/?a=1&amp;b=2\">x &lt; y</a>",
                Emoji.html("<a href=\"https://x/?a=1&amp;b=2\">x &lt; y</a>"));
    }

    @Test
    void givesThePictureOfAName() {
        FxToolkit.run(() -> {
            assertNotNull(Emoji.image("1f1e7-1f1f7"));
            assertNull(Emoji.image("zz"));
        });
    }
}
