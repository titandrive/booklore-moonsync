package org.booklore.repository;

import org.booklore.model.entity.MoonReaderSettingsEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MoonReaderSettingsRepository extends JpaRepository<MoonReaderSettingsEntity, Long> {

    Optional<MoonReaderSettingsEntity> findByBookLoreUserId(Long userId);

    List<MoonReaderSettingsEntity> findBySyncEnabledTrue();
}
