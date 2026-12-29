package dev.tork.dominion;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/**
 * A large town can exceed the old writeUtf limit even after hiding inventories and block lists.
 * Bound both the packet and the inflated JSON before handing it to the client.
 */
final class SnapshotBytes {
    static final int WIRE_LIMIT = 1_000_000;
    static final int DECODE_LIMIT = 4 * 1024 * 1024;

    private SnapshotBytes() {}

    static byte[] encode(String json) {
        byte[] raw = json.getBytes(StandardCharsets.UTF_8);
        if (raw.length > DECODE_LIMIT)
            throw new IllegalArgumentException("Invalid snapshot length");
        if (raw.length < 2048) return raw;
        try {
            var output = new ByteArrayOutputStream();
            try (var zip =
                    new GZIPOutputStream(output) {
                        {
                            def.setLevel(Deflater.BEST_SPEED);
                        }
                    }) {
                zip.write(raw);
            }
            if (output.size() > WIRE_LIMIT)
                throw new IllegalArgumentException("Town snapshot exceeds payload limit");
            return output.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String decode(byte[] payload) {
        if (payload.length == 0 || payload.length > WIRE_LIMIT)
            throw new IllegalArgumentException("Invalid snapshot length");
        if (payload[0] == '{') return new String(payload, StandardCharsets.UTF_8);
        try (var in = new GZIPInputStream(new ByteArrayInputStream(payload))) {
            byte[] raw = in.readNBytes(DECODE_LIMIT + 1);
            if (raw.length > DECODE_LIMIT)
                throw new IllegalArgumentException("Oversized town snapshot");
            return new String(raw, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid town snapshot", e);
        }
    }
}
