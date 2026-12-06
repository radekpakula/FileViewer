package org.vaadin.addons.viewer.application.file.search;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.vaadin.addons.viewer.application.file.EncodedLineReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Maintains search progress and a stable snapshot of result offsets for readers. */
public class FileSearchIndex {
    public static final int RESULT_PER_PAGE = 20;
    private final Path path;
    private final Charset charset;
    private final List<FileSearchResultLine> lineCursor = Collections.synchronizedList(new ArrayList<>());
    private volatile boolean searchDone;
    private volatile long processingTime;
    private volatile long processingPosition;
    private volatile long fileSize;
    private volatile boolean interrupt;
    private volatile int lineCounter;
    private String searchedText;
    private boolean searchedIgnoreCase;
    private boolean searchedRegex;
    private boolean hasSearchCriteria;

    public FileSearchIndex(Path path) {
        this(path, StandardCharsets.UTF_8);
    }

    public FileSearchIndex(Path path, Charset charset) {
        this.path = Objects.requireNonNull(path);
        this.charset = Objects.requireNonNull(charset);
        EncodedLineReader.validateCharset(charset);
    }

    public Charset getCharset() { return charset; }
    public int getMatchCount() { return lineCursor.size(); }
    public Path getPath() { return path; }
    public FileSearchResultLine getCursor(int i) { return lineCursor.get(i); }
    /** Copies only the requested page while holding the result-list lock. */
    public List<FileSearchResultLine> getResults(int from, int to) {
        if (from < 0 || to < from) {
            throw new IllegalArgumentException("Invalid result range");
        }
        synchronized (lineCursor) {
            int end = Math.min(to, lineCursor.size());
            return from >= end ? List.of() : List.copyOf(lineCursor.subList(from, end));
        }
    }

    public long getProcessingTime() { return processingTime; }
    void setProcessingTime(long processingTime) { this.processingTime = processingTime; }

    public double processingPercentage() {
        if (fileSize == 0) return searchDone ? 1 : 0;
        return Math.min(1, (double) processingPosition / fileSize);
    }

    public void interrupt() { this.interrupt = true; }
    public boolean isFinishSearching() { return searchDone; }
    void increaseLineCounter() { ++lineCounter; }
    int getLineCounter() { return lineCounter; }
    void addPointer(FileSearchResultLine result) { lineCursor.add(result); }
    long getProcessingPosition() { return processingPosition; }
    void setProcessingPosition(long position) { processingPosition = position; }
    long getFileSize() { return fileSize; }
    boolean isInterrupt() { return interrupt; }
    void setSearchDone() { searchDone = true; }

    boolean canContinue(SearchForm form, long currentSize) {
        return hasSearchCriteria && searchDone && currentSize >= fileSize
                && Objects.equals(searchedText, form.getText())
                && searchedIgnoreCase == form.isIgnoreCase()
                && searchedRegex == form.isRegex();
    }

    void rememberSearchForm(SearchForm form) {
        searchedText = form.getText();
        searchedIgnoreCase = form.isIgnoreCase();
        searchedRegex = form.isRegex();
        hasSearchCriteria = true;
    }

    void removeResultsFromLine(int firstLine) {
        lineCursor.removeIf(result -> result.getLine() >= firstLine);
    }

    void prepareIncrementalSearch(long position, boolean reprocessLastLine) {
        searchDone = false;
        interrupt = false;
        processingTime = 0;
        processingPosition = position;
        if (reprocessLastLine) {
            removeResultsFromLine(lineCounter);
            lineCounter = Math.max(0, lineCounter - 1);
        }
    }

    void reset() {
        lineCursor.clear();
        searchDone = false;
        processingTime = 0;
        processingPosition = 0;
        lineCounter = 0;
        interrupt = false;
        updateFileSize();
    }

    void setFileSize(long size) { fileSize = size; }

    void updateFileSize() {
        fileSize = getPath().toFile().length();
    }
}