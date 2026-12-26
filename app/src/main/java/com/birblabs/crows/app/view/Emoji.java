package com.birblabs.crows.app.view;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.ZipInputStream;
import javafx.scene.image.Image;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;

/**
 * Color emoji as pictures (Twemoji), since the toolkit draws none by itself, and other characters outside
 * the basic plane as outlines.
 */
final class Emoji {
    private static final int LONGEST = 10;
    private static final int JOINER = 0x200D;
    private static final int AS_EMOJI = 0xFE0F;
    private static final int KEYCAP = 0x20E3;
    private static final String SELECTOR = "fe0f";

    // Read on first use: a few thousand small files.
    private static final class Pictures {
        private static final Map<String, byte[]> BY_NAME = read();
        // Text writes the presentation selectors in more ways than the file names do.
        private static final Map<String, byte[]> BY_BARE_NAME = BY_NAME.entrySet().stream()
                .collect(Collectors.toMap(entry -> bare(Arrays.stream(entry.getKey().split("-"))),
                        Map.Entry::getValue, (first, second) -> first));
        private static final Set<Integer> STARTS = BY_NAME.keySet().stream()
                .map(name -> Integer.parseInt(name.split("-")[0], 16))
                .collect(Collectors.toSet());

        private static Map<String, byte[]> read() {
            var found = new HashMap<String, byte[]>();
            try (var zip = new ZipInputStream(Emoji.class.getResourceAsStream("/com/birblabs/crows/app/twemoji.zip"))) {
                for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                    found.put(entry.getName().replace(".png", ""), zip.readAllBytes());
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return found;
        }
    }

    private Emoji() {
    }

    private static String bare(Stream<String> parts) {
        return parts.filter(part -> !part.equals(SELECTOR)).collect(Collectors.joining("-"));
    }

    /** The picture of code points written in hexadecimal and joined by hyphens, or null. */
    static Image image(String name) {
        var bytes = Pictures.BY_NAME.get(name);
        return bytes == null ? null : new Image(new ByteArrayInputStream(bytes));
    }

    /** The same markup with nothing left in the text that the web view would get wrong. */
    static String html(String html) {
        var document = Jsoup.parseBodyFragment(html);
        document.outputSettings().prettyPrint(false);
        var texts = new ArrayList<TextNode>();
        document.body().traverse((node, depth) -> {
            if (node instanceof TextNode text) {
                texts.add(text);
            }
        });
        texts.forEach(Emoji::draw);
        return references(document.body().html());
    }

    private static void draw(TextNode node) {
        var points = node.getWholeText().codePoints().toArray();
        var text = new StringBuilder();
        var drawn = false;
        for (var at = 0; at < points.length;) {
            var length = mayStart(points, at) ? Math.min(LONGEST, points.length - at) : 0;
            byte[] picture = null;
            while (length > 0 && (picture = picture(points, at, length)) == null) {
                length--;
            }
            Element replaced;
            if (length > 0) {
                replaced = new Element("img")
                        .attr("class", "emoji")
                        .attr("alt", new String(points, at, length))
                        .attr("src", "data:image/png;base64,"
                                + Base64.getEncoder().encodeToString(picture));
                at += length;
            } else if (Character.isSupplementaryCodePoint(points[at])) {
                var letter = Glyphs.svg(points[at++]);
                if (letter.isEmpty()) {
                    text.append('\uFFFD');
                    drawn = true;
                    continue;
                }
                replaced = letter.get();
            } else {
                text.appendCodePoint(points[at++]);
                continue;
            }
            if (!text.isEmpty()) {
                node.before(new TextNode(text.toString()));
                text.setLength(0);
            }
            node.before(replaced);
            drawn = true;
        }
        if (drawn) {
            if (!text.isEmpty()) {
                node.before(new TextNode(text.toString()));
            }
            node.remove();
        }
    }

    // Most characters start no emoji, and keycaps start with plain ones.
    private static boolean mayStart(int[] points, int at) {
        return Pictures.STARTS.contains(points[at]) && (points[at] >= 0x80
                || at + 1 < points.length && (points[at + 1] == AS_EMOJI || points[at + 1] == KEYCAP));
    }

    private static byte[] picture(int[] points, int from, int length) {
        // Signs such as the copyright one are text unless the emoji form is asked for.
        if (length == 1 && !Character.isEmojiPresentation(points[from])) {
            return null;
        }
        // A selector left over after an emoji is not a part of it.
        if (length > 1 && points[from + length - 1] == JOINER) {
            return null;
        }
        return Pictures.BY_BARE_NAME.get(bare(IntStream.range(from, from + length)
                .mapToObj(at -> Integer.toHexString(points[at]))));
    }

    private static String references(String html) {
        var written = new StringBuilder(html.length());
        html.codePoints().forEach(point -> {
            if (Character.isSupplementaryCodePoint(point)) {
                written.append("&#x").append(Integer.toHexString(point)).append(';');
            } else {
                written.append((char) point);
            }
        });
        return written.toString();
    }
}
