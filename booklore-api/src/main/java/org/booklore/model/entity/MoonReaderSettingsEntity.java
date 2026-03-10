package org.booklore.model.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "moon_reader_settings")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MoonReaderSettingsEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sync_enabled", nullable = false)
    @Builder.Default
    private boolean syncEnabled = false;

    @Column(name = "two_way_sync_enabled", nullable = false)
    @Builder.Default
    private boolean twoWaySyncEnabled = false;

    @Column(name = "annotation_sync_enabled", nullable = false)
    @Builder.Default
    private boolean annotationSyncEnabled = false;

    @Column(name = "moon_reader_path", length = 1000)
    private String moonReaderPath;

    @Column(name = "last_sync_time")
    private Instant lastSyncTime;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booklore_user_id", nullable = false, unique = true)
    private BookLoreUserEntity bookLoreUser;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt;

    @PreUpdate
    public void preUpdate() {
        updatedAt = Instant.now();
    }
}
