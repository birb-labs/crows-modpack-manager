package com.birblabs.crows.account;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

final class Exif {
    private static final int APP1 = 0xffe1;
    private static final int START_OF_SCAN = 0xffda;
    private static final int HEADER = 0x45786966;
    private static final int ORIENTATION = 0x0112;

    private Exif() {}

    static int orientation(Path image) throws IOException {
        try (var input = Files.newInputStream(image)) {
            // Camera data comes before the pixels and each block holds at most 64 KiB.
            return orientation(ByteBuffer.wrap(input.readNBytes(1 << 18)));
        }
    }

    private static int orientation(ByteBuffer jpeg) {
        try {
            if ((jpeg.getShort() & 0xffff) != 0xffd8) {
                return 1;
            }
            while (true) {
                var marker = jpeg.getShort() & 0xffff;
                var length = (jpeg.getShort() & 0xffff) - 2;
                if (marker == START_OF_SCAN) {
                    return 1;
                }
                var block = jpeg.slice(jpeg.position(), length);
                jpeg.position(jpeg.position() + length);
                if (marker == APP1 && block.getInt(0) == HEADER) {
                    return directory(block.slice(6, length - 6));
                }
            }
        } catch (RuntimeException e) {
            return 1;
        }
    }

    private static int directory(ByteBuffer tiff) {
        tiff.order(tiff.get(0) == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        var start = tiff.getInt(4);
        var entries = tiff.getShort(start) & 0xffff;
        for (var i = 0; i < entries; i++) {
            var entry = start + 2 + i * 12;
            if ((tiff.getShort(entry) & 0xffff) == ORIENTATION) {
                return tiff.getShort(entry + 8);
            }
        }
        return 1;
    }
}
