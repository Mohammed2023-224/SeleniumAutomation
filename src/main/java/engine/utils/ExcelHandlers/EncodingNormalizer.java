package engine.utils.ExcelHandlers;

import java.util.*;

public final class EncodingNormalizer {

    private EncodingNormalizer() {
    }

    // ============================================================
    // 1. UNIFIED ENCODING REPLACEMENT MAP
    // ============================================================

    private static final Map<String, String> REPLACEMENTS =
            createReplacements();

    private static Map<String, String> createReplacements() {

        Map<String, String> replacements = new LinkedHashMap<>();

        // ========================================================
        // CORRUPTED MULTI-CHARACTER SEQUENCES
        // ========================================================

        // Double quotation marks
        replacements.put("\u00E2\u20AC\u0153", "\u201C");
        replacements.put("\u00E2\u20AC\u009C", "\u201C");

        replacements.put("\u00E2\u20AC\u009D", "\u201D");

        // Single quotation marks
        replacements.put("\u00E2\u20AC\u02DC", "\u2018");
        replacements.put("\u00E2\u20AC\u0098", "\u2018");

        replacements.put("\u00E2\u20AC\u2122", "\u2019");
        replacements.put("\u00E2\u20AC\u0099", "\u2019");
        replacements.put("\u00E2\u20AC\u2019", "\u2019");

        // Dashes
        replacements.put("\u00E2\u20AC\u201C", "\u2013");
        replacements.put("\u00E2\u20AC\u0093", "\u2013");

        replacements.put("\u00E2\u20AC\u201D", "\u2014");
        replacements.put("\u00E2\u20AC\u0094", "\u2014");

        // Bullet
        replacements.put("\u00E2\u20AC\u00A2", "\u2022");
        replacements.put("\u00E2\u201A\u00A2", "\u2022");

        // Currency
        replacements.put("\u00E2\u201A\u00AC", "\u20AC");
        replacements.put("\u00C2\u00A3", "\u00A3");
        replacements.put("\u00C2\u00A5", "\u00A5");

        // Symbols
        replacements.put("\u00E2\u20AC\u00A6", "\u2026");
        replacements.put("\u00E2\u201E\u00A2", "\u2122");

        replacements.put("\u00C2\u00AE", "\u00AE");
        replacements.put("\u00C2\u00A9", "\u00A9");
        replacements.put("\u00C2\u00B0", "\u00B0");
        replacements.put("\u00C2\u00B1", "\u00B1");

        // Corrupted spaces
        replacements.put("\u00C2\u00A0", " ");
        replacements.put("\u00C2 ", " ");

        // ========================================================
        // INDIVIDUAL CHARACTER NORMALIZATION
        // ========================================================

        // Quotation marks
        replacements.put("\u2018", "'");
        replacements.put("\u2019", "'");
        replacements.put("\u201C", "\"");
        replacements.put("\u201D", "\"");

        // Dashes
        replacements.put("\u2013", "-");
        replacements.put("\u2014", "-");

        // Spaces
        replacements.put("\u00A0", " ");
        replacements.put("\u2007", " ");
        replacements.put("\u202F", " ");

        // Invisible characters
        replacements.put("\u200B", "");
        replacements.put("\uFEFF", "");

        return Collections.unmodifiableMap(replacements);
    }

    // ============================================================
    // 2. NORMALIZATION RESULT
    // ============================================================

    public record NormalizationResult(
            String value,
            Map<String, Integer> occurrences
    ) {
    }

    // ============================================================
    // 3. APPLY ENCODING FIXES AND COUNT OCCURRENCES
    // ============================================================

    public static NormalizationResult normalize(String value) {

        if (value == null || value.isEmpty()) {
            return new NormalizationResult(
                    value,
                    Collections.emptyMap()
            );
        }

        String result = value;

        Map<String, Integer> occurrences = new LinkedHashMap<>();

        for (Map.Entry<String, String> entry : REPLACEMENTS.entrySet()) {

            String corrupted = entry.getKey();
            String corrected = entry.getValue();

            int count = countOccurrences(result, corrupted);

            if (count == 0) {
                continue;
            }

            result = result.replace(corrupted, corrected);

            occurrences.put(corrupted, count);
        }

        return new NormalizationResult(
                result,
                Collections.unmodifiableMap(occurrences)
        );
    }

    // ============================================================
    // 4. COUNT OCCURRENCES
    // ============================================================

    private static int countOccurrences(
            String value,
            String sequence) {

        if (value == null || sequence == null
                || sequence.isEmpty()) {
            return 0;
        }

        int count = 0;
        int index = 0;

        while ((index = value.indexOf(sequence, index)) >= 0) {
            count++;
            index += sequence.length();
        }

        return count;
    }

    // ============================================================
    // 5. EXPOSE REPLACEMENTS FOR REPORTING
    // ============================================================

    public static Map<String, String> getReplacements() {
        return REPLACEMENTS;
    }
}