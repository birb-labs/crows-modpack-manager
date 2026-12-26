package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.regex.Pattern;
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
    void leavesPlainTextAndTextSymbolsAlone() {
        assertEquals("<p>1 # 2024 \u00A9 \u00AE</p>", shapes("<p>1 # 2024 \u00A9 \u00AE</p>"));
        assertTrue(shapes("\u00A9\uFE0F").startsWith("["), "asked for as emoji");
        assertTrue(shapes("\u2764\uFE0F").startsWith("["), "a heart asked for as emoji");
    }

    @Test
    void sendsCharactersOutsideTheBasicPlaneAsReferences() {
        // Mathematical bold A and a rare Han character are not emoji, and loadContent would break them.
        assertEquals("<p title=\"&#x1d400;\">&#x1d400; &#x20000;</p>",
                Emoji.html("<p title=\"\uD835\uDC00\">\uD835\uDC00 \uD840\uDC00</p>"));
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
