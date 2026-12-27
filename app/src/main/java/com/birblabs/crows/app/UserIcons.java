package com.birblabs.crows.app;

import com.birblabs.crows.modpack.ModrinthException;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.parser.resources.ResourcePolicy;
import com.github.weisj.jsvg.view.ViewBox;
import com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;

/** The pictures the user brought in, kept as small PNG files to be used again. */
public final class UserIcons {
    private static final long MOST_BYTES = 2 * 1024 * 1024;
    private static final int MOST_PIXELS = 4096;
    private static final int SIDE = 128;
    private static final Pattern KEY = Pattern.compile("user\\.([0-9a-f-]{36}\\.png)");

    private final Path folder;

    public UserIcons(Path folder) {
        this.folder = folder;
    }

    /** Keeps nothing, for where there is nowhere to write. */
    public static UserIcons none() {
        return new UserIcons(null);
    }

    public String add(Path file) {
        try {
            if (Files.size(file) > MOST_BYTES) {
                throw new ModrinthException("icon_file");
            }
            var bytes = Files.readAllBytes(file);
            var picture = svg(bytes) ? drawn(bytes) : read(bytes);
            if (folder == null) {
                throw new ModrinthException("icon_file");
            }
            var name = UUID.randomUUID() + ".png";
            Files.createDirectories(folder);
            ImageIO.write(picture, "png", folder.resolve(name).toFile());
            Files.writeString(named(folder.resolve(name)), title(file));
            return "user." + name;
        } catch (IOException | RuntimeException e) {
            if (e instanceof ModrinthException refused) {
                throw refused;
            }
            throw new ModrinthException("icon_file", e);
        }
    }

    public void remove(String key) {
        file(key).ifPresent(found -> {
            try {
                Files.delete(found);
                Files.deleteIfExists(named(found));
            } catch (IOException e) {
                throw new ModrinthException("disk_error", e);
            }
        });
    }

    /** What the file was called when it was brought in. */
    public String name(String key) {
        return file(key).map(found -> {
            try {
                return Files.isRegularFile(named(found)) ? Files.readString(named(found)) : "";
            } catch (IOException e) {
                return "";
            }
        }).orElse("");
    }

    public Optional<Path> file(String key) {
        var match = KEY.matcher(key);
        return folder != null && match.matches()
                ? Optional.of(folder.resolve(match.group(1))).filter(Files::isRegularFile)
                : Optional.empty();
    }

    /** Oldest first. */
    public List<String> keys() {
        if (folder == null || !Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            var found = new ArrayList<>(files.filter(Files::isRegularFile).toList());
            found.sort((first, second) -> {
                var order = Long.compare(first.toFile().lastModified(), second.toFile().lastModified());
                return order != 0 ? order : first.compareTo(second);
            });
            return found.stream()
                    .map(file -> "user." + file.getFileName())
                    .filter(key -> KEY.matcher(key).matches())
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path named(Path picture) {
        return picture.resolveSibling(picture.getFileName().toString().replace(".png", ".name"));
    }

    private static String title(Path file) {
        var name = file.getFileName().toString();
        var dot = name.lastIndexOf('.');
        var stem = (dot > 0 ? name.substring(0, dot) : name).replaceAll("\\p{Cntrl}", "").strip();
        return stem.length() > 60 ? stem.substring(0, 60) : stem;
    }

    static boolean svg(byte[] bytes) {
        var start = new String(bytes, 0, Math.min(bytes.length, 4096), StandardCharsets.UTF_8)
                .replace("\uFEFF", "")
                .strip();
        return start.startsWith("<") && start.contains("<svg");
    }

    static BufferedImage drawn(byte[] bytes) throws IOException {
        var context = LoaderContext.builder().externalResourcePolicy(ResourcePolicy.DENY_EXTERNAL).build();
        var document = new SVGLoader().load(new ByteArrayInputStream(bytes), null, context);
        if (document == null) {
            throw new ModrinthException("icon_file");
        }
        var size = document.size();
        var scale = SIDE / Math.max(size.width, size.height);
        var picture = new BufferedImage(Math.max(1, Math.round(size.width * scale)),
                Math.max(1, Math.round(size.height * scale)), BufferedImage.TYPE_INT_ARGB);
        var graphics = picture.createGraphics();
        document.render(null, graphics, new ViewBox(0, 0, picture.getWidth(), picture.getHeight()));
        graphics.dispose();
        return picture;
    }

    private static BufferedImage read(byte[] bytes) throws IOException {
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var reader = reader(bytes, input);
            try {
                reader.setInput(input);
                // Checked before decoding, as a small file may claim a huge picture.
                if (reader.getWidth(0) > MOST_PIXELS || reader.getHeight(0) > MOST_PIXELS) {
                    throw new ModrinthException("icon_file");
                }
                return shrunk(reader.read(0));
            } finally {
                reader.dispose();
            }
        }
    }

    // Asked for by name, since the merged jar keeps only one list of image readers.
    private static ImageReader reader(byte[] bytes, Object input) throws IOException {
        if (bytes.length > 12 && new String(bytes, 8, 4, StandardCharsets.US_ASCII).equals("WEBP")) {
            return new WebPImageReaderSpi().createReaderInstance(null);
        }
        var readers = ImageIO.getImageReaders(input);
        if (!readers.hasNext()) {
            throw new ModrinthException("icon_file");
        }
        return readers.next();
    }

    private static BufferedImage shrunk(BufferedImage source) {
        var scale = Math.min(1.0, (double) SIDE / Math.max(source.getWidth(), source.getHeight()));
        var picture = new BufferedImage((int) Math.max(1, Math.round(source.getWidth() * scale)),
                (int) Math.max(1, Math.round(source.getHeight() * scale)), BufferedImage.TYPE_INT_ARGB);
        var graphics = picture.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.drawImage(source, 0, 0, picture.getWidth(), picture.getHeight(), null);
        graphics.dispose();
        return picture;
    }
}
