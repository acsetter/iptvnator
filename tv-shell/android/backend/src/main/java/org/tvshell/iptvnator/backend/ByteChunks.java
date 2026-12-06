package org.tvshell.iptvnator.backend;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A provider body kept as it arrived, in chunks of {@link #CHUNK} bytes: appending never copies
 * what is held (only the first chunk grows, while small), any byte is found by index, and a range
 * is served in place. {@link #latin1} reads a range as one char per byte, enough to validate UTF-8
 * JSON without decoding it: every byte of a multi-byte sequence is 0x80 or above, so none of them
 * can be a quote, a backslash or a control character.
 */
final class ByteChunks {

    static final int CHUNK = Utf8Sink.MAX_CHUNK;
    private static final int FIRST = 16 * 1024;

    private final List<byte[]> chunks = new ArrayList<byte[]>();
    private long length;

    long length() {
        return length;
    }

    void write(byte[] source, int offset, int count) {
        while (count > 0) {
            int index = (int) (length / CHUNK);
            int at = (int) (length % CHUNK);
            byte[] chunk = writable(index, at + Math.min(count, CHUNK - at));
            int n = Math.min(count, chunk.length - at);
            System.arraycopy(source, offset, chunk, at, n);
            offset += n;
            count -= n;
            length += n;
        }
    }

    private byte[] writable(int index, int needed) {
        if (index > 0) {
            if (index == chunks.size()) chunks.add(new byte[CHUNK]);
            return chunks.get(index);
        }
        byte[] first = chunks.isEmpty() ? null : chunks.get(0);
        if (first != null && first.length >= needed) return first;
        int size = Math.min(CHUNK, Math.max(needed, first == null ? FIRST : first.length * 2));
        byte[] grown = new byte[size];
        if (first == null) {
            chunks.add(grown);
        } else {
            System.arraycopy(first, 0, grown, 0, (int) length);
            chunks.set(0, grown);
        }
        return grown;
    }

    byte byteAt(long index) {
        return chunks.get((int) (index / CHUNK))[(int) (index % CHUNK)];
    }

    /** The bytes as one array: a copy, for bodies small enough to decode. */
    byte[] toByteArray() {
        return ResponseBody.toByteArray(range(0, length));
    }

    String decode(Charset charset) {
        return new String(toByteArray(), charset);
    }

    /** Bytes {@code [start, end)} served in place. */
    ResponseBody range(long start, long end) {
        if (start < 0 || end > length || start > end) throw new IndexOutOfBoundsException(start + ".." + end);
        return new ResponseBody() {
            @Override
            public long length() {
                return end - start;
            }

            @Override
            public InputStream openStream() {
                List<InputStream> parts = new ArrayList<InputStream>();
                for (long pos = start; pos < end; ) {
                    int at = (int) (pos % CHUNK);
                    int n = (int) Math.min(end - pos, CHUNK - at);
                    parts.add(new ByteArrayInputStream(chunks.get((int) (pos / CHUNK)), at, n));
                    pos += n;
                }
                return new SequenceInputStream(Collections.enumeration(parts));
            }
        };
    }

    /** Bytes {@code [start, end)} as text, one char per byte (ISO-8859-1), not copied. */
    CharSequence latin1(int start, int end) {
        if (start < 0 || end > length || start > end) throw new IndexOutOfBoundsException(start + ".." + end);
        return new CharSequence() {
            @Override
            public int length() {
                return end - start;
            }

            @Override
            public char charAt(int index) {
                if (index < 0 || index >= end - start) throw new IndexOutOfBoundsException(String.valueOf(index));
                return (char) (byteAt(start + (long) index) & 0xff);
            }

            @Override
            public CharSequence subSequence(int from, int to) {
                if (from < 0 || to > end - start || from > to) throw new IndexOutOfBoundsException(from + ".." + to);
                return latin1(start + from, start + to);
            }

            @Override
            public String toString() {
                return new String(ResponseBody.toByteArray(range(start, end)), StandardCharsets.ISO_8859_1);
            }
        };
    }
}
