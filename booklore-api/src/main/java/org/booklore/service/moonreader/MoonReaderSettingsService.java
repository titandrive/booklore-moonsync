package org.booklore.service.moonreader;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.booklore.model.dto.MoonReaderSettings;
import org.booklore.model.entity.BookLoreUserEntity;
import org.booklore.model.entity.MoonReaderSettingsEntity;
import org.booklore.mapper.MoonReaderSettingsMapper;
import org.booklore.repository.MoonReaderSettingsRepository;
import org.booklore.repository.UserRepository;
import org.booklore.exception.ApiError;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@AllArgsConstructor
@Service
@Transactional
public class MoonReaderSettingsService {

    private final MoonReaderSettingsRepository settingsRepository;
    private final MoonReaderSettingsMapper settingsMapper;
    private final UserRepository userRepository;
    private final MoonReaderMonitoringService monitoringService;

    public MoonReaderSettings getSettings(Long userId) {
        return settingsRepository.findByBookLoreUserId(userId)
                .map(settingsMapper::toDto)
                .orElse(MoonReaderSettings.builder().build());
    }

    public MoonReaderSettings updateSettings(Long userId, String moonReaderPath) {
        MoonReaderSettingsEntity settings = getOrCreateSettings(userId);
        settings.setMoonReaderPath(moonReaderPath);
        settingsRepository.save(settings);
        log.info("Updated Moon Reader settings for userId={}: path={}", userId, moonReaderPath);

        // Restart watcher with new path if sync is enabled
        if (settings.isSyncEnabled()) {
            monitoringService.restartWatcher(userId);
        }

        return settingsMapper.toDto(settings);
    }

    public void toggleSync(Long userId, boolean enabled) {
        MoonReaderSettingsEntity settings = getOrCreateSettings(userId);
        settings.setSyncEnabled(enabled);
        settingsRepository.save(settings);
        log.info("Moon Reader sync {} for userId={}", enabled ? "enabled" : "disabled", userId);

        if (enabled) {
            monitoringService.startWatcherForUser(settings);
        } else {
            monitoringService.stopWatcherForUser(userId);
        }
    }

    public void toggleTwoWaySync(Long userId, boolean enabled) {
        MoonReaderSettingsEntity settings = getOrCreateSettings(userId);
        settings.setTwoWaySyncEnabled(enabled);
        settingsRepository.save(settings);
        log.info("Moon Reader two-way sync {} for userId={}", enabled ? "enabled" : "disabled", userId);
    }

    public void toggleAnnotationSync(Long userId, boolean enabled) {
        MoonReaderSettingsEntity settings = getOrCreateSettings(userId);
        settings.setAnnotationSyncEnabled(enabled);
        settingsRepository.save(settings);
        log.info("Moon Reader annotation sync {} for userId={}", enabled ? "enabled" : "disabled", userId);
    }

    public MoonReaderSettingsEntity getOrCreateSettings(Long userId) {
        return settingsRepository.findByBookLoreUserId(userId)
                .orElseGet(() -> {
                    BookLoreUserEntity user = userRepository.findById(userId)
                            .orElseThrow(() -> ApiError.GENERIC_NOT_FOUND.createException("User not found"));
                    MoonReaderSettingsEntity newSettings = MoonReaderSettingsEntity.builder()
                            .bookLoreUser(user)
                            .build();
                    return settingsRepository.save(newSettings);
                });
    }
}
