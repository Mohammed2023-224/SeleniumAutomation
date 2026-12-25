package engine.utils.ExcelHandlers;

import java.util.*;

public class EncodingFixTracker {
    public record EncodingFix(
            String file,
            int rowNumber,
            String column,
            String originalValue,
            String correctedValue,
            Map<String, Integer> occurrences
    ) {}

        private final Map<String, EncodingFix> fixes =
                new LinkedHashMap<>();

    public void record(
            String file,
            int rowNumber,
            String column,
            String originalValue,
            String correctedValue) {

        if (Objects.equals(originalValue, correctedValue)) {
            return;
        }

        EncodingNormalizer.NormalizationResult normalization =
                EncodingNormalizer.normalize(originalValue);

        String key = file + "\u0000"
                + rowNumber + "\u0000" + column;

        fixes.putIfAbsent(
                key,
                new EncodingFix(
                        file,
                        rowNumber,
                        column,
                        originalValue,
                        correctedValue,
                        normalization.occurrences()
                )
        );
    }

    public long getOccurrences(
            String file,
            String corruptedSequence) {

        return fixes.values()
                .stream()
                .filter(fix -> fix.file().equals(file))
                .mapToLong(fix ->
                        fix.occurrences().getOrDefault(
                                corruptedSequence,
                                0
                        )
                )
                .sum();
    }

    public long getTotalOccurrences() {

        return fixes.values()
                .stream()
                .flatMap(fix ->
                        fix.occurrences().values().stream()
                )
                .mapToLong(Integer::longValue)
                .sum();
    }

        public List<EncodingFix> getFixes() {
            return new ArrayList<>(fixes.values());
        }

        public long getModifiedRows(String file) {

            return fixes.values()
                    .stream()
                    .filter(fix -> fix.file().equals(file))
                    .map(EncodingFix::rowNumber)
                    .distinct()
                    .count();
        }

        public long getModifiedCells(String file) {

            return fixes.values()
                    .stream()
                    .filter(fix -> fix.file().equals(file))
                    .count();
        }

        public long getTotalModifiedRows() {

            return fixes.values()
                    .stream()
                    .map(fix -> fix.file() + "\u0000" + fix.rowNumber())
                    .distinct()
                    .count();
        }

        public int getTotalModifiedCells() {
            return fixes.size();
        }
    public boolean hasFixes() {
        return !fixes.isEmpty();
    }

    public static String describeEncodingChanges(
            String original,
            String corrected) {

        if (original == null || corrected == null
                || original.equals(corrected)) {
            return "";
        }

        StringBuilder changes = new StringBuilder();

        int max = Math.min(original.length(), corrected.length());

        for (int i = 0; i < max; i++) {

            char before = original.charAt(i);
            char after = corrected.charAt(i);

            if (before != after) {

                if (!changes.isEmpty()) {
                    changes.append("; ");
                }

                changes.append(before)
                        .append(" -> ")
                        .append(after);
            }
        }

        if (original.length() != corrected.length()) {
            changes.append("; Length changed: ")
                    .append(original.length())
                    .append(" -> ")
                    .append(corrected.length());
        }

        return changes.toString();
    }
    public long countOccurrences(
            String file,
            String sequence) {

        if (sequence == null || sequence.isEmpty()) {
            return 0;
        }

        long total = 0;

        for (EncodingFix fix : fixes.values()) {

            if (!fix.file().equals(file)) {
                continue;
            }

            String original = fix.originalValue();

            if (original == null || original.isEmpty()) {
                continue;
            }

            int index = 0;

            while ((index = original.indexOf(sequence, index)) >= 0) {

                total++;

                index += sequence.length();
            }
        }

        return total;
    }
}
