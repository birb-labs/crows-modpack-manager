package com.birblabs.crows.app.view;

import java.util.ArrayList;
import java.util.List;

/**
 * Colors that go together. Angle and dist are places on the wheel; saturation and value are shared by all of them,
 * the value being a share of what the wheel has at each place. Free holds the angles of the mode without rules.
 */
record ColorScheme(Mode mode, double angle, double dist, boolean complemented, List<Double> free, int count,
        double saturation, double value) {
    enum Mode { MONO, ADJACENT, TRIAD, TETRAD, FREE }

    private static final double SHADE = 2.0 / 3;

    static ColorScheme standard() {
        return new ColorScheme(Mode.MONO, 0, 30, false, List.of(), 3, SHADE, SHADE);
    }

    static ColorScheme of(int rgb) {
        return standard().base(rgb);
    }

    List<Double> angles() {
        var made = new ArrayList<Double>();
        switch (mode) {
            case MONO -> made.add(angle);
            case ADJACENT -> made.addAll(List.of(angle, angle + dist, angle - dist));
            case TRIAD -> made.addAll(List.of(angle, angle + 180 - dist, angle + 180 + dist));
            case TETRAD -> made.addAll(List.of(angle, angle + dist, angle + 180, angle + 180 + dist));
            case FREE -> made.addAll(free.subList(0, count));
        }
        if (complemented && (mode == Mode.MONO || mode == Mode.ADJACENT || mode == Mode.TRIAD)) {
            made.add(angle + 180);
        }
        return made.stream().map(ColorMath::turn).toList();
    }

    /** A step below zero is lighter, above zero darker. */
    int color(double at, int step) {
        return ColorMath.rgb(new ColorMath.Hsv(ColorMath.hue(at),
                ColorMath.clamp(saturation * (1 + 0.25 * step)),
                ColorMath.clamp(value * ColorMath.wheelValue(at) * (1 - 0.25 * step))));
    }

    ColorScheme base(int rgb) {
        var color = ColorMath.hsv(rgb);
        // Grey has no place on the wheel, so it keeps the one there is.
        var at = color.saturation() == 0 ? angle : ColorMath.angle(color.hue());
        return turnedTo(at).shade(color.saturation(), color.value() / ColorMath.wheelValue(at));
    }

    ColorScheme shade(double saturation, double value) {
        return new ColorScheme(mode, angle, dist, complemented, free, count, saturation, value);
    }

    ColorScheme turnedTo(double at) {
        var delta = at - angle;
        return new ColorScheme(mode, ColorMath.turn(at), dist, complemented,
                free.stream().map(place -> ColorMath.turn(place + delta)).toList(), count, saturation, value);
    }

    ColorScheme dist(double wanted) {
        return new ColorScheme(mode, angle, Math.max(0, Math.min(90, wanted)), complemented, free, count, saturation,
                value);
    }

    ColorScheme complement(boolean on) {
        return new ColorScheme(mode, angle, dist, on, free, count, saturation, value);
    }

    ColorScheme mode(Mode wanted) {
        var places = free;
        if (wanted == Mode.FREE && mode != Mode.FREE) {
            // Starts from what is shown, filled out to three.
            var made = new ArrayList<>(angles());
            for (var extra : List.of(angle + 150, angle + 210, angle + 180)) {
                if (made.size() < 3) {
                    made.add(ColorMath.turn(extra));
                }
            }
            places = List.copyOf(made.subList(0, 3));
        }
        var at = mode == Mode.FREE && wanted != Mode.FREE ? free.getFirst() : angle;
        return new ColorScheme(wanted, at, dist, complemented, places, count, saturation, value);
    }

    ColorScheme count(int wanted) {
        return new ColorScheme(mode, angle, dist, complemented, free, Math.max(1, Math.min(3, wanted)), saturation,
                value);
    }

    /** Moves the handle at this place in {@link #angles()}; alone only matters in the free mode. */
    ColorScheme drag(int handle, double to, boolean alone) {
        if (mode == Mode.FREE) {
            if (!alone) {
                return turnedTo(angle + to - free.get(handle));
            }
            var moved = new ArrayList<>(free);
            moved.set(handle, ColorMath.turn(to));
            return new ColorScheme(mode, handle == 0 ? ColorMath.turn(to) : angle, dist, complemented,
                    List.copyOf(moved), count, saturation, value);
        }
        if (handle == 0) {
            return turnedTo(to);
        }
        return switch (mode) {
            case ADJACENT -> handle < 3 ? dist(Math.abs(signed(to - angle))) : turnedTo(to - 180);
            case TRIAD -> handle < 3 ? dist(Math.abs(signed(to - angle - 180))) : turnedTo(to - 180);
            case TETRAD -> switch (handle) {
                case 1 -> spread(signed(to - angle));
                case 3 -> spread(signed(to - angle - 180));
                default -> turnedTo(to - 180);
            };
            default -> turnedTo(to - 180);
        };
    }

    // The second pair may sit on either side of the first.
    private ColorScheme spread(double wanted) {
        return new ColorScheme(mode, angle, Math.max(-90, Math.min(90, wanted)), complemented, free, count, saturation,
                value);
    }

    private static double signed(double degrees) {
        var turned = ColorMath.turn(degrees);
        return turned > 180 ? turned - 360 : turned;
    }

    /** The saturation and value at a point of the disc, both of its axes running from -1 to 1. */
    static double[] shadeAt(double darker, double vivid) {
        return new double[] {
            ColorMath.clamp(SHADE * (1 + darker) + vivid / 3),
            ColorMath.clamp(SHADE * (1 - darker) + vivid / 3)
        };
    }

    static double[] discAt(double saturation, double value) {
        return new double[] {(saturation - value) * 0.75, (saturation + value - 2 * SHADE) * 1.5};
    }
}
