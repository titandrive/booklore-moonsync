package org.booklore.service.moonreader;

import lombok.Builder;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Parses Moon Reader .an annotation files (zlib-compressed).
 * Port of the TypeScript parser from the MoonSync Obsidian plugin.
 */
@Slf4j
@Component
public class MoonReaderAnnotationParser {

    private static final Pattern FILE_EXTENSION_PATTERN =
            Pattern.compile("\\.(epub|mobi|pdf|azw3|fb2|txt)\\.an$", Pattern.CASE_INSENSITIVE);

    @Getter
    @Builder
    public static class MoonReaderHighlight {
        private final int id;
        private final String bookTitle;
        private final String filename;
        private final int chapter;
        private final int position;
        private final int highlightLength;
        private final int highlightColor;
        private final long timestamp;
        private final String note;
        private final String originalText;
    }

    @Getter
    @Builder
    public static class AnnotationFileResult {
        private final String bookTitle;
        private final String author;
        private final List<MoonReaderHighlight> highlights;
    }

    /**
     * Parse a .an annotation file and return structured highlights.
     */
    public AnnotationFileResult parseAnFile(Path anFile) {
        try {
            byte[] compressed = Files.readAllBytes(anFile);
            String decompressed = decompress(compressed);
            if (decompressed == null) {
                return null;
            }

            String fileName = anFile.getFileName().toString();
            String baseName = FILE_EXTENSION_PATTERN.matcher(fileName).replaceFirst("");
            if (baseName.equals(fileName)) {
                baseName = fileName.replaceFirst("\\.an$", "");
            }

            String[] parts = baseName.split(" - ", 2);
            String bookTitle = parts[0].trim();
            String author = parts.length > 1 ? parts[1].trim() : "";

            if (!bookTitle.contains(" ") && bookTitle.contains("_")) {
                bookTitle = bookTitle.replace('_', ' ');
            }
            if (!author.contains(" ") && author.contains("_")) {
                author = author.replace('_', ' ');
            }

            List<MoonReaderHighlight> highlights = parseHighlights(decompressed, bookTitle);

            return AnnotationFileResult.builder()
                    .bookTitle(bookTitle)
                    .author(author)
                    .highlights(highlights)
                    .build();
        } catch (IOException e) {
            log.warn("Failed to read Moon Reader .an file: {}", anFile, e);
            return null;
        }
    }

    private List<MoonReaderHighlight> parseHighlights(String content, String fallbackTitle) {
        List<MoonReaderHighlight> highlights = new ArrayList<>();
        String[] lines = content.split("\n");
        int i = 0;

        // Skip header lines until we hit the first #
        while (i < lines.length && !"#".equals(lines[i])) {
            i++;
        }

        while (i < lines.length) {
            if ("#".equals(lines[i])) {
                i++;
                if (i >= lines.length) break;

                int id = parseIntSafe(lines[i++]);
                String title = i < lines.length ? lines[i++] : "";
                String fullPath = i < lines.length ? lines[i++] : "";
                i++; // skip lower path
                int chapter = i < lines.length ? parseIntSafe(lines[i++]) : 0;
                i++; // skip 0
                int position = i < lines.length ? parseIntSafe(lines[i++]) : 0;
                int length = i < lines.length ? parseIntSafe(lines[i++]) : 0;
                int color = i < lines.length ? parseIntSafe(lines[i++]) : 0;
                long timestamp = i < lines.length ? parseLongSafe(lines[i++]) : 0;

                // Skip empty lines before text
                while (i < lines.length && lines[i].isEmpty()) {
                    i++;
                }

                // Read highlight text and optional note
                String text = "";
                String note = "";

                if (i < lines.length && !"0".equals(lines[i])) {
                    String firstLine = lines[i].replace("<BR>", "\n").trim();
                    i++;

                    if (i < lines.length && !"0".equals(lines[i]) && !lines[i].isEmpty()) {
                        // Two lines: first is note, second is highlight text
                        note = firstLine;
                        text = lines[i].replace("<BR>", "\n").trim();
                        i++;
                    } else {
                        // Only one line: it's the highlight text
                        text = firstLine;
                    }
                }

                // Skip trailing 0s
                while (i < lines.length && ("0".equals(lines[i]) || lines[i].isEmpty())) {
                    i++;
                }

                if (!text.isEmpty()) {
                    String highlightTitle = normalizeBookTitle(title);
                    highlights.add(MoonReaderHighlight.builder()
                            .id(id)
                            .bookTitle(highlightTitle.isEmpty() ? fallbackTitle : highlightTitle)
                            .filename(fullPath)
                            .chapter(chapter)
                            .position(position)
                            .highlightLength(length)
                            .highlightColor(color)
                            .timestamp(timestamp)
                            .note(note)
                            .originalText(text)
                            .build());
                }
            } else {
                i++;
            }
        }

        return highlights;
    }

    /**
     * Convert Moon Reader's ARGB integer color to hex string (e.g. "#FFFF00").
     */
    public static String argbToHex(int argbColor) {
        int r = (argbColor >> 16) & 0xFF;
        int g = (argbColor >> 8) & 0xFF;
        int b = argbColor & 0xFF;
        return String.format("#%02X%02X%02X", r, g, b);
    }

    /**
     * Determine annotation style from ARGB color.
     * Moon Reader uses color to indicate highlight vs underline vs strikethrough.
     */
    public static String determineStyle(int argbColor) {
        // Default to "highlight" - Moon Reader encodes underline/strikethrough
        // as flags in the database but not in .an files
        return "highlight";
    }

    private String decompress(byte[] compressed) {
        try {
            Inflater inflater = new Inflater();
            inflater.setInput(compressed);
            byte[] buffer = new byte[compressed.length * 10];
            int offset = 0;
            while (!inflater.finished()) {
                if (offset >= buffer.length) {
                    byte[] newBuffer = new byte[buffer.length * 2];
                    System.arraycopy(buffer, 0, newBuffer, 0, offset);
                    buffer = newBuffer;
                }
                int count = inflater.inflate(buffer, offset, buffer.length - offset);
                if (count == 0 && inflater.needsInput()) break;
                offset += count;
            }
            inflater.end();
            return new String(buffer, 0, offset, java.nio.charset.StandardCharsets.UTF_8);
        } catch (DataFormatException e) {
            log.debug("Failed to decompress .an file: {}", e.getMessage());
            return null;
        }
    }

    private static String normalizeBookTitle(String title) {
        if (title == null) return "";
        return title.replaceAll("\\.(epub|mobi|pdf|azw3|fb2|txt)$", "").trim();
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long parseLongSafe(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
