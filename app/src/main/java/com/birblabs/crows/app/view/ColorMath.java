package com.birblabs.crows.app.view;

import java.util.Locale;
import java.util.OptionalInt;

/** Colors as 0xRRGGBB, their other models and the painter's wheel. */
final class ColorMath {
    record Hsv(double hue, double saturation, double value) {}

    // Wheel angle, then the hue and the brightness found there.
    private static final double[][] WHEEL = {
        {0, 0, 1}, {30, 28, 1}, {60, 38, 1}, {90, 49, 1}, {120, 60, 1}, {150, 78, 0.933}, {175, 107.4, 0.8415},
        {180, 120, 0.8}, {210, 180, 0.6}, {240, 215, 0.67}, {270, 255, 0.686}, {300, 280, 0.667},
        {330, 320, 0.804}, {360, 360, 1}
    };

    private ColorMath() {
    }

    static double hue(double angle) {
        return along(turn(angle), 0, 1) % 360;
    }

    static double angle(double hue) {
        return along(turn(hue), 1, 0) % 360;
    }

    static double wheelValue(double angle) {
        return along(turn(angle), 0, 2);
    }

    static double turn(double degrees) {
        var turned = degrees % 360;
        return turned < 0 ? turned + 360 : turned;
    }

    private static double along(double at, int from, int to) {
        var i = 1;
        while (i < WHEEL.length - 1 && at > WHEEL[i][from]) {
            i++;
        }
        var before = WHEEL[i - 1];
        var after = WHEEL[i];
        return before[to] + (at - before[from]) / (after[from] - before[from]) * (after[to] - before[to]);
    }

    static int rgb(Hsv color) {
        var sector = turn(color.hue()) / 60;
        var chroma = color.value() * color.saturation();
        var second = chroma * (1 - Math.abs(sector % 2 - 1));
        var floor = color.value() - chroma;
        var parts = switch ((int) sector) {
            case 0 -> new double[] {chroma, second, 0};
            case 1 -> new double[] {second, chroma, 0};
            case 2 -> new double[] {0, chroma, second};
            case 3 -> new double[] {0, second, chroma};
            case 4 -> new double[] {second, 0, chroma};
            default -> new double[] {chroma, 0, second};
        };
        return join(parts[0] + floor, parts[1] + floor, parts[2] + floor);
    }

    static Hsv hsv(int rgb) {
        var red = (rgb >> 16 & 0xff) / 255.0;
        var green = (rgb >> 8 & 0xff) / 255.0;
        var blue = (rgb & 0xff) / 255.0;
        var high = Math.max(red, Math.max(green, blue));
        var range = high - Math.min(red, Math.min(green, blue));
        var hue = 0.0;
        if (range > 0) {
            hue = high == red ? (green - blue) / range
                    : high == green ? (blue - red) / range + 2
                    : (red - green) / range + 4;
        }
        return new Hsv(turn(hue * 60), high == 0 ? 0 : range / high, high);
    }

    static double[] hsl(int rgb) {
        var color = hsv(rgb);
        var light = color.value() * (1 - color.saturation() / 2);
        var saturation = light == 0 || light == 1 ? 0 : (color.value() - light) / Math.min(light, 1 - light);
        return new double[] {color.hue(), saturation, light};
    }

    static int fromHsl(double hue, double saturation, double light) {
        var value = light + saturation * Math.min(light, 1 - light);
        return rgb(new Hsv(hue, value == 0 ? 0 : 2 * (1 - light / value), value));
    }

    static double[] cmyk(int rgb) {
        var value = hsv(rgb).value();
        if (value == 0) {
            return new double[] {0, 0, 0, 1};
        }
        return new double[] {
            1 - (rgb >> 16 & 0xff) / 255.0 / value,
            1 - (rgb >> 8 & 0xff) / 255.0 / value,
            1 - (rgb & 0xff) / 255.0 / value,
            1 - value
        };
    }

    static int fromCmyk(double cyan, double magenta, double yellow, double black) {
        return join((1 - cyan) * (1 - black), (1 - magenta) * (1 - black), (1 - yellow) * (1 - black));
    }

    static int join(double red, double green, double blue) {
        return channel(red) << 16 | channel(green) << 8 | channel(blue);
    }

    private static int channel(double part) {
        return (int) Math.round(clamp(part) * 255);
    }

    static double clamp(double part) {
        return Math.max(0, Math.min(1, part));
    }

    static String hex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xffffff);
    }

    static OptionalInt parse(String written) {
        if (written == null) {
            return OptionalInt.empty();
        }
        var digits = written.strip().replaceFirst("^#", "");
        if (digits.matches("[0-9a-fA-F]{3}")) {
            digits = digits.replaceAll("(.)", "$1$1");
        }
        return digits.matches("[0-9a-fA-F]{6}")
                ? OptionalInt.of(Integer.parseInt(digits, 16))
                : OptionalInt.empty();
    }

    /** Whether dark text reads better than white on this color. */
    static boolean light(int rgb) {
        return 0.299 * (rgb >> 16 & 0xff) + 0.587 * (rgb >> 8 & 0xff) + 0.114 * (rgb & 0xff) > 150;
    }
}
