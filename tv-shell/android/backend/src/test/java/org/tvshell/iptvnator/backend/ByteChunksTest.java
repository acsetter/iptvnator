package org.tvshell.iptvnator.backend;

import static org.tvshell.iptvnator.backend.TestMain.assertEquals;
import static org.tvshell.iptvnator.backend.TestMain.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class ByteChunksTest {

    private static byte[] pattern(int size) {
        byte[] bytes = new byte[size];
        for (int i = 0; i < size; i++) bytes[i] = (byte) (i * 31 + 7);
        return bytes;
    }

    public void testWritesAcrossChunksWithoutLosingAByte() throws Exception {
        byte[] data = pattern(ByteChunks.CHUNK * 2 + 12345);
        ByteChunks chunks = new ByteChunks();
        for (int offset = 0, step = 1; offset < data.length; offset += step, step = step * 3 + 1) {
            chunks.write(data, offset, Math.min(step, data.length - offset));
        }
        assertEquals("length", Long.valueOf(data.length), Long.valueOf(chunks.length()));
        assertTrue("whole copy", Arrays.equals(data, chunks.toByteArray()));
        for (long i : new long[] { 0, ByteChunks.CHUNK - 1, ByteChunks.CHUNK, ByteChunks.CHUNK * 2L + 12344 }) {
            assertEquals("byte at " + i, Byte.valueOf(data[(int) i]), Byte.valueOf(chunks.byteAt(i)));
        }
        int from = ByteChunks.CHUNK - 3;
        int to = ByteChunks.CHUNK * 2 + 5;
        ResponseBody range = chunks.range(from, to);
        assertEquals("range length", Long.valueOf(to - from), Long.valueOf(range.length()));
        byte[] expected = Arrays.copyOfRange(data, from, to);
        assertTrue("range across two boundaries", Arrays.equals(expected, LocalMain.readAll(range.openStream())));
        assertTrue("range read again", Arrays.equals(expected, LocalMain.readAll(range.openStream())));
        assertEquals("empty range", Long.valueOf(0), Long.valueOf(LocalMain.readAll(chunks.range(5, 5).openStream()).length));
    }

    public void testLatin1ViewValidatesUtf8JsonInPlace() {
        String[] documents = {
            "{\"name\":\"Café ☃ 🎬\",\"n\":[1,-2.5e3,true,null]}",
            "[\"é\\u00e9\\\"\\\\\"]",
            "{\"a\":\"é\"",
            "[\"tab\tinside\"]",
            "[é]",
        };
        for (String document : documents) {
            byte[] utf8 = document.getBytes(StandardCharsets.UTF_8);
            ByteChunks chunks = new ByteChunks();
            chunks.write(utf8, 0, utf8.length);
            CharSequence view = chunks.latin1(0, utf8.length);
            assertEquals("same verdict as the decoded text: " + document, Boolean.valueOf(Json.validate(document)), Boolean.valueOf(Json.validate(view)));
            assertEquals("view toString", new String(utf8, StandardCharsets.ISO_8859_1), view.toString());
            assertEquals("subSequence", new String(utf8, 1, 2, StandardCharsets.ISO_8859_1), view.subSequence(1, 3).toString());
        }
    }

    public void testRangeAndViewRejectBadBounds() {
        ByteChunks chunks = new ByteChunks();
        chunks.write(new byte[] { 1, 2, 3 }, 0, 3);
        for (int[] bounds : new int[][] { { -1, 2 }, { 2, 1 }, { 0, 4 } }) {
            try {
                chunks.range(bounds[0], bounds[1]);
                throw new TestMain.AssertionFailed("range " + Arrays.toString(bounds));
            } catch (IndexOutOfBoundsException expected) {
                // rejected
            }
            try {
                chunks.latin1(bounds[0], bounds[1]);
                throw new TestMain.AssertionFailed("view " + Arrays.toString(bounds));
            } catch (IndexOutOfBoundsException expected) {
                // rejected
            }
        }
    }
}
