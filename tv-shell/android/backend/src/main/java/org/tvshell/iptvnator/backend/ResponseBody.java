package org.tvshell.iptvnator.backend;

import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A served body of known length, read in place: each call to {@link #openStream()} starts over. */
interface ResponseBody {

    long length();

    InputStream openStream();

    static ResponseBody of(byte[] bytes) {
        return Utf8Sink.of(bytes);
    }

    static ResponseBody utf8(String text) {
        return of(text.getBytes(StandardCharsets.UTF_8));
    }

    /** The parts one after another, none of them copied. */
    static ResponseBody concat(ResponseBody... parts) {
        long total = 0;
        for (ResponseBody part : parts) total += part.length();
        long length = total;
        return new ResponseBody() {
            @Override
            public long length() {
                return length;
            }

            @Override
            public InputStream openStream() {
                List<InputStream> streams = new ArrayList<InputStream>(parts.length);
                for (ResponseBody part : parts) streams.add(part.openStream());
                return new SequenceInputStream(Collections.enumeration(streams));
            }
        };
    }

    /** The bytes as one array: a copy, for small bodies and tests. */
    static byte[] toByteArray(ResponseBody body) {
        long length = body.length();
        if (length > Integer.MAX_VALUE) throw new IllegalStateException("body too large for one array");
        byte[] out = new byte[(int) length];
        try (InputStream in = body.openStream()) {
            int pos = 0;
            int read;
            while (pos < out.length && (read = in.read(out, pos, out.length - pos)) != -1) pos += read;
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
