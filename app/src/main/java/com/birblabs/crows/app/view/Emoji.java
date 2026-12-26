package com.birblabs.crows.app.view;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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

    // Read on first use: a few thousand small files.
    private static final class Pictures {
        private static final Map<String, byte[]> BY_NAME = read();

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
            var length = Math.min(LONGEST, points.length - at);
            String name = null;
            while (length > 0 && (name = picture(points, at, length)) == null) {
                length--;
            }
            Element replaced;
            if (length > 0) {
                replaced = new Element("img")
                        .attr("class", "emoji")
                        .attr("alt", new String(points, at, length))
                        .attr("src", "data:image/png;base64,"
                                + Base64.getEncoder().encodeToString(Pictures.BY_NAME.get(name)));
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

    private static String picture(int[] points, int from, int length) {
        // Signs such as the copyright one are text unless the emoji form is asked for.
        if (length == 1 && !Character.isEmojiPresentation(points[from])) {
            return null;
        }
        var joined = IntStream.range(from, from + length).anyMatch(at -> points[at] == JOINER);
        var name = IntStream.range(from, from + length)
                .filter(at -> joined || points[at] != AS_EMOJI)
                .mapToObj(at -> Integer.toHexString(points[at]))
                .collect(Collectors.joining("-"));
        return Pictures.BY_NAME.containsKey(name) ? name : null;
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
