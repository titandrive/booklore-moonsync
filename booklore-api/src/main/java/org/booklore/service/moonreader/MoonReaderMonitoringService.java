package org.booklore.service.moonreader;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.booklore.model.entity.MoonReaderSettingsEntity;
import org.booklore.repository.MoonReaderSettingsRepository;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class MoonReaderMonitoringService {

    private final MoonReaderSettingsRepository settingsRepository;
    private final MoonReaderSyncService syncService;
    private final MoonReaderAnnotationSyncService annotationSyncService;

    private final Map<Long, WatcherState> activeWatchers = new ConcurrentHashMap<>();
    private final Map<String, Instant> recentWrites = new ConcurrentHashMap<>();
    private static final long WRITE_SKIP_WINDOW_MS = 5000;

    public MoonReaderMonitoringService(
            MoonReaderSettingsRepository settingsRepository,
            MoonReaderSyncService syncService,
            MoonReaderAnnotationSyncService annotationSyncService
    ) {
        this.settingsRepository = settingsRepository;
        this.syncService = syncService;
        this.annotationSyncService = annotationSyncService;
    }

    @PostConstruct
    public void init() {
        settingsRepository.findBySyncEnabledTrue().forEach(this::startWatcherForUser);
    }

    @PreDestroy
    public void shutdown() {
        activeWatchers.values().forEach(WatcherState::stop);
        activeWatchers.clear();
        log.info("Stopped all Moon Reader file watchers");
    }

    public void startWatcherForUser(MoonReaderSettingsEntity settings) {
        Long userId = settings.getBookLoreUser().getId();

        // Stop existing watcher if any
        stopWatcherForUser(userId);

        if (!settings.isSyncEnabled() || settings.getMoonReaderPath() == null) {
            return;
        }

        Path cachePath = resolveCachePath(settings.getMoonReaderPath());
        if (cachePath == null || !Files.isDirectory(cachePath)) {
            log.warn("Moon Reader cache directory not found for userId={}: {}", userId, settings.getMoonReaderPath());
            return;
        }

        try {
            WatchService watchService = FileSystems.getDefault().newWatchService();
            WatchKey watchKey = cachePath.register(watchService,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY);

            WatcherState state = new WatcherState(watchService, watchKey, cachePath, userId);
            Thread watchThread = new Thread(() -> processEvents(state), "MoonReaderWatcher-" + userId);
            watchThread.setDaemon(true);
            state.setThread(watchThread);
            activeWatchers.put(userId, state);
            watchThread.start();

            log.info("Started Moon Reader file watcher for userId={} at {}", userId, cachePath);
        } catch (IOException e) {
            log.error("Failed to start Moon Reader file watcher for userId={}", userId, e);
        }
    }

    public void stopWatcherForUser(Long userId) {
        WatcherState state = activeWatchers.remove(userId);
        if (state != null) {
            state.stop();
            log.info("Stopped Moon Reader file watcher for userId={}", userId);
        }
    }

    public void addRecentWrite(Path filePath) {
        recentWrites.put(filePath.toAbsolutePath().toString(), Instant.now());
    }

    private boolean wasRecentlyWrittenByUs(Path filePath) {
        String key = filePath.toAbsolutePath().toString();
        Instant writeTime = recentWrites.get(key);
        if (writeTime == null) return false;
        boolean recent = Instant.now().toEpochMilli() - writeTime.toEpochMilli() < WRITE_SKIP_WINDOW_MS;
        if (!recent) {
            recentWrites.remove(key);
        }
        return recent;
    }

    public void restartWatcher(Long userId) {
        settingsRepository.findByBookLoreUserId(userId)
                .ifPresent(this::startWatcherForUser);
    }

    private void processEvents(WatcherState state) {
        while (state.isRunning()) {
            WatchKey key;
            try {
                key = state.getWatchService().take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (ClosedWatchServiceException e) {
                return;
            }

            for (WatchEvent<?> event : key.pollEvents()) {
                WatchEvent.Kind<?> kind = event.kind();
                if (kind == StandardWatchEventKinds.OVERFLOW) {
                    continue;
                }

                Path context = (Path) event.context();
                String fileName = context.toString();

                boolean isPoFile = fileName.endsWith(".po");
                boolean isAnFile = fileName.endsWith(".an");

                if (!isPoFile && !isAnFile) {
                    continue;
                }

                Path fullPath = state.getCachePath().resolve(context);
                log.debug("Moon Reader file changed: {} ({})", fullPath, kind.name());

                // Debounce: wait briefly for file write to stabilize
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }

                if (isPoFile) {
                    if (wasRecentlyWrittenByUs(fullPath)) {
                        log.debug("Skipping Moon Reader .po file (recently written by us): {}", fullPath);
                        continue;
                    }
                    try {
                        syncService.syncFile(fullPath, state.getUserId());
                    } catch (Exception e) {
                        log.error("Error syncing Moon Reader progress file {}: {}", fullPath, e.getMessage());
                    }
                } else {
                    try {
                        annotationSyncService.syncAnnotationFile(fullPath, state.getUserId());
                    } catch (Exception e) {
                        log.error("Error syncing Moon Reader annotation file {}: {}", fullPath, e.getMessage());
                    }
                }
            }

            if (!key.reset()) {
                log.warn("Moon Reader WatchKey is no longer valid for userId={}", state.getUserId());
                break;
            }
        }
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

    private static class WatcherState {
        private final WatchService watchService;
        private final WatchKey watchKey;
        private final Path cachePath;
        private final Long userId;
        private volatile boolean running = true;
        private Thread thread;

        WatcherState(WatchService watchService, WatchKey watchKey, Path cachePath, Long userId) {
            this.watchService = watchService;
            this.watchKey = watchKey;
            this.cachePath = cachePath;
            this.userId = userId;
        }

        void setThread(Thread thread) { this.thread = thread; }
        WatchService getWatchService() { return watchService; }
        Path getCachePath() { return cachePath; }
        Long getUserId() { return userId; }
        boolean isRunning() { return running; }

        void stop() {
            running = false;
            if (thread != null) {
                thread.interrupt();
            }
            watchKey.cancel();
            try {
                watchService.close();
            } catch (IOException e) {
                // ignore
            }
        }
    }
}
