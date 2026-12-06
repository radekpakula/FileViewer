package org.vaadin.addons.viewer.application.file.search;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.vaadin.addons.viewer.application.exception.ViewerException;
import org.vaadin.addons.viewer.application.file.EncodedLineReader;
import org.vaadin.addons.viewer.application.file.search.matcher.DefaultMatcher;
import org.vaadin.addons.viewer.application.file.search.matcher.IgnoreCaseMatcher;
import org.vaadin.addons.viewer.application.file.search.matcher.RegexMatcher;
import org.vaadin.addons.viewer.application.file.search.matcher.SearchMatcher;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;
import java.util.regex.Pattern;

/** Searches a bounded file snapshot and extends completed results on append. */
public final class FileSearching {
    private static final Logger LOG = LoggerFactory.getLogger(FileSearching.class);

    private FileSearching() {}

    public static FileSearchIndex search(SearchForm form, FileSearchIndex searchIndex) {
        long start = System.currentTimeMillis();
        long currentSize = searchIndex.getPath().toFile().length();
        SearchMatcher matchers = prepareMatchersBasedOnForm(form);
        String searchText = form.isIgnoreCase() ? form.getText().toLowerCase(Locale.ROOT) : form.getText();
        Pattern pattern = form.isRegex() ? Pattern.compile(form.getText(),
                form.isIgnoreCase() ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0) : null;
        boolean incremental = searchIndex.canContinue(form, currentSize);
        long startPosition = 0;
        boolean reprocessLastLine = false;

        if (incremental) {
            long previousSize = searchIndex.getFileSize();
            startPosition = previousSize;
            if (currentSize > previousSize && previousSize > 0) {
                try (RandomAccessFile raf = new RandomAccessFile(searchIndex.getPath().toFile(), "r")) {
                    raf.seek(previousSize - 1);
                    int lastByte = raf.read();
                    raf.seek(previousSize);
                    int firstAppendedByte = raf.read();
                    boolean completesCrLf = lastByte == '\r' && firstAppendedByte == '\n';
                    if (completesCrLf) {
                        startPosition = previousSize + 1;
                    } else if (lastByte != '\n' && lastByte != '\r') {
                        reprocessLastLine = true;
                        startPosition = findLastLineStart(raf, previousSize);
                    }
                } catch (IOException e) {
                    throw new ViewerException(e);
                }
            }
            searchIndex.prepareIncrementalSearch(startPosition, reprocessLastLine);
        } else {
            searchIndex.reset();
        }

        searchIndex.setFileSize(currentSize);
        searchIndex.rememberSearchForm(form);
        if (incremental && currentSize == searchIndex.getProcessingPosition()) {
            searchIndex.setProcessingTime(System.currentTimeMillis() - start);
            searchIndex.setSearchDone();
            searchIndex.setFileSize(currentSize);
            return searchIndex;
        }

        try (RandomAccessFile raf = new RandomAccessFile(searchIndex.getPath().toFile(), "r")) {
            raf.seek(startPosition);
            EncodedLineReader reader = new EncodedLineReader(raf, searchIndex.getCharset(), currentSize);
            String line;
            while (true) {
                long linePosition = reader.getPosition();
                line = reader.readLine();
                if (line == null) {
                    break;
                }
                if (matchers.match(pattern, searchText, line)) {
                    searchIndex.addPointer(FileSearchResultLine.of(searchIndex.getLineCounter() + 1, linePosition));
                }
                searchIndex.increaseLineCounter();
                searchIndex.setProcessingPosition(reader.getPosition());
                if (searchIndex.isInterrupt()) {
                    searchIndex.setProcessingTime(System.currentTimeMillis() - start);
                    return searchIndex;
                }
            }
        } catch (IOException e) {
            throw new ViewerException(e);
        }

        searchIndex.setProcessingPosition(currentSize);
        searchIndex.setFileSize(currentSize);
        searchIndex.setProcessingTime(System.currentTimeMillis() - start);
        searchIndex.setSearchDone();
        LOG.debug("Searching of the file {} took {} ms. File length {} found lines {}",
                searchIndex.getPath(), searchIndex.getProcessingTime(),
                searchIndex.getPath().toFile().length(), searchIndex.getMatchCount());
        return searchIndex;
    }

    private static long findLastLineStart(RandomAccessFile file, long end) throws IOException {
        byte[] buffer = new byte[8192];
        while (end > 0) {
            int count = (int) Math.min(end, buffer.length);
            long start = end - count;
            file.seek(start);
            file.readFully(buffer, 0, count);
            for (int i = count - 1; i >= 0; i--) {
                if (buffer[i] == '\n' || buffer[i] == '\r') {
                    return start + i + 1;
                }
            }
            end = start;
        }
        return 0;
    }

    private static SearchMatcher prepareMatchersBasedOnForm(SearchForm form) {
        SearchMatcher matcher = null;
        if (form.isIgnoreCase() && !form.isRegex()) {
            matcher = new IgnoreCaseMatcher();
        }
        if (form.isRegex()) {
            if (matcher != null) {
                matcher.setNextMatcher(new RegexMatcher());
            } else {
                matcher = new RegexMatcher();
            }
        }
        if (matcher != null) {
            matcher.setNextMatcher(new DefaultMatcher());
        } else {
            matcher = new DefaultMatcher();
        }
        return matcher;
    }
}
