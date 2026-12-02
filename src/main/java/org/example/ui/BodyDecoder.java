package org.example.ui;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * Detects and decodes non-text request/response bodies: compression (gzip / zlib / raw deflate) and
 * Protocol Buffers. Everything else falls back to a hex dump. Used by {@link RequestDetailPanel} so
 * binary bodies (loadouts, telemetry) show something readable instead of mojibake.
 */
final class BodyDecoder {

    /** A decoded view of a binary body: a short {@code badge} for the UI and the rendered {@code text}. */
    record Result(String badge, String text) {
    }

    /** Hex dumps never cover more than this many bytes (keeps the JTextArea responsive). */
    static final int HEX_LIMIT = 32 * 1024;

    private BodyDecoder() {
    }

    /**
     * Heuristic: is this body binary (not plain, human-readable text)? A NUL byte, invalid UTF-8, or
     * a high ratio of control bytes all mean binary.
     */
    static boolean isBinary(byte[] data) {
        if (data == null || data.length == 0) {
            return false;
        }
        int sample = Math.min(data.length, 8192);
        int control = 0;
        for (int i = 0; i < sample; i++) {
            int b = data[i] & 0xFF;
            if (b == 0x00) {
                return true;
            }
            if (b < 0x20 && b != '\t' && b != '\n' && b != '\r') {
                control++;
            }
        }
        // Invalid UTF-8 → binary (U+FFFD appears where bytes don't decode).
        String decoded = new String(data, 0, sample, StandardCharsets.UTF_8);
        if (decoded.indexOf('�') >= 0) {
            return true;
        }
        return control * 100 > sample * 10; // >10% control bytes
    }

    /** Decodes a binary body. Call only when {@link #isBinary} is true. Never throws. */
    static Result decode(byte[] data) {
        // 1) Compression (magic bytes), then recurse on the decompressed content.
        if (data.length >= 2 && (data[0] & 0xFF) == 0x1F && (data[1] & 0xFF) == 0x8B) {
            byte[] out = tryGunzip(data);
            if (out != null) {
                return wrapDecompressed("gzip", out);
            }
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0x78) {
            byte[] out = tryInflate(data, false);
            if (out != null) {
                return wrapDecompressed("zlib", out);
            }
        }

        // 2) Protocol Buffers (schema-less structural decode).
        try {
            return new Result("protobuf", ProtobufDecoder.decode(data));
        } catch (RuntimeException ignored) {
            // not protobuf
        }

        // 3) Last resort: raw deflate (no header) — only accept if it yields non-binary text.
        byte[] raw = tryInflate(data, true);
        if (raw != null && !isBinary(raw)) {
            return wrapDecompressed("deflate", raw);
        }

        // 4) Unknown binary → hex dump.
        return new Result("binary", hexDump(data, HEX_LIMIT));
    }

    private static Result wrapDecompressed(String algo, byte[] out) {
        if (!isBinary(out)) {
            String text = new String(out, StandardCharsets.UTF_8);
            String kind = text.stripLeading().startsWith("{") || text.stripLeading().startsWith("[") ? "JSON" : "texto";
            return new Result(algo + " → " + kind, BodyFormatter.format(text));
        }
        Result inner = decode(out); // could be protobuf inside gzip, etc.
        return new Result(algo + " → " + inner.badge(), inner.text());
    }

    private static byte[] tryGunzip(byte[] data) {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(data))) {
            return in.readAllBytes();
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] tryInflate(byte[] data, boolean nowrap) {
        Inflater inflater = new Inflater(nowrap);
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(data), inflater)) {
            byte[] out = in.readAllBytes();
            return out.length == 0 ? null : out;
        } catch (Exception e) {
            return null;
        } finally {
            inflater.end();
        }
    }

    /** Classic offset | hex | ASCII dump, capped at {@code maxBytes}. */
    static String hexDump(byte[] data, int maxBytes) {
        int limit = Math.min(data.length, maxBytes);
        StringBuilder sb = new StringBuilder(limit * 4);
        for (int off = 0; off < limit; off += 16) {
            sb.append(String.format("%08x  ", off));
            StringBuilder ascii = new StringBuilder(16);
            for (int i = 0; i < 16; i++) {
                if (off + i < limit) {
                    int b = data[off + i] & 0xFF;
                    sb.append(String.format("%02x ", b));
                    ascii.append(b >= 0x20 && b < 0x7F ? (char) b : '.');
                } else {
                    sb.append("   ");
                }
                if (i == 7) {
                    sb.append(' ');
                }
            }
            sb.append(" |").append(ascii).append("|\n");
        }
        if (data.length > limit) {
            sb.append("… hex truncado: ").append(Theme.formatSize(data.length - limit)).append(" restantes.\n");
        }
        return sb.toString();
    }
}
