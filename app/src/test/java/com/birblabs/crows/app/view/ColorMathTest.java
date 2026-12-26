package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class ColorMathTest {
    private static void assertClose(String expected, int actual, int tolerance) {
        var wanted = ColorMath.parse(expected).orElseThrow();
        for (var shift : new int[] {16, 8, 0}) {
            var off = Math.abs((wanted >> shift & 0xff) - (actual >> shift & 0xff));
            assertTrue(off <= tolerance, expected + " but was " + ColorMath.hex(actual));
        }
    }

    @Test
    void theWheelGivesTheColorsOfTheDesign() {
        var scheme = ColorScheme.standard().mode(ColorScheme.Mode.TETRAD).turnedTo(355);
        var colors = scheme.angles().stream().map(angle -> scheme.color(angle, 0)).toList();

        assertEquals(List.of(355.0, 25.0, 175.0, 205.0), scheme.angles());
        assertClose("#A33643", colors.get(0), 3);
        assertClose("#AA6639", colors.get(1), 3);
        assertClose("#448F30", colors.get(2), 3);
        assertClose("#246C60", colors.get(3), 3);
    }

    @Test
    void theWheelFollowsPaintersAngles() {
        double[][] anchors = {{0, 0}, {30, 28}, {60, 38}, {90, 49}, {120, 60}, {150, 78}, {180, 120}, {210, 180},
            {240, 215}, {270, 255}, {300, 280}, {330, 320}, {360, 360}};
        for (var anchor : anchors) {
            assertEquals(anchor[1] % 360, ColorMath.hue(anchor[0]), 0.001);
        }
        for (var angle = 0; angle < 360; angle += 5) {
            assertEquals(angle, ColorMath.angle(ColorMath.hue(angle)), 0.001);
        }
    }

    @Test
    void hexIsReadWithOrWithoutTheSignAndShortened() {
        assertEquals(OptionalInt.of(0xA33643), ColorMath.parse(" #a33643 "));
        assertEquals(OptionalInt.of(0xAABBCC), ColorMath.parse("abc"));
        assertEquals(OptionalInt.empty(), ColorMath.parse("#12345"));
        assertEquals(OptionalInt.empty(), ColorMath.parse("red"));
        assertEquals(OptionalInt.empty(), ColorMath.parse(null));
        assertEquals("#00000F", ColorMath.hex(15));
    }

    @Test
    void theModelsGoThereAndBack() {
        for (var rgb : new int[] {0x000000, 0xFFFFFF, 0xA33643, 0x246C60, 0x808080, 0x00FFFF}) {
            var hsv = ColorMath.hsv(rgb);
            assertEquals(rgb, ColorMath.rgb(hsv));
            var hsl = ColorMath.hsl(rgb);
            assertEquals(rgb, ColorMath.fromHsl(hsl[0], hsl[1], hsl[2]));
            var cmyk = ColorMath.cmyk(rgb);
            assertEquals(rgb, ColorMath.fromCmyk(cmyk[0], cmyk[1], cmyk[2], cmyk[3]));
        }
        assertArrayEquals(new double[] {0, 1, 0.5}, ColorMath.hsl(0xFF0000), 0.001);
        assertArrayEquals(new double[] {0, 0, 0, 1}, ColorMath.cmyk(0), 0.001);
    }

    @Test
    void aColorPutBackOnTheWheelStaysTheSame() {
        for (var rgb : new int[] {0xA33643, 0x246C60, 0x00FFFF, 0xFFFFFF, 0x000000, 0x777777}) {
            var scheme = ColorScheme.of(rgb);
            assertClose(ColorMath.hex(rgb), scheme.color(scheme.angles().getFirst(), 0), 1);
        }
    }

    @Test
    void variationsAreLighterAndThenDarker() {
        var scheme = ColorScheme.of(0xAA3939);
        var base = ColorMath.hsv(scheme.color(0, 0));

        for (var step : new int[] {-2, -1, 1, 2}) {
            var made = ColorMath.hsv(scheme.color(0, step));
            assertEquals(Math.min(1, base.saturation() * (1 + 0.25 * step)), made.saturation(), 0.01);
            assertEquals(Math.min(1, base.value() * (1 - 0.25 * step)), made.value(), 0.01);
        }
    }

    @Test
    void eachModePlacesItsColors() {
        var scheme = ColorScheme.of(0xFF0000);

        assertEquals(List.of(0.0), scheme.angles());
        assertEquals(List.of(0.0, 180.0), scheme.complement(true).angles());
        assertEquals(List.of(0.0, 30.0, 330.0), scheme.mode(ColorScheme.Mode.ADJACENT).angles());
        assertEquals(List.of(0.0, 150.0, 210.0), scheme.mode(ColorScheme.Mode.TRIAD).angles());
        assertEquals(List.of(0.0, 30.0, 180.0, 210.0), scheme.mode(ColorScheme.Mode.TETRAD).angles());
        assertEquals(List.of(0.0, 30.0, 180.0, 210.0),
                scheme.mode(ColorScheme.Mode.TETRAD).complement(true).angles());
        assertEquals(3, scheme.mode(ColorScheme.Mode.FREE).angles().size());
        assertEquals(2, scheme.mode(ColorScheme.Mode.FREE).count(2).angles().size());
        assertEquals(1, scheme.mode(ColorScheme.Mode.FREE).count(1).angles().size());
    }

    @Test
    void draggingAHandleTurnsOrSpreads() {
        var tetrad = ColorScheme.of(0xFF0000).mode(ColorScheme.Mode.TETRAD);

        assertEquals(List.of(90.0, 120.0, 270.0, 300.0), tetrad.drag(0, 90, false).angles());
        assertEquals(List.of(0.0, 45.0, 180.0, 225.0), tetrad.drag(1, 45, false).angles());
        assertEquals(List.of(20.0, 50.0, 200.0, 230.0), tetrad.drag(2, 200, false).angles());
        assertEquals(List.of(0.0, 40.0, 180.0, 220.0), tetrad.drag(3, 220, false).angles());

        var adjacent = ColorScheme.of(0xFF0000).mode(ColorScheme.Mode.ADJACENT);
        assertEquals(List.of(0.0, 50.0, 310.0), adjacent.drag(2, 310, false).angles());
        var triad = ColorScheme.of(0xFF0000).mode(ColorScheme.Mode.TRIAD);
        assertEquals(List.of(0.0, 140.0, 220.0), triad.drag(1, 140, false).angles());

        var free = ColorScheme.of(0xFF0000).mode(ColorScheme.Mode.FREE);
        var turned = free.drag(1, free.angles().get(1) + 10, false).angles();
        assertEquals(10.0, turned.get(0), 0.001);
        var alone = free.drag(1, 200, true).angles();
        assertEquals(0.0, alone.get(0), 0.001);
        assertEquals(200.0, alone.get(1), 0.001);
    }

    @Test
    void theDiscPlacesAndReadsAShade() {
        var center = ColorScheme.shadeAt(0, 0);
        assertArrayEquals(new double[] {2.0 / 3, 2.0 / 3}, center, 0.001);
        for (var point : new double[][] {{0.25, 0}, {-0.3, 0.2}, {0, -0.4}}) {
            var shade = ColorScheme.shadeAt(point[0], point[1]);
            assertArrayEquals(point, ColorScheme.discAt(shade[0], shade[1]), 0.001);
        }
    }
}
