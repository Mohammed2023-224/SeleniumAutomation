package engine.utils.ExcelHandlers;

import engine.enums.ColumnTypes;
import engine.utils.DataTypes;
import engine.utils.Helpers;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

public class TransformationHelpers {

    // ============================================================
    // 1. TRANSFORMATION PARSING
    // ============================================================

    public static List<DataTypes.Transformation> parseTransformations(
            String configuration) {

        if (configuration == null || configuration.isBlank()) {
            return List.of();
        }

        List<DataTypes.Transformation> transformations =
                new ArrayList<>();

        // Split only at top-level pipes.
        for (String transformationText :
                splitTopLevel(configuration, '|')) {

            String value = transformationText.trim();

            if (value.isEmpty()) {
                throw new IllegalArgumentException(
                        "Empty transformation in: " + configuration
                );
            }

            transformations.add(parseTransformation(value));
        }

        return transformations;
    }

    private static DataTypes.Transformation parseTransformation(
            String text) {

        String value = text.trim();

        int opening = value.indexOf('(');

        String operation;
        String argument = null;

        if (opening == -1) {

            operation = value;

        } else {

            if (!value.endsWith(")")) {
                throw new IllegalArgumentException(
                        "Invalid transformation: " + value
                );
            }

            operation = value.substring(0, opening).trim();

            argument = value.substring(
                    opening + 1,
                    value.length() - 1
            ).trim();

            // Validate nested parentheses.
            splitTopLevel(argument, ',');
        }

        // Allow date.format(...) inside conditional transformations.
        if (!operation.matches("[a-zA-Z]+(\\.[a-zA-Z]+)?")) {
            throw new IllegalArgumentException(
                    "Invalid transformation operation: " + operation
            );
        }

        return new DataTypes.Transformation(
                operation.toLowerCase(Locale.ENGLISH),
                argument
        );
    }

    /**
     * Splits a configuration only when the separator is outside
     * parentheses.
     *
     * Example:
     * when(A=Inactive,setnull)|lowercase
     *
     * Returns:
     * when(A=Inactive,setnull)
     * lowercase
     */
    private static List<String> splitTopLevel(
            String text,
            char separator) {

        List<String> parts = new ArrayList<>();

        int depth = 0;
        int start = 0;

        for (int i = 0; i < text.length(); i++) {

            char current = text.charAt(i);

            if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;

                if (depth < 0) {
                    throw new IllegalArgumentException(
                            "Unexpected closing parenthesis: " + text
                    );
                }
            } else if (current == separator && depth == 0) {

                parts.add(text.substring(start, i).trim());

                start = i + 1;
            }
        }

        if (depth != 0) {
            throw new IllegalArgumentException(
                    "Unbalanced parentheses: " + text
            );
        }

        parts.add(text.substring(start).trim());

