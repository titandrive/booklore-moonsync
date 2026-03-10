package org.booklore.service.moonreader;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.booklore.model.entity.BookEntity;
import org.booklore.model.entity.BookFileEntity;
import org.booklore.model.entity.BookMetadataEntity;
import org.booklore.model.entity.MoonReaderSettingsEntity;
import org.booklore.repository.BookRepository;
import org.booklore.repository.MoonReaderSettingsRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class MoonReaderWritebackService {

    private static final Pattern PROGRESS_PATTERN =
            Pattern.compile("^(\\d+)\\*(\\d+)@(\\d+)#(\\d+):(\\d+(?:\\.\\d+)?)%$");

    private static final Pattern FILE_EXTENSION_SUFFIX =
            Pattern.compile("\\.(epub|pdf|mobi|azw3|fb2|cbz|cbr)\\.po$", Pattern.CASE_INSENSITIVE);

    private final MoonReaderSettingsRepository settingsRepository;
    private final BookRepository bookRepository;
    private final MoonReaderMonitoringService monitoringService;

    @Async
    public void writeProgressToMoonReader(Long bookId, Float progressPercent, Long userId) {
        if (progressPercent == null) {
            return;
        }

        MoonReaderSettingsEntity settings = settingsRepository.findByBookLoreUserId(userId).orElse(null);
        if (settings == null || !settings.isSyncEnabled() || !settings.isTwoWaySyncEnabled()) {
            return;
        }

        Path cachePath = resolveCachePath(settings.getMoonReaderPath());
        if (cachePath == null || !Files.isDirectory(cachePath)) {
            return;
        }

        List<BookEntity> books = bookRepository.findBooksWithMetadataAndAuthors(List.of(bookId));
        if (books.isEmpty()) {
            return;
        }
        BookEntity book = books.getFirst();

        Path poFile = resolvePoFilePath(book, cachePath);
        if (poFile == null) {
            log.debug("Cannot determine .po filename for bookId={}", bookId);
            return;
        }

        monitoringService.addRecentWrite(poFile);

        String content = formatPoContent(poFile, progressPercent);
        try {
            Files.writeString(poFile, content);
            log.info("Wrote Moon Reader progress for bookId={}: {}% -> {}", bookId, progressPercent, poFile.getFileName());
        } catch (IOException e) {
            log.error("Failed to write Moon Reader .po file {}: {}", poFile, e.getMessage());
        }
    }

    private Path resolvePoFilePath(BookEntity book, Path cachePath) {
        BookMetadataEntity metadata = book.getMetadata();
        if (metadata == null || metadata.getTitle() == null) {
            return null;
        }

        String bookTitle = metadata.getTitle();
        String bookAuthor = "";
        if (metadata.getAuthors() != null && !metadata.getAuthors().isEmpty()) {
            bookAuthor = metadata.getAuthors().iterator().next().getName();
        }

        // Strategy 1: find existing .po file that matches this book
        try (Stream<Path> files = Files.list(cachePath)) {
            List<Path> candidates = files
                    .filter(f -> f.getFileName().toString().endsWith(".po"))
                    .toList();

            String normalizedTitle = MoonReaderFileParser.normalizeKey(bookTitle);
            String normalizedAuthor = MoonReaderFileParser.normalizeKey(bookAuthor);

            for (Path candidate : candidates) {
                String fileName = candidate.getFileName().toString();
                String baseName = FILE_EXTENSION_SUFFIX.matcher(fileName).replaceFirst("");
                if (baseName.equals(fileName)) {
                    baseName = fileName.replaceFirst("\\.po$", "");
                }

                String[] parts = baseName.split(" - ", 2);
                String fileTitle = MoonReaderFileParser.normalizeKey(parts[0]);
                String fileAuthor = parts.length > 1 ? MoonReaderFileParser.normalizeKey(parts[1]) : "";

                if (normalizedTitle.equals(fileTitle) && (normalizedAuthor.equals(fileAuthor) || normalizedAuthor.isEmpty() || fileAuthor.isEmpty())) {
                    return candidate;
                }
            }
        } catch (IOException e) {
            log.warn("Failed to scan cache directory for .po files: {}", e.getMessage());
        }

        // Strategy 2: construct new filename
        BookFileEntity primaryFile = book.getPrimaryBookFile();
        String ext = "epub";
        if (primaryFile != null && primaryFile.getFileName() != null) {
            int dotIndex = primaryFile.getFileName().lastIndexOf('.');
            if (dotIndex >= 0) {
                ext = primaryFile.getFileName().substring(dotIndex + 1);
            }
        }

        String sanitizedTitle = sanitizeFilename(bookTitle);
        String sanitizedAuthor = sanitizeFilename(bookAuthor);

        String poFileName = sanitizedAuthor.isEmpty()
                ? sanitizedTitle + "." + ext + ".po"
                : sanitizedTitle + " - " + sanitizedAuthor + "." + ext + ".po";
        return cachePath.resolve(poFileName);
    }

    private String formatPoContent(Path poFile, float progressPercent) {
        long timestamp = Instant.now().getEpochSecond();
        int chapter = 0;
        int marker = 0;
        int position = 0;

        // Preserve existing chapter/marker/position if the file already exists
        if (Files.exists(poFile)) {
            try {
                String existing = Files.readString(poFile).trim();
                Matcher matcher = PROGRESS_PATTERN.matcher(existing);
                if (matcher.matches()) {
                    chapter = Integer.parseInt(matcher.group(2));
                    marker = Integer.parseInt(matcher.group(3));
                    position = Integer.parseInt(matcher.group(4));
                }
            } catch (IOException e) {
                log.debug("Could not read existing .po file for field preservation: {}", poFile);
            }
        }

        return String.format("%d*%d@%d#%d:%.1f%%", timestamp, chapter, marker, position, progressPercent);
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

    private static String sanitizeFilename(String input) {
        if (input == null) return "";
        return input.replaceAll("[/\\\\:*?\"<>|]", "_").trim();
    }
}
