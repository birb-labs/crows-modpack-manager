package com.birblabs.crows.app.view;

import java.util.Locale;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;

/** Line drawings on a 24 unit grid; the two brand marks are filled and keep their own grid. */
enum Icon {
    HOME("M3 11l9-8 9 8M5 9v11h5v-6h4v6h5V9"),
    BOX("M21 8l-9-5-9 5v8l9 5 9-5zM3 8l9 5 9-5M12 13v8"),
    USERS("M5.5 8a3.5 3.5 0 1 0 7.0 0a3.5 3.5 0 1 0 -7.0 0zM2.5 20c.5-4 3-6 6.5-6s6 2 6.5 6M16 5a3.5 3.5 0 010 7M18 14c2.3.6 3.4 2.6 3.7 6"),
    SHIELD("M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"),
    GEAR("M8.5 12a3.5 3.5 0 1 0 7.0 0a3.5 3.5 0 1 0 -7.0 0zM12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M19 5l-2 2M7 17l-2 2"),
    MENU("M4 6h16M4 12h16M4 18h16"),
    CHEVRON_RIGHT("M7 4l10 8-10 8"),
    CHEVRON_LEFT("M17 4L7 12l10 8"),
    CHEVRONS_LEFT("M12 5l-7 7 7 7M19 5l-7 7 7 7"),
    CHEVRONS_RIGHT("M5 5l7 7-7 7M12 5l7 7-7 7"),
    GROUP("M4 5h16M8 10h12M8 15h12M4 20h16M4 10v5"),
    FOLDER_PLUS("M3 6h6l2 2h10v11H3zM12 11v5M9.5 13.5h5"),
    TAG("M3 4h8l10 10-7 7L4 11zM8 9h.5"),
    UNTAG("M3 4h8l10 10-7 7L4 11zM8 9h.5M10 14h6"),
    COLLECT("M6 3h12v18l-6-4-6 4zM12 7v6M9 10h6"),
    CHEVRON_UP("M4 17l8-10 8 10"),
    CHEVRON_DOWN("M4 7l8 10 8-10"),
    BACK("M19 12H5M11 6l-6 6 6 6"),
    REFRESH("M20 11a8 8 0 00-14-4L4 9M4 4v5h5M4 13a8 8 0 0014 4l2-2M20 20v-5h-5"),
    UNDO("M9 7L4 12l5 5M4 12h10a6 6 0 016 6"),
    SEARCH("M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0zM20 20l-4-4"),
    FILTER("M3 5h18l-7 8v6l-4-2v-4z"),
    COLUMNS("M4 4h16v16H4zM10 4v16M15 4v16"),
    PAGE("M6 3h9l4 4v14H6zM14 3v5h5M9 12h7M9 16h7"),
    SWAP("M4 8h14l-4-4M20 16H6l4 4"),
    UP("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM12 16V8M8 12l4-4 4 4"),
    LOCK("M6 11h12v9H6zM8 11V8a4 4 0 018 0v3"),
    UNLOCK("M6 11h12v9H6zM8 11V8a4 4 0 017.5-2"),
    TRASH("M4 7h16M9 7V4h6v3M7 7l1 13h8l1-13"),
    WARN("M12 4l9 16H3zM12 10v4M12 17v.5"),
    DOWN("M12 4v11M7 11l5 5 5-5M5 20h14"),
    CHECK("M5 12l5 5 9-10"),
    X("M6 6l12 12M18 6L6 18"),
    EYE("M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12zM9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z"),
    USER_PLUS("M5.5 8a3.5 3.5 0 1 0 7.0 0a3.5 3.5 0 1 0 -7.0 0zM2.5 20c.5-4 3-6 6.5-6s6 2 6.5 6M19 8v6M16 11h6"),
    USER_MINUS("M5.5 8a3.5 3.5 0 1 0 7.0 0a3.5 3.5 0 1 0 -7.0 0zM2.5 20c.5-4 3-6 6.5-6s6 2 6.5 6M16 11h6"),
    PENCIL("M4 20l1-4L16 5l3 3L8 19zM14 7l3 3"),
    GLOBE("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18"),
    SUN("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0zM12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M19 5l-2 2M7 17l-2 2"),
    MOON("M20 14A8 8 0 0110 4a8 8 0 1010 10z"),
    MONITOR("M3 4h18v12H3zM8 20h8M12 16v4"),
    LINK("M10 14l4-4M9 8l2-2a4 4 0 016 6l-2 2M15 16l-2 2a4 4 0 01-6-6l2-2"),
    KEY("M4 15a4 4 0 1 0 8 0a4 4 0 1 0 -8 0zM11 12l8-8M16 7l3 3"),
    BAN("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM6 6l12 12"),
    ROLE("M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6zM9.5 10a2.5 2.5 0 1 0 5.0 0a2.5 2.5 0 1 0 -5.0 0zM8.5 16c1-3 6-3 7 0"),
    PLUS("M12 5v14M5 12h14"),
    SLIDERS("M4 7h8M16 7h4M14 4v6M4 17h4M12 17h8M10 14v6"),
    NOTE("M5 4h14v11l-5 5H5zM14 20v-5h5M8 9h8M8 12h5"),
    PULSE("M3 12h4l3-8 4 16 3-8h4"),
    CLOCK("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM12 7v5l3.5 2"),
    STAR("M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1-5.4-2.9-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z"),
    COPY("M9 9h11v11H9zM5 15H4V4h11v1"),
    SIGN_OUT("M10 4H5v16h5M14 8l4 4-4 4M18 12H9"),
    SIGN_IN("M14 4h5v16h-5M10 8l4 4-4 4M14 12H4"),
    FOLDER("M3 6h6l2 2h10v11H3z"),
    BOOK("M4 5c3-1 6-1 8 1 2-2 5-2 8-1v13c-3-1-6-1-8 1-2-2-5-2-8-1zM12 6v13"),
    SWORD("M20 4v4l-9 9-4-4 9-9zM6 14l4 4M7 17l-3 3"),
    WAND("M4 20L15 9M15 3v3M19 9h3M18 6l2-2M19 13l2 1"),
    LEAF("M5 19c0-9 5-14 15-14 0 10-5 15-14 14M5 19c3-5 6-8 10-10"),
    BOLT("M13 3L5 14h6l-1 7 8-11h-6z"),
    FOOD("M12 8c-2-2-7-2-7 4 0 5 3 9 5 9 1 0 1-1 2-1s1 1 2 1c2 0 5-4 5-9 0-6-5-6-7-4zM12 8c0-3 1-4 3-5"),
    MAP("M3 6l6-2 6 2 6-2v14l-6 2-6-2-6 2zM9 4v14M15 6v14"),
    CHEST("M3 10c0-4 3-5 9-5s9 1 9 5v9H3zM3 11h18M10 11v3h4v-3"),
    PAW("M7 18c0-3 2-5 5-5s5 2 5 5c0 2-2 2-5 2s-5 0-5-2zM4 11a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0zM8 7a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0zM13 7a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0zM17 11a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z"),
    BRICK("M3 6h18v12H3zM3 12h18M9 6v6M15 12v6"),
    WRENCH("M15 4a5 5 0 00-5 7l-7 7 3 3 7-7a5 5 0 007-5l-3 3-4-1-1-4z"),
    CART("M5 16h14l1-6-3-4H7l-3 4zM4 10h16M6.5 19a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0zM14.5 19a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z"),
    SPARKLE("M12 3l2 7 7 2-7 2-2 7-2-7-7-2 7-2z"),
    GAUGE("M4 17a8 8 0 1 1 16 0M12 17l4-5M4 17h16"),
    CHAT("M4 5h16v11H9l-5 4z"),
    MODRINTH(512, "m446.1 348.5 42.1 14.6C447.7 451 358.8 512 255.7 512c-85.4 0-161.1-41.9-207.6-106.3-7.7-9.9-16.7-24-22.5-37.5C11.5 339.4 2.7 307.6.3 274h44.5c2.1 25.2 8.7 49.1 18.9 71l37.5-22.5c-8.8-20.3-13.7-42.8-13.7-66.3 0-92.5 75.1-167.6 167.6-167.6 2.3 0 4.6 0 6.8.1l-7 44.1c-68 .1-123.3 55.3-123.3 123.4 0 15.2 2.8 29.8 7.8 43.3l49.1-29.5-14.9-39.4 46.6-47.9 58.9-12.7 17.1 21-27.2 27.5-23.7 7.5-16.9 17.4 8.3 23.1 16.8 17.9 23.7-6.3 16.9-18.5 36.9-11.7 11 24.7-38 46.6-63.7 20.2-28.6-31.8-49.7 29.8c22.6 25.9 55.9 42.4 93 42.4 3.5 0 6.9-.1 10.3-.4l12.3 43.1c-7.5 1-15 1.5-22.6 1.5-53.2 0-100.7-24.9-131.4-63.6l-37.5 22.5c38.6 51.5 100.2 84.9 169.5 84.9 83.8-.1 156.2-48.8 190.5-119.3M505.7 201c-2.1-10.5-5.2-21.1-9.3-32.1C460.8 70.4 366.4 0 255.7 0 123.2 0 14.1 100.9 1 230h44.6C58.5 125.4 147.7 44.3 255.7 44.3c90 0 167 56.3 197.6 135.6l-43.4 11.7c-18.9-45.3-57.2-80.5-104.4-95.4l-7 44.3c30.1 11.3 54.6 34.1 68.3 62.9 7 18.7 9.4 29.8 11.3 42 .3 3.5.5 7.1.5 10.6 0 49.2-28.9 91.7-70.5 111.5l12.3 43c60.2-25.4 102.5-85.1 102.5-154.5 0-7.5-.5-14.9-1.5-22.1l43.4-11.7c1.7 10.9 2.7 22.2 2.7 33.6 0 17.2-2.1 34.3-6.2 51l42 14.5c5.5-20.9 8.5-42.9 8.5-65.6-.1-18.6-2.2-37-6.1-54.7"),
    SERVER("M4 4h16v6H4zM4 14h16v6H4zM7 7h2M7 17h2"),
    DEVICES("M3 5h11v11H3zM6 20h6M9 16v4M17 9h4v11h-4z"),
    CURSEFORGE(24, "M18.326 9.2145S23.2261 8.4418 24 6.1882h-7.5066V4.4H0l2.0318 2.3576V9.173s5.1267-.2665 7.1098 1.2372c2.7146 2.516-3.053 5.917-3.053 5.917L5.0995 19.6c1.5465-1.4726 4.494-3.3775 9.8983-3.2857-2.0565.65-4.1245 1.6651-5.7344 3.2857h10.9248l-1.0288-3.2726s-7.918-4.6688-.8336-7.1127z");

    private final int grid;
    private final String path;

    Icon(String path) {
        this(24, path);
    }

    Icon(int grid, String path) {
        this.grid = grid;
        this.path = path;
    }

    Node node(double size) {
        var shape = new SVGPath();
        shape.setContent(path);
        shape.getStyleClass().add("icon");
        if (this == MODRINTH || this == CURSEFORGE) {
            shape.getStyleClass().addAll("brand", name().toLowerCase(Locale.ROOT));
        }
        shape.getTransforms().add(new Scale(size / grid, size / grid, 0, 0));
        var box = new Pane(shape);
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        box.setMouseTransparent(true);
        return box;
    }
}
