package org.booklore.service.moonreader;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.booklore.model.entity.*;
import org.booklore.repository.*;
import org.booklore.service.moonreader.MoonReaderAnnotationParser.AnnotationFileResult;
import org.booklore.service.moonreader.MoonReaderAnnotationParser.MoonReaderHighlight;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

@Slf4j
@AllArgsConstructor
@Service
public class MoonReaderAnnotationSyncService {

    private final MoonReaderAnnotationParser annotationParser;
    private final MoonReaderSettingsRepository settingsRepository;
    private final BookRepository bookRepository;
    private final UserRepository userRepository;
    private final AnnotationRepository annotationRepository;
    private final BookNoteV2Repository bookNoteV2Repository;

    /**
     * Sync all .an files for a user from their configured Moon Reader path.
     */
    @Transactional
    public int syncAllAnnotations(Long userId) {
        MoonReaderSettingsEntity settings = settingsRepository.findByBookLoreUserId(userId)
                .orElse(null);

        if (settings == null || !settings.isSyncEnabled() || !settings.isAnnotationSyncEnabled()
                || settings.getMoonReaderPath() == null) {
            log.debug("Moon Reader annotation sync skipped for userId={}: not configured or disabled", userId);
            return 0;
        }

        Path cachePath = resolveCachePath(settings.getMoonReaderPath());
        if (cachePath == null || !Files.isDirectory(cachePath)) {
            log.warn("Moon Reader cache directory not found for annotation sync: {}", cachePath);
            return 0;
        }

        int synced = 0;
        try (Stream<Path> files = Files.list(cachePath)) {
            List<Path> anFiles = files
                    .filter(f -> f.getFileName().toString().endsWith(".an"))
                    .toList();

            for (Path anFile : anFiles) {
                synced += syncAnnotationFile(anFile, userId);
            }
        } catch (IOException e) {
            log.error("Failed to scan Moon Reader cache directory for annotations: {}", cachePath, e);
        }

        log.info("Moon Reader annotation sync completed for userId={}: synced {} highlights", userId, synced);
        return synced;
    }

    /**
     * Sync a single .an file for a user.
     */
    @Transactional
    public int syncAnnotationFile(Path anFile, Long userId) {
        AnnotationFileResult result = annotationParser.parseAnFile(anFile);
        if (result == null || result.getHighlights().isEmpty()) {
            return 0;
        }

        List<BookEntity> matchedBooks = findMatchingBooks(result.getBookTitle(), result.getAuthor());
        if (matchedBooks.isEmpty()) {
            log.debug("No matching book found for annotations: '{}' by '{}' (userId={})",
                    result.getBookTitle(), result.getAuthor(), userId);
            return 0;
        }

        BookEntity book = matchedBooks.getFirst();
        BookLoreUserEntity user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return 0;
        }

        int synced = 0;
        for (MoonReaderHighlight highlight : result.getHighlights()) {
            if (syncHighlight(user, book, highlight)) {
                synced++;
            }
        }

        if (synced > 0) {
            log.info("Moon Reader synced {} annotations for '{}' (bookId={}, userId={})",
                    synced, result.getBookTitle(), book.getId(), userId);
        }
        return synced;
    }

    private boolean syncHighlight(BookLoreUserEntity user, BookEntity book, MoonReaderHighlight highlight) {
        // Use Moon Reader's position as a synthetic CFI to uniquely identify the annotation
        String syntheticCfi = "moonreader:" + highlight.getChapter() + ":" + highlight.getPosition();

        // Check if this annotation already exists
        if (annotationRepository.existsByCfiAndBookIdAndUserId(syntheticCfi, book.getId(), user.getId())) {
            return false;
        }

        String hexColor = MoonReaderAnnotationParser.argbToHex(highlight.getHighlightColor());
        String style = MoonReaderAnnotationParser.determineStyle(highlight.getHighlightColor());

        // If the highlight has a note, create both an annotation and a note
        if (highlight.getNote() != null && !highlight.getNote().isBlank()) {
            // Check if note already exists
            if (!bookNoteV2Repository.existsByCfiAndBookIdAndUserId(syntheticCfi, book.getId(), user.getId())) {
                BookNoteV2Entity noteEntity = BookNoteV2Entity.builder()
                        .user(user)
                        .book(book)
                        .cfi(syntheticCfi)
                        .selectedText(truncate(highlight.getOriginalText(), 5000))
                        .noteContent(truncate(highlight.getNote(), 65000))
                        .color(hexColor)
                        .chapterTitle(highlight.getChapter() > 0 ? "Chapter " + highlight.getChapter() : null)
                        .version(0L)
                        .build();
                bookNoteV2Repository.save(noteEntity);
            }
        }

        // Create the highlight annotation
        AnnotationEntity annotation = AnnotationEntity.builder()
                .user(user)
                .book(book)
                .cfi(syntheticCfi)
                .text(truncate(highlight.getOriginalText(), 5000))
                .color(hexColor)
                .style(style)
                .note(highlight.getNote() != null && !highlight.getNote().isBlank()
                        ? truncate(highlight.getNote(), 5000) : null)
                .chapterTitle(highlight.getChapter() > 0 ? "Chapter " + highlight.getChapter() : null)
                .version(0L)
                .build();
        annotationRepository.save(annotation);

        return true;
    }

    private List<BookEntity> findMatchingBooks(String title, String author) {
        if (author != null && !author.isBlank()) {
            List<BookEntity> matches = bookRepository.findByTitleAndAuthor(title, author);
            if (!matches.isEmpty()) {
                return matches;
            }
        }
        return bookRepository.findByTitleIgnoreCase(title);
    }

    private Path resolveCachePath(String moonReaderPath) {
        if (moonReaderPath == null || moonReaderPath.isBlank()) {
            return null;
        }
        Path basePath = Path.of(moonReaderPath);
        Path cachePath = basePath.resolve(".Moon+").resolve("Cache");
        if (Files.isDirectory(cachePath)) {
            return cachePath;
        }
        if (Files.isDirectory(basePath)) {
            return basePath;
        }
        return null;
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
