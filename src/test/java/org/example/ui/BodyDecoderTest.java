package org.example.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Decoding binary bodies (protobuf / compressed) is what makes those endpoints readable. */
class BodyDecoderTest {

    // protobuf: { field1: varint 150, field2: string "testing", field3: message { field1: varint 1 } }
    private static byte[] sampleProtobuf() {
        return new byte[]{
                0x08, (byte) 0x96, 0x01,                               // field 1, varint 150
                0x12, 0x07, 't', 'e', 's', 't', 'i', 'n', 'g',        // field 2, string "testing"
                0x1a, 0x02, 0x08, 0x01                                 // field 3, message { f1=1 }
        };
    }

    @Test
    void plainTextIsNotBinary() {
        assertFalse(BodyDecoder.isBinary("{\"a\":1}".getBytes(StandardCharsets.UTF_8)));
        assertFalse(BodyDecoder.isBinary("hello world".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void nullByteAndInvalidUtf8AreBinary() {
        assertTrue(BodyDecoder.isBinary(new byte[]{'a', 0x00, 'b'}));
        assertTrue(BodyDecoder.isBinary(new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) 0x80}));
        assertTrue(BodyDecoder.isBinary(sampleProtobuf()));
    }

    @Test
    void decodesProtobufStructure() {
        BodyDecoder.Result result = BodyDecoder.decode(sampleProtobuf());
        assertEquals("protobuf", result.badge());
        String text = result.text();
        assertTrue(text.contains("field 1 (varint): 150"), text);
        assertTrue(text.contains("field 2 (string): \"testing\""), text);
        assertTrue(text.contains("field 3 (message"), text);
        assertTrue(text.contains("field 1 (varint): 1"), text); // nested, indented
    }

    @Test
    void decodesGzipToJson() throws Exception {
        byte[] gz = gzip("{\"hello\":\"world\"}".getBytes(StandardCharsets.UTF_8));
        assertTrue(BodyDecoder.isBinary(gz));
        BodyDecoder.Result result = BodyDecoder.decode(gz);
        assertTrue(result.badge().startsWith("gzip"), result.badge());
        assertTrue(result.badge().contains("JSON"), result.badge());
        assertTrue(result.text().contains("hello"), result.text());
    }

    @Test
    void unknownBinaryFallsBackToHex() {
        // 0xFF-only bytes are not valid protobuf and not compressed → hex dump.
        byte[] junk = {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xC0};
        BodyDecoder.Result result = BodyDecoder.decode(junk);
        assertEquals("binary", result.badge());
        assertTrue(result.text().contains("ff ff ff"), result.text());
    }

    @Test
    void hexDumpIsCapped() {
        byte[] big = new byte[100_000];
        String dump = BodyDecoder.hexDump(big, BodyDecoder.HEX_LIMIT);
        assertTrue(dump.contains("truncado"), "should note truncation");
    }

    private static byte[] gzip(byte[] data) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (GZIPOutputStream gos = new GZIPOutputStream(bos)) {
            gos.write(data);
        }
        return bos.toByteArray();
    }
}
