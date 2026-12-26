package com.birblabs.crows.app.view;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.font.FontRenderContext;
import java.awt.geom.PathIterator;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import org.jsoup.nodes.Element;

/**
 * Characters outside the basic plane that are not emoji, drawn as outlines: the web view paints a stray box
 * over whatever follows one of them.
 */
final class Glyphs {
    private static final float EM = 100;

    // Asking the system for its fonts takes a while.
    private static final class Fonts {
        private static final Font[] ALL = Stream.concat(
                        Stream.of(new Font(Font.DIALOG, Font.PLAIN, 1), new Font(Font.SERIF, Font.PLAIN, 1)),
                        Stream.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts()))
                .toArray(Font[]::new);
    }

    private Glyphs() {
    }

    /** Empty when no font on this computer has the character. */
    static Optional<Element> svg(int point) {
        var found = Stream.of(Fonts.ALL).filter(font -> font.canDisplay(point)).findFirst();
        if (found.isEmpty()) {
            return Optional.empty();
        }
        var font = found.get().deriveFont(EM);
        var context = new FontRenderContext(null, true, true);
        var vector = font.createGlyphVector(context, Character.toChars(point));
        var line = font.getLineMetrics(Character.toString(point), context);
        var width = vector.getLogicalBounds().getWidth();
        var path = path(vector.getOutline().getPathIterator(null));
        if (path.isEmpty() || width <= 0) {
            return Optional.empty();
        }
        var svg = new Element("svg")
                .attr("class", "glyph")
                .attr("viewbox", String.format(Locale.ROOT, "0 %.1f %.1f %.1f", -line.getAscent(), width,
                        line.getAscent() + line.getDescent()))
                .attr("style", String.format(Locale.ROOT, "width:%.3fem;height:%.3fem;vertical-align:-%.3fem",
                        width / EM, (line.getAscent() + line.getDescent()) / EM, line.getDescent() / EM))
                .attr("aria-label", Character.toString(point));
        svg.appendElement("path").attr("fill", "currentColor").attr("d", path);
        return Optional.of(svg);
    }

    private static String path(PathIterator outline) {
        var written = new StringBuilder();
        var at = new double[6];
        for (; !outline.isDone(); outline.next()) {
            var kind = outline.currentSegment(at);
            written.append("MLQCZ".charAt(kind));
            var values = switch (kind) {
                case PathIterator.SEG_MOVETO, PathIterator.SEG_LINETO -> 2;
                case PathIterator.SEG_QUADTO -> 4;
                case PathIterator.SEG_CUBICTO -> 6;
                default -> 0;
            };
            for (var i = 0; i < values; i++) {
                written.append(i == 0 ? "" : " ").append(Math.round(at[i] * 10) / 10.0);
            }
        }
        return written.toString();
    }
}
