package org.booklore.model.dto.progress;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MoonReaderProgress {
    private String bookTitle;
    private String author;
    private Float percentage;
    private String chapter;
    private Long timestamp;
    private Long fileMtime;
}
