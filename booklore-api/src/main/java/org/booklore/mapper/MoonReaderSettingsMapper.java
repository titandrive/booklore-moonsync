package org.booklore.mapper;

import org.booklore.model.dto.MoonReaderSettings;
import org.booklore.model.entity.MoonReaderSettingsEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface MoonReaderSettingsMapper {

    MoonReaderSettings toDto(MoonReaderSettingsEntity entity);
}
