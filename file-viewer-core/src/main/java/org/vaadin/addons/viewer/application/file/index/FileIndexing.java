package org.vaadin.addons.viewer.application.file.index;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.vaadin.addons.viewer.application.exception.ViewerException;

import java.io.IOException;
import java.io.RandomAccessFile;

/** Builds a sparse byte-offset index using bounded, buffered reads. */
public final class FileIndexing {
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final Logger LOG = LoggerFactory.getLogger(FileIndexing.class);

    private FileIndexing() {}

    public static FileIndex indexFile(FileIndex fileIndex) {
        long start = System.currentTimeMillis();
        long position = fileIndex.getIndexedSize();
        long to = fileIndex.getPath().toFile().length();

        try (RandomAccessFile raf = new RandomAccessFile(fileIndex.getPath().toFile(), "r")) {
            if (position > to) {
                throw new ViewerException("File was truncated; create a new index before indexing it again");
            }
            raf.seek(position);
            byte[] buffer = new byte[BUFFER_SIZE];
            boolean pendingCr = false;
            while (position < to) {
                int count = raf.read(buffer, 0, (int) Math.min(buffer.length, to - position));
                if (count < 0) {
                    break;
                }
                for (int i = 0; i < count; i++, position++) {
                    int value = buffer[i] & 0xff;
                    if (pendingCr) {
                        pendingCr = false;
                        if (value == '\n') {
                            fileIndex.newLineAtPosition(position);
                            continue;
                        }
                        fileIndex.newLineAtPosition(position - 1);
                    }
                    if (value == '\r') {
                        pendingCr = true;
                    } else if (value == '\n') {
                        fileIndex.newLineAtPosition(position);
                    }
                }
            }
            // Defer a trailing CR so an appended LF cannot create a duplicate line.
            if (pendingCr) {
                position--;
            }
        } catch (IOException e) {
            throw new ViewerException(e);
        }
        fileIndex.setIndexedSize(position);
        LOG.debug("Indexing of the file {} took {} ms. File length {} found lines {}",
                fileIndex.getPath(), System.currentTimeMillis() - start, fileIndex.getIndexedSize(),
                fileIndex.getMaxIndex() + 1);
        return fileIndex;
    }
}
