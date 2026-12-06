package org.vaadin.addons.viewer.application.file;

import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.vaadin.addons.viewer.application.file.index.FileIndex;
import org.vaadin.addons.viewer.application.file.index.FileIndexing;
import org.vaadin.addons.viewer.application.file.search.FileSearchIndex;
import org.vaadin.addons.viewer.application.file.search.FileSearching;
import org.vaadin.addons.viewer.application.file.search.SearchForm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BufferedFileRegressionTest {

    @TempDir
    Path directory;

    @Test
    void whenReadLineAcrossBufferBoundaryThenPreserveUtf8AndCrLf() throws Exception {
        Path path = directory.resolve("boundary.log");
        String line = "x".repeat(65534) + "ą";
        Files.writeString(path, line + "\r\nnext", StandardCharsets.UTF_8);
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            EncodedLineReader reader = new EncodedLineReader(file, StandardCharsets.UTF_8);
            assertEquals(line, reader.readLine());
            assertEquals(65538L, reader.getPosition());
            assertEquals("next", reader.readLine());
            assertNull(reader.readLine());
        }
    }

    @Test
    void whenIndexCrLfAcrossBufferBoundaryThenCountSingleSeparator() throws Exception {
        Path path = directory.resolve("index.log");
        String line = "x".repeat(65535);
        Files.writeString(path, line + "\r\nnext");
        FileIndex index = FileIndexing.indexFile(new FileIndex(path));
        assertEquals(1, index.getMaxIndex());
        assertEquals("next", FileReader.readLines(index, 1, 1).getFirst().getLog());
    }

    @Test
    void whenSeekAfterBufferedReadThenReadRequestedOffset() throws Exception {
        Path path = directory.resolve("seek.log");
        Files.writeString(path, "first\nsecond\nthird");
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            EncodedLineReader reader = new EncodedLineReader(file, StandardCharsets.UTF_8);
            assertEquals("first", reader.readLine());
            reader.seek(13);
            assertEquals("third", reader.readLine());
            reader.seek(0);
            assertEquals("first", reader.readLine());
        }
    }

    @Test
    void whenReadBoundedSnapshotAfterAppendThenExcludeNewBytes() throws Exception {
        Path path = directory.resolve("append.log");
        Files.writeString(path, "first");
        long size = Files.size(path);
        Files.writeString(path, "\nsecond", StandardOpenOption.APPEND);
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            EncodedLineReader reader = new EncodedLineReader(file, StandardCharsets.UTF_8, size);
            assertEquals("first", reader.readLine());
            assertNull(reader.readLine());
        }
    }

    @Test
    void whenSearchRegexIgnoringCaseThenPreserveRegexEscapes() throws Exception {
        Path path = directory.resolve("regex.log");
        Files.writeString(path, "ABC\n123\n");
        SearchForm form = new SearchForm();
        form.setText("\\D+");
        form.setRegex(true);
        form.setIgnoreCase(true);
        FileSearchIndex index = FileSearching.search(form, new FileSearchIndex(path));
        assertEquals(1, index.getMatchCount());
        assertEquals("ABC", FileReader.readLines(index, 0, 1).getFirst().getLine());
    }

    @Test
    void whenReadNonAdjacentResultsThenPreserveIndexedOffsets() throws Exception {
        Path path = directory.resolve("results.log");
        Files.writeString(path, "match 1\n" + "x".repeat(70000) + "\nmatch 2");
        SearchForm form = new SearchForm();
        form.setText("match");
        FileSearchIndex index = FileSearching.search(form, new FileSearchIndex(path));
        var results = FileReader.readLines(index, 0, 2);
        assertEquals(2, results.size());
        assertEquals("match 1", results.get(0).getLine());
        assertEquals("match 2", results.get(1).getLine());
        assertEquals(3, results.get(1).getLineNumber());
    }
}
