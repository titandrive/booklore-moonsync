package org.booklore.service.moonreader;

import lombok.extern.slf4j.Slf4j;
import org.booklore.model.dto.progress.MoonReaderProgress;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
public class MoonReaderFileParser {

    private static final Pattern PROGRESS_PATTERN =
            Pattern.compile("^(\\d+)\\*(\\d+)@\\d+#\\d+:(\\d+(?:\\.\\d+)?)%$");

    private static final Pattern FILE_EXTENSION_SUFFIX =
            Pattern.compile("\\.(epub|pdf|mobi|azw3|fb2|cbz|cbr)\\.po$", Pattern.CASE_INSENSITIVE);

    public MoonReaderProgress parsePoFile(Path poFile) {
        try {
            String content = Files.readString(poFile).trim();
            Matcher matcher = PROGRESS_PATTERN.matcher(content);
            if (!matcher.matches()) {
                log.debug("Moon Reader .po file did not match expected format: {}", poFile.getFileName());
                return null;
            }

            long timestamp = Long.parseLong(matcher.group(1));
            String chapter = matcher.group(2);
            float percentage = Float.parseFloat(matcher.group(3));

            String fileName = poFile.getFileName().toString();
            String baseName = FILE_EXTENSION_SUFFIX.matcher(fileName).replaceFirst("");
            // Fallback: strip .po if no known book extension was found
            if (baseName.equals(fileName)) {
                baseName = fileName.replaceFirst("\\.po$", "");
            }

            String[] parts = baseName.split(" - ", 2);
            String bookTitle = parts[0];
            String author = parts.length > 1 ? parts[1] : "";

            // If title has no spaces but has underscores, replace underscores with spaces
            if (!bookTitle.contains(" ") && bookTitle.contains("_")) {
                bookTitle = bookTitle.replace('_', ' ');
            }
            if (!author.contains(" ") && author.contains("_")) {
                author = author.replace('_', ' ');
            }

            long fileMtime = Files.getLastModifiedTime(poFile).toMillis();

            return MoonReaderProgress.builder()
                    .bookTitle(bookTitle.trim())
                    .author(author.trim())
                    .percentage(percentage)
                    .chapter(chapter)
                    .timestamp(timestamp)
                    .fileMtime(fileMtime)
                    .build();
        } catch (IOException e) {
            log.warn("Failed to read Moon Reader .po file: {}", poFile, e);
            return null;
        }
    }

    public static String normalizeKey(String title) {
        if (title == null || title.isBlank()) {
            return "";
        }
        return title.toLowerCase()
                .replaceAll("[^a-z0-9\\s]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
