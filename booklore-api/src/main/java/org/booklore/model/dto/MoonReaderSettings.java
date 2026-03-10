package org.booklore.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MoonReaderSettings {
    private boolean syncEnabled;
    private boolean twoWaySyncEnabled;
    private boolean annotationSyncEnabled;
    private String moonReaderPath;
    private Instant lastSyncTime;
}