        return parts;
    }

    // ============================================================
    // 2. STRING TRANSFORMATIONS
    // ============================================================

    private static String applyStringTransformation(
            String value,
            String operation,
            String argument) {

        return switch (operation) {

            case "trim" ->
                    value.trim();

            case "uppercase" ->
                    value.toUpperCase(Locale.ENGLISH);

            case "lowercase" ->
                    value.toLowerCase(Locale.ENGLISH);

            case "prefix" ->
                    requireArgument(operation, argument) + value;

            case "suffix" ->
                    value + requireArgument(operation, argument);

            case "remove" ->
                    value.replace(
                            requireArgument(operation, argument),
                            ""
                    );

            case "presence" ->
                    value.isBlank() ? "EMPTY" : "HAS_VALUE";

            case "replace" -> {

                String[] arguments =
                        requireArgument(operation, argument)
                                .split(",", 2);

                if (arguments.length != 2) {
                    throw new IllegalArgumentException(
                            "replace requires two arguments: replace(old,new)"
                    );
                }

                yield value.replace(arguments[0], arguments[1]);
            }

            case "removeletters" ->
                    value.replaceAll("[a-zA-Z]", "");

            case "removedigits" ->
                    value.replaceAll("\\d", "");

            case "removespaces" ->
                    value.replaceAll("\\s+", "");

            default ->
                    throw new IllegalArgumentException(
                            "Unsupported STRING operation: " + operation
                    );
        };
    }

    // ============================================================
    // 3. INTEGER TRANSFORMATIONS
    // ============================================================

    private static String applyIntegerTransformation(
            String value,
            String operation,
            String argument) {

        BigInteger number = new BigInteger(value.trim());

        return switch (operation) {

            case "add" ->
                    number.add(
                            new BigInteger(requireArgument(operation, argument))
                    ).toString();

            case "subtract" ->
                    number.subtract(
                            new BigInteger(requireArgument(operation, argument))
                    ).toString();

            case "multiply" ->
                    number.multiply(
                            new BigInteger(requireArgument(operation, argument))
                    ).toString();

            case "divide" ->
                    number.divide(
                            new BigInteger(requireArgument(operation, argument))
                    ).toString();

            case "absolute" ->
                    number.abs().toString();

            default ->
                    throw new IllegalArgumentException(
                            "Unsupported INTEGER operation: " + operation
                    );
        };
    }

    // ============================================================
    // 4. DECIMAL TRANSFORMATIONS
    // ============================================================

    private static String applyDecimalTransformation(
            String value,
            String operation,
            String argument) {

        if ("accountingnegative".equals(operation)) {

            String trimmed = value.trim();

            if (trimmed.startsWith("(") && trimmed.endsWith(")")) {

                String number = trimmed.substring(
                        1,
                        trimmed.length() - 1
                ).trim();

                return new BigDecimal(number)
                        .negate()
                        .stripTrailingZeros()
                        .toPlainString();
            }

            return new BigDecimal(trimmed)
                    .stripTrailingZeros()
                    .toPlainString();
        }

        BigDecimal number = new BigDecimal(value.trim());

        return switch (operation) {

            case "add" ->
                    number.add(
                            new BigDecimal(requireArgument(operation, argument))
                    ).stripTrailingZeros().toPlainString();

            case "subtract" ->
                    number.subtract(
                            new BigDecimal(requireArgument(operation, argument))
                    ).stripTrailingZeros().toPlainString();

            case "multiply" ->
                    number.multiply(
                            new BigDecimal(requireArgument(operation, argument))
                    ).stripTrailingZeros().toPlainString();

            case "divide" -> {

                BigDecimal divisor =
                        new BigDecimal(requireArgument(operation, argument));

                yield number.divide(
                        divisor,
                        10,
                        RoundingMode.HALF_UP
                ).stripTrailingZeros().toPlainString();
            }

            case "round" ->
                    number.setScale(
                            Integer.parseInt(
                                    requireArgument(operation, argument)
                            ),
                            RoundingMode.HALF_UP
                    ).toPlainString();

            default ->
                    throw new IllegalArgumentException(
                            "Unsupported DECIMAL operation: " + operation
                    );
        };
    }

    // ============================================================
    // 5. DATE TRANSFORMATIONS
    // ============================================================

    private static String applyDateTransformation(
            String value,
            String operation,
            String argument) {

        return switch (operation) {

            case "format" ->
                    Helpers.formatDates(
                            requireArgument(operation, argument),
                            value
                    );

            case "adddays" ->
                    Helpers.parseDateForComparison(value)
                            .plusDays(
                                    Long.parseLong(
                                            requireArgument(operation, argument)
                                    )
                            )
                            .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            case "firstdayofmonth" -> {

                String dateValue = value.trim();

                YearMonth yearMonth;

                if (dateValue.matches("\\d{2}-[A-Za-z]{3}")) {

                    // Example: 25-May -> May 2025
                    DateTimeFormatter formatter =
                            DateTimeFormatter.ofPattern(
                                    "yy-MMM",
                                    Locale.ENGLISH
                            );

                    yearMonth = YearMonth.parse(
                            dateValue,
                            formatter
                    );

                } else {

                    // Example: 5/1/25 -> May 1, 2025
                    DateTimeFormatter formatter =
                            DateTimeFormatter.ofPattern(
                                    "M/d/uu",
                                    Locale.ENGLISH
                            );

                    LocalDate date = LocalDate.parse(
                            dateValue,
                            formatter
                    );

                    yearMonth = YearMonth.from(date);
                }

                yield yearMonth.atDay(1)
                        .format(DateTimeFormatter.ISO_LOCAL_DATE);
            }

            case "subtractdays" ->
                    Helpers.parseDateForComparison(value)
                            .minusDays(
                                    Long.parseLong(
                                            requireArgument(operation, argument)
                                    )
                            )
                            .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);

            default ->
                    throw new IllegalArgumentException(
                            "Unsupported DATE operation: " + operation
                    );
        };
    }

    // ============================================================
    // 6. COMMON HELPERS
    // ============================================================

    private static String requireArgument(
            String operation,
            String argument) {

        if (argument == null || argument.isBlank()) {
            throw new IllegalArgumentException(
                    "Operation '" + operation + "' requires an argument"
            );
        }

        return argument;
    }

    public static String describeTransformations(
            DataTypes.SpecialColumnConfig config) {

        if (config == null) {
            return "";
        }

        if (config.transformations() == null
                || config.transformations().isEmpty()) {
            return config.type().name();
        }

        String operations = config.transformations()
                .stream()
                .map(transformation -> {

                    if (transformation.argument() == null
                            || transformation.argument().isBlank()) {
                        return transformation.operation();
                    }

                    return transformation.operation()
                            + "("
                            + transformation.argument()
                            + ")";
                })
                .collect(Collectors.joining("|"));

        return config.type().name() + ":" + operations;
    }

    // ============================================================
    // 7. MAIN TRANSFORMATION METHOD
    // ============================================================

    /**
     * Existing overload retained for compatibility.
     *
     * Use the row-aware overload for conditions referencing
     * another column.
     */
    public static String transformValue(
            String originalValue,
            DataTypes.SpecialColumnConfig config) {

        return transformValue(
                originalValue,
                config,
                null
        );
    }

    /**
     * Enhanced method supporting:
     *
     * - Ordinary transformations
     * - Conditional transformations
     * - Cross-column conditions
     * - Multiple chained transformations
     * - Date operations inside string columns
     * - Actual null assignments
     * - Existing PII transformations
     */
    public static String transformValue(
            String originalValue,
            DataTypes.SpecialColumnConfig config,
            Map<String, String> rowValues) {

        if (config == null
                || config.transformations() == null
                || config.transformations().isEmpty()) {

            return originalValue;
        }

        String result = originalValue;

        for (DataTypes.Transformation transformation
                : config.transformations()) {

            String operation = transformation.operation()
                    .trim()
                    .toLowerCase(Locale.ENGLISH);

            switch (operation) {

                case "when" -> {

                    result = applyConditionalTransformation(
                            result,
                            transformation.argument(),
                            config.type(),
                            rowValues
                    );
                }

                case "setnull" -> {
                    result = null;
                }

                case "piiplain" -> {

                    if (result == null || result.isBlank()) {
                        result = "";
                    } else if (isEncryptedValue(result)) {
                        result = "INVALID_ENCRYPTED";
                    } else {
                        result = "PII";
                    }
                }

                case "piiencrypted" -> {

                    if (result == null || result.isBlank()) {
                        result = "";
                    } else if (isEncryptedValue(result)) {
                        result = "PII";
                    } else {
                        result = "INVALID_PLAIN_TEXT";
                    }

                }


                default -> {

                    // Preserve existing null behavior.
                    if (result == null) {
                        return null;
                    }

                    result = applyTransformation(
                            result,
                            config.type(),
                            transformation
                    );
                }
            }
        }

        return result;
    }

    // ============================================================
    // 8. CONDITIONAL TRANSFORMATIONS
    // ============================================================

    private static String applyConditionalTransformation(
            String currentValue,
            String argument,
            ColumnTypes type,
            Map<String, String> rowValues) {

        String configuration = requireArgument("when", argument);

        List<String> parts = splitTopLevel(configuration, ',');

        if (parts.size() != 2) {
            throw new IllegalArgumentException(
                    "when requires: when(condition,transformation). "
                            + "Received: " + configuration
            );
        }

        String condition = parts.get(0).trim();
        String transformationText = parts.get(1).trim();

        if (condition.isEmpty() || transformationText.isEmpty()) {
            throw new IllegalArgumentException(
                    "Condition and transformation cannot be empty: "
                            + configuration
            );
        }

        boolean conditionMatched = evaluateCondition(
                condition,
                currentValue,
                rowValues
        );

        if (!conditionMatched) {
            return currentValue;
        }

        DataTypes.Transformation nestedTransformation =
                parseTransformation(transformationText);

        return applyConditionalOperation(
                currentValue,
                type,
                nestedTransformation
        );
    }

    // ============================================================
    // 9. CONDITION EVALUATION
    // ============================================================

    private static boolean evaluateCondition(
            String condition,
            String currentValue,
            Map<String, String> rowValues) {

        // Check whether the current value is a date.
        if (condition.equalsIgnoreCase("isdate")) {

            return currentValue != null
                    && !currentValue.isBlank()
                    && Helpers.isDate(currentValue);
        }

        // Check whether the current value is empty.
        if (condition.equalsIgnoreCase("isempty")) {

            return currentValue == null
                    || currentValue.isBlank();
        }

        // Check whether the current value is not empty.
        if (condition.equalsIgnoreCase("isnotempty")) {

            return currentValue != null
                    && !currentValue.isBlank();
        }

        // Cross-column condition.
        // Example: A=Inactive
        int equalsIndex = condition.indexOf('~');

        if (equalsIndex >= 0) {

            String columnName = condition.substring(
                    0,
                    equalsIndex
            ).trim();

            String expectedValue = condition.substring(
                    equalsIndex + 1
            ).trim();

            if (columnName.isEmpty()) {
                throw new IllegalArgumentException(
                        "Missing column name in condition: " + condition
                );
            }

            if (rowValues == null) {
                throw new IllegalArgumentException(
                        "Row values are required for condition: "
                                + condition
                );
            }

            String actualValue = getColumnValue(
                    rowValues,
                    columnName
            );

            return Objects.equals(
                    actualValue == null ? null : actualValue.trim(),
                    expectedValue
            );
        }

        // Same-column condition.
        // Example: when(TBD,setnull)
        return Objects.equals(
                currentValue == null ? null : currentValue.trim(),
                condition
        );
    }

    // ============================================================
    // 10. CROSS-COLUMN VALUE LOOKUP
    // ============================================================

    private static String getColumnValue(
            Map<String, String> rowValues,
            String columnName) {

        // First try exact header matching.
        if (rowValues.containsKey(columnName)) {
            return rowValues.get(columnName);
        }

        // Then try case-insensitive matching.
        String matchedHeader = null;

        for (String header : rowValues.keySet()) {

            if (header != null
                    && header.equalsIgnoreCase(columnName)) {

                if (matchedHeader != null) {
                    throw new IllegalArgumentException(
                            "Ambiguous column reference: " + columnName
                    );
                }

                matchedHeader = header;
            }
        }

        if (matchedHeader != null) {
            return rowValues.get(matchedHeader);
        }

        throw new IllegalArgumentException(
                "Column '" + columnName
                        + "' was not found for conditional transformation. "
                        + "Available columns: " + rowValues.keySet()
        );
    }

    // ============================================================
    // 11. EXECUTE CONDITIONAL OPERATION
    // ============================================================

    private static String applyConditionalOperation(
            String value,
            ColumnTypes type,
            DataTypes.Transformation transformation) {

        String operation = transformation.operation()
                .trim()
                .toLowerCase(Locale.ENGLISH);

        String argument = transformation.argument();

        // Explicit null assignment
        if (operation.equals("setnull")) {
            return null;
        }

        // Preserve null and blank values
        if (value == null || value.isBlank()) {
            return value;
        }

        ColumnTypes operationType = type;
        String actualOperation = operation;

        // Support explicitly typed transformations
        int dotIndex = operation.indexOf('.');

        if (dotIndex >= 0) {

            String typeName = operation.substring(0, dotIndex);
            actualOperation = operation.substring(dotIndex + 1);

            operationType = switch (typeName) {

                case "string" ->
                        ColumnTypes.STRING;

                case "integer" ->
                        ColumnTypes.INTEGER;

                case "decimal" ->
                        ColumnTypes.DECIMAL;

                case "date" ->
                        ColumnTypes.DATE;

                default ->
                        throw new IllegalArgumentException(
                                "Unsupported transformation type: "
                                        + typeName
                        );
            };
        }

        // Execute the transformation using its resolved type
        return applyTransformation(
                value,
                operationType,
                new DataTypes.Transformation(
                        actualOperation,
                        argument
                )
        );
    }

    // ============================================================
    // 12. EXISTING TRANSFORMATION DISPATCHER
    // ============================================================

    public static String applyTransformation(
            String value,
            ColumnTypes type,
            DataTypes.Transformation transformation) {

        String operation = transformation.operation()
                .trim()
                .toLowerCase(Locale.ENGLISH);

        String argument = transformation.argument();

        try {

            return switch (type) {

                case STRING ->
                        applyStringTransformation(
                                value,
                                operation,
                                argument
                        );

                case INTEGER ->
                        applyIntegerTransformation(
                                value,
                                operation,
                                argument
                        );

                case DECIMAL ->
                        applyDecimalTransformation(
                                value,
                                operation,
                                argument
                        );

                case DATE ->
                        applyDateTransformation(
                                value,
                                operation,
                                argument
                        );
            };

        } catch (RuntimeException e) {

            throw new IllegalArgumentException(
                    "Failed to transform value '"
                            + value
                            + "' as "
                            + type
                            + " using "
                            + operation
                            + (argument == null
                            ? ""
                            : "(" + argument + ")"),
                    e
            );
        }
    }

    // ============================================================
    // 13. EXISTING PII VALIDATION
    // ============================================================

    private static boolean isEncryptedValue(String value) {

        if (value == null || value.isBlank()) {
            return false;
        }

        try {

            byte[] decoded =
                    Base64.getDecoder().decode(value.trim());

            return decoded.length >= 8;

        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static boolean isPiiMatch(
            String originalValue1,
            String originalValue2,
            DataTypes.SpecialColumnConfig config1,
            DataTypes.SpecialColumnConfig config2) {

        boolean file1Encrypted =
                hasTransformation(config1, "piiencrypted");

        boolean file2Encrypted =
                hasTransformation(config2, "piiencrypted");

        boolean file1Empty =
                originalValue1 == null || originalValue1.isBlank();

        boolean file2Empty =
                originalValue2 == null || originalValue2.isBlank();

        if (!file1Encrypted && !file2Encrypted) {
            return false;
        }

        if (file1Empty && file2Empty) {
            return true;
        }

        if (file1Encrypted && !file1Empty) {

            if (!isEncryptedValue(originalValue1)) {
                return false;
            }
        }

        if (file2Encrypted && !file2Empty) {

            if (!isEncryptedValue(originalValue2)) {
                return false;
            }
        }

        if (file1Empty && !file2Empty) {
            return file2Encrypted;
        }

        if (file2Empty && !file1Empty) {
            return file1Encrypted;
        }

        return true;
    }

    private static boolean hasTransformation(
            DataTypes.SpecialColumnConfig config,
            String operation) {

        if (config == null || config.transformations() == null) {
            return false;
        }

        return config.transformations()
                .stream()
                .anyMatch(transformation ->
                        transformation.operation()
                                .equalsIgnoreCase(operation)
                );
    }

    // Retained for compatibility with your original class.
    private static boolean isPossiblyEncrypted(String value) {

        if (value == null || value.isBlank()) {
            return false;
        }

        try {

            byte[] decoded =
                    Base64.getDecoder().decode(value.trim());

            return decoded.length >= 8;

        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}