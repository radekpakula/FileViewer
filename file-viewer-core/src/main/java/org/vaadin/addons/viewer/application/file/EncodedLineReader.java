package org.vaadin.addons.viewer.application.file;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.Objects;

/** Decodes byte-delimited lines while retaining logical file offsets. */
public final class EncodedLineReader {
    private static final int BUFFER_SIZE = 64 * 1024;
    private final byte[] buffer = new byte[BUFFER_SIZE];
    private int cursor;
    private int available;
    private long position = -1;
    private final long endPosition;
    private final RandomAccessFile file;
    private final Charset charset;

    public EncodedLineReader(RandomAccessFile file, Charset charset) {
        this(file, charset, Long.MAX_VALUE);
    }

    public EncodedLineReader(RandomAccessFile file, Charset charset, long endPosition) {
        this.file = Objects.requireNonNull(file);
        this.endPosition = endPosition;
        this.charset = Objects.requireNonNull(charset);
        validateCharset(charset);
    }

    public static void validateCharset(Charset charset) {
        if (!Arrays.equals("\n".getBytes(charset), new byte[]{'\n'})
                || !Arrays.equals("\r".getBytes(charset), new byte[]{'\r'})) {
            throw new IllegalArgumentException("Charset must encode CR and LF as single ASCII bytes: " + charset);
        }
    }

    public long getPosition() throws IOException {
        return position < 0 ? file.getFilePointer() : position;
    }

    /** Repositions the logical reader and invalidates buffered data. */
    public void seek(long offset) throws IOException {
        file.seek(offset);
        position = offset;
        cursor = 0;
        available = 0;
    }

    private int readByte() throws IOException {
        if (position >= endPosition) {
            return -1;
        }
        if (cursor >= available) {
            available = file.read(buffer, 0, (int) Math.min(buffer.length, endPosition - position));
            cursor = 0;
            if (available < 0) {
                return -1;
            }
        }
        position++;
        return buffer[cursor++] & 0xff;
    }

    public String readLine() throws IOException {
        if (position < 0) {
            position = file.getFilePointer();
        }
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int value;
        while ((value = readByte()) != -1) {
            if (value == '\n') {
                return decodeLine(line);
            }
            if (value == '\r') {
                int next = readByte();
                if (next != '\n' && next != -1) {
                    cursor--;
                    position--;
                }
                return decodeLine(line);
            }
            line.write(value);
        }
        return line.size() == 0 ? null : decodeLine(line);
    }

    private String decodeLine(ByteArrayOutputStream line) {
        return new String(line.toByteArray(), charset);
    }
}
