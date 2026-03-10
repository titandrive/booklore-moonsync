package org.booklore.service.moonreader;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.booklore.model.dto.progress.MoonReaderProgress;
import org.booklore.model.entity.*;
import org.booklore.model.enums.ReadStatus;
import org.booklore.repository.*;
import org.booklore.service.hardcover.HardcoverSyncService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

@Slf4j
@AllArgsConstructor
@Service
public class MoonReaderSyncService {

    private final MoonReaderFileParser fileParser;
    private final MoonReaderSettingsRepository settingsRepository;
    private final BookRepository bookRepository;
    private final UserRepository userRepository;
    private final UserBookProgressRepository progressRepository;
    private final UserBookFileProgressRepository fileProgressRepository;
    private final HardcoverSyncService hardcoverSyncService;

    @Transactional
    public int syncAll(Long userId) {
        MoonReaderSettingsEntity settings = settingsRepository.findByBookLoreUserId(userId)
                .orElse(null);

        if (settings == null || !settings.isSyncEnabled() || settings.getMoonReaderPath() == null) {
            log.debug("Moon Reader sync skipped for userId={}: not configured or disabled", userId);
            return 0;
        }

        Path cachePath = resolveCachePath(settings.getMoonReaderPath());
        if (cachePath == null || !Files.isDirectory(cachePath)) {
            log.warn("Moon Reader cache directory not found: {}", cachePath);
            return 0;
        }

        int synced = 0;
        try (Stream<Path> files = Files.list(cachePath)) {
            List<Path> poFiles = files
                    .filter(f -> f.getFileName().toString().endsWith(".po"))
                    .toList();

            for (Path poFile : poFiles) {
                if (syncFile(poFile, userId)) {
                    synced++;
                }
            }
        } catch (IOException e) {
            log.error("Failed to scan Moon Reader cache directory: {}", cachePath, e);
        }

        settings.setLastSyncTime(Instant.now());
        settingsRepository.save(settings);

        log.info("Moon Reader sync completed for userId={}: synced {} books", userId, synced);
        return synced;
    }

    @Transactional
    public boolean syncFile(Path poFile, Long userId) {
        MoonReaderProgress progress = fileParser.parsePoFile(poFile);
        if (progress == null) {
            return false;
        }

        List<BookEntity> matchedBooks = findMatchingBooks(progress.getBookTitle(), progress.getAuthor());
        if (matchedBooks.isEmpty()) {
            log.debug("No matching book found for '{}' by '{}' (userId={})",
                    progress.getBookTitle(), progress.getAuthor(), userId);
            return false;
        }

        BookEntity book = matchedBooks.getFirst();
        BookLoreUserEntity user = userRepository.findById(userId)
                .orElse(null);
        if (user == null) {
            return false;
        }

        // Progress percentage from .po file is 0-100
        float progressFraction = progress.getPercentage() / 100.0f;
        updateBookProgress(user, book, progressFraction);

        log.info("Moon Reader synced: '{}' by '{}' -> bookId={} at {}% for userId={}",
                progress.getBookTitle(), progress.getAuthor(), book.getId(), progress.getPercentage(), userId);
        return true;
    }

    private void updateBookProgress(BookLoreUserEntity user, BookEntity book, float progressFraction) {
        UserBookProgressEntity userProgress = progressRepository
                .findByUserIdAndBookId(user.getId(), book.getId())
                .orElseGet(() -> {
                    UserBookProgressEntity newProgress = new UserBookProgressEntity();
                    newProgress.setUser(user);
                    newProgress.setBook(book);
                    return newProgress;
                });

        Float previousProgressPercent = userProgress.getMoonreaderProgressPercent();
        ReadStatus previousReadStatus = userProgress.getReadStatus();

        // Store as 0-100 percentage
        float progressPercent = progressFraction * 100.0f;
        userProgress.setMoonreaderProgressPercent(progressPercent);
        userProgress.setMoonreaderLastSyncTime(Instant.now());
        userProgress.setLastReadTime(Instant.now());

        updateReadStatus(userProgress, progressFraction);
        progressRepository.save(userProgress);

        // Dual-write to file-level progress
        saveToFileProgress(user, book, progressPercent);

        // Sync to Hardcover if progress changed
        if (previousProgressPercent == null || !previousProgressPercent.equals(progressPercent)
                || userProgress.getReadStatus() != previousReadStatus) {
            hardcoverSyncService.syncProgressToHardcover(book.getId(), progressPercent, user.getId());
        }
    }

    private void saveToFileProgress(BookLoreUserEntity user, BookEntity book, float progressPercent) {
        try {
            BookFileEntity primaryFile = book.getPrimaryBookFile();
            UserBookFileProgressEntity fileProgress = fileProgressRepository
                    .findByUserIdAndBookFileId(user.getId(), primaryFile.getId())
                    .orElseGet(UserBookFileProgressEntity::new);

            fileProgress.setUser(user);
            fileProgress.setBookFile(primaryFile);
            fileProgress.setProgressPercent(progressPercent);
            fileProgress.setPositionData(null);
            fileProgress.setPositionHref(null);
            fileProgress.setLastReadTime(Instant.now());
            fileProgressRepository.save(fileProgress);
        } catch (Exception e) {
            log.warn("Failed to save file-level progress for book {}: {}", book.getId(), e.getMessage());
        }
    }

    private void updateReadStatus(UserBookProgressEntity userProgress, float progressFraction) {
        double progressPercent = progressFraction * 100.0;
        if (progressPercent >= 99.5) {
            userProgress.setReadStatus(ReadStatus.READ);
            userProgress.setDateFinished(Instant.now());
        } else if (progressPercent >= 0.25) {
            userProgress.setReadStatus(ReadStatus.READING);
        } else {
            userProgress.setReadStatus(ReadStatus.UNREAD);
        }
    }

    private List<BookEntity> findMatchingBooks(String title, String author) {
        // First try exact title + author match
        if (author != null && !author.isBlank()) {
            List<BookEntity> matches = bookRepository.findByTitleAndAuthor(title, author);
            if (!matches.isEmpty()) {
                return matches;
            }
        }

        // Fallback: title-only search
        return bookRepository.findByTitleIgnoreCase(title);
    }

    private Path resolveCachePath(String moonReaderPath) {
        if (moonReaderPath == null || moonReaderPath.isBlank()) {
            return null;
        }
        Path basePath = Path.of(moonReaderPath);
        // Moon Reader stores .po files in .Moon+/Cache/
        Path cachePath = basePath.resolve(".Moon+").resolve("Cache");
        if (Files.isDirectory(cachePath)) {
            return cachePath;
        }
        // Also check if the path already points to the Cache directory
        if (Files.isDirectory(basePath) && basePath.endsWith("Cache")) {
            return basePath;
        }
        // Check if .po files exist directly in the given path
        if (Files.isDirectory(basePath)) {
            return basePath;
        }
        return null;
    }
}
