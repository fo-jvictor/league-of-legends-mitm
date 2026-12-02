package org.example.ui;

import java.nio.charset.StandardCharsets;

/**
 * Schema-less Protocol Buffers decoder. Without the {@code .proto} it can't give field <i>names</i>,
 * but it reveals the structure: field number, wire type and value, recursing into nested messages.
 * That's enough to inspect Riot's loadouts/telemetry protobuf bodies.
 *
 * <p>{@link #decode(byte[])} returns an indented tree, or throws if the bytes aren't a valid message
 * (so the caller can fall back to a hex dump).
 */
final class ProtobufDecoder {

    private static final int MAX_DEPTH = 100;

    private final byte[] data;
    private int pos;

    private ProtobufDecoder(byte[] data) {
        this.data = data;
    }

    /** Decodes a full protobuf message to a readable tree, or throws if it isn't valid protobuf. */
    static String decode(byte[] data) {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("empty");
        }
        StringBuilder sb = new StringBuilder();
        ProtobufDecoder decoder = new ProtobufDecoder(data);
        decoder.parseMessage(0, data.length, 0, sb);
        return sb.toString();
    }

    /** True if {@code bytes} parse cleanly as a protobuf message with at least one field. */
    private static boolean isValidMessage(byte[] bytes) {
        if (bytes.length == 0) {
            return false;
        }
        try {
            ProtobufDecoder decoder = new ProtobufDecoder(bytes);
            int fields = decoder.parseMessage(0, bytes.length, MAX_DEPTH - 1, null);
            return fields > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Parses a message spanning {@code [start, end)}. When {@code sb} is non-null, appends a rendered
     * tree. Returns the number of top-level fields read. Throws on malformed input.
     */
    private int parseMessage(int start, int end, int depth, StringBuilder sb) {
        if (depth > MAX_DEPTH) {
            throw new IllegalStateException("too deep");
        }
        this.pos = start;
        int fields = 0;
        while (pos < end) {
            long tag = readVarint(end);
            int fieldNumber = (int) (tag >>> 3);
            int wireType = (int) (tag & 0x7);
            if (fieldNumber == 0) {
                throw new IllegalStateException("field 0");
            }
            fields++;
            switch (wireType) {
                case 0 -> { // varint
                    long value = readVarint(end);
                    line(sb, depth, "field " + fieldNumber + " (varint): " + value);
                }
                case 1 -> { // 64-bit
                    long value = readFixed(end, 8);
                    line(sb, depth, "field " + fieldNumber + " (64-bit): 0x" + Long.toHexString(value)
                            + " (" + value + " / double " + Double.longBitsToDouble(value) + ")");
                }
                case 2 -> { // length-delimited
                    int len = (int) readVarint(end);
                    if (len < 0 || pos + len > end) {
                        throw new IllegalStateException("bad length");
                    }
                    int childStart = pos;
                    int childEnd = pos + len;
                    byte[] slice = java.util.Arrays.copyOfRange(data, childStart, childEnd);
                    renderLengthDelimited(fieldNumber, slice, depth, sb);
                    this.pos = childEnd; // renderLengthDelimited may recurse and move pos
                }
                case 5 -> { // 32-bit
                    long value = readFixed(end, 4);
                    int asInt = (int) value;
                    line(sb, depth, "field " + fieldNumber + " (32-bit): 0x" + Integer.toHexString(asInt)
                            + " (" + asInt + " / float " + Float.intBitsToFloat(asInt) + ")");
                }
                default -> throw new IllegalStateException("wire type " + wireType);
            }
        }
        if (pos != end) {
            throw new IllegalStateException("trailing bytes");
        }
        return fields;
    }

    private void renderLengthDelimited(int fieldNumber, byte[] slice, int depth, StringBuilder sb) {
        if (slice.length > 0 && isValidMessage(slice)) {
            line(sb, depth, "field " + fieldNumber + " (message, " + slice.length + " bytes):");
            if (sb != null) {
                new ProtobufDecoder(slice).parseMessage(0, slice.length, depth + 1, sb);
            }
            return;
        }
        String text = asPrintableString(slice);
        if (text != null) {
            line(sb, depth, "field " + fieldNumber + " (string): \"" + text + "\"");
        } else {
            line(sb, depth, "field " + fieldNumber + " (bytes, " + slice.length + "): " + hexPreview(slice));
        }
    }

    // ---------------------------------------------------------------- primitives

    private long readVarint(int end) {
        long result = 0;
        int shift = 0;
        while (true) {
            if (pos >= end || shift >= 64) {
                throw new IllegalStateException("bad varint");
            }
            byte b = data[pos++];
            result |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return result;
            }
            shift += 7;
        }
    }

    private long readFixed(int end, int bytes) {
        if (pos + bytes > end) {
            throw new IllegalStateException("bad fixed");
        }
        long value = 0;
        for (int i = 0; i < bytes; i++) {
            value |= (long) (data[pos++] & 0xFF) << (8 * i);
        }
        return value;
    }

    private static void line(StringBuilder sb, int depth, String text) {
        if (sb == null) {
            return;
        }
        sb.append("  ".repeat(depth)).append(text).append('\n');
    }

    /** Returns the slice as a string if it is valid, mostly-printable UTF-8; otherwise null. */
    private static String asPrintableString(byte[] bytes) {
        if (bytes.length == 0) {
            return "";
        }
        String s = new String(bytes, StandardCharsets.UTF_8);
        if (s.indexOf('�') >= 0) {
            return null; // had invalid UTF-8 sequences
        }
        int control = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 && c != '\t' && c != '\n' && c != '\r') {
                control++;
            }
        }
        if (control > 0) {
            return null;
        }
        return s.length() > 300 ? s.substring(0, 300) + "…(" + s.length() + " chars)" : s;
    }

    private static String hexPreview(byte[] bytes) {
        int n = Math.min(bytes.length, 32);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(String.format("%02x", bytes[i] & 0xFF));
            if (i < n - 1) {
                sb.append(' ');
            }
        }
        if (bytes.length > n) {
            sb.append(" …");
        }
        return sb.toString();
    }
}
