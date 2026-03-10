package org.booklore.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.booklore.model.dto.BookLoreUser;
import org.booklore.model.dto.MoonReaderSettings;
import org.booklore.service.moonreader.MoonReaderAnnotationSyncService;
import org.booklore.service.moonreader.MoonReaderSettingsService;
import org.booklore.service.moonreader.MoonReaderSyncService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/moonreader")
@Tag(name = "Moon Reader")
@AllArgsConstructor
public class MoonReaderController {

    private final MoonReaderSettingsService settingsService;
    private final MoonReaderSyncService syncService;
    private final MoonReaderAnnotationSyncService annotationSyncService;

    @GetMapping("/me")
    @PreAuthorize("@securityUtil.canSyncMoonReader() or @securityUtil.isAdmin()")
    public ResponseEntity<MoonReaderSettings> getSettings(@AuthenticationPrincipal BookLoreUser user) {
        return ResponseEntity.ok(settingsService.getSettings(user.getId()));
    }

    @PutMapping("/me")
    @PreAuthorize("@securityUtil.canSyncMoonReader() or @securityUtil.isAdmin()")
    public ResponseEntity<MoonReaderSettings> updateSettings(
            @AuthenticationPrincipal BookLoreUser user,
            @RequestBody Map<String, String> body) {
        String path = body.get("moonReaderPath");
        return ResponseEntity.ok(settingsService.updateSettings(user.getId(), path));
    }

    @PatchMapping("/me/sync")
    @PreAuthorize("@securityUtil.canSyncMoonReader() or @securityUtil.isAdmin()")
    public ResponseEntity<Void> toggleSync(
            @AuthenticationPrincipal BookLoreUser user,
            @RequestParam boolean enabled) {
        settingsService.toggleSync(user.getId(), enabled);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/me/two-way-sync")
    @PreAuthorize("@securityUtil.canSyncMoonReader() or @securityUtil.isAdmin()")
    public ResponseEntity<Void> toggleTwoWaySync(
            @AuthenticationPrincipal BookLoreUser user,
            @RequestParam boolean enabled) {
        settingsService.toggleTwoWaySync(user.getId(), enabled);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/me/annotation-sync")
    @PreAuthorize("@securityUtil.canSyncMoonReader() or @securityUtil.isAdmin()")
    public ResponseEntity<Void> toggleAnnotationSync(
            @AuthenticationPrincipal BookLoreUser user,
            @RequestParam boolean enabled) {
        settingsService.toggleAnnotationSync(user.getId(), enabled);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/sync-now")
    @PreAuthorize("@securityUtil.canSyncMoonReader() or @securityUtil.isAdmin()")
    public ResponseEntity<Map<String, Integer>> syncNow(@AuthenticationPrincipal BookLoreUser user) {
        int synced = syncService.syncAll(user.getId());
        int annotations = annotationSyncService.syncAllAnnotations(user.getId());
        return ResponseEntity.ok(Map.of("synced", synced, "annotations", annotations));
    }
}
