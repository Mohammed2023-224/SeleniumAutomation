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
            case "removechars" -> {
                String chars = requireArgument(operation, argument);

                String result = value;

                for (int i = 0; i < chars.length(); i++) {
                    result = result.replace(
                            String.valueOf(chars.charAt(i)),
                            ""
                    );
                }

                yield result;
            }

            case "fixencoding" ->  EncodingNormalizer.normalize(value).value();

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
                case "sum", "concat", "concatwith",
                     "copy", "set", "equals", "formula" -> {

                    result = applyRowTransformation(
                            operation,
                            transformation.argument(),
                            rowValues
                    );
                }
                default -> {

                    if (result == null) {
                        return null;
                    }

                    String before = result;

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
                nestedTransformation,
                rowValues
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
            DataTypes.Transformation transformation,
            Map<String, String> rowValues) {

        String operation = transformation.operation()
                .trim()
                .toLowerCase(Locale.ENGLISH);

        String argument = transformation.argument();

        // Actual Java null
        if (operation.equals("setnull")) {
            return null;
        }

        // New row-level transformations
        if (Set.of(
                "sum",
                "concat",
                "concatwith",
                "copy",
                "set",
                "equals",
                "formula"
        ).contains(operation)) {

            return applyRowTransformation(
                    operation,
                    argument,
                    rowValues
            );
        }

        // Preserve null and blank values for ordinary operations
        if (value == null || value.isBlank()) {
            return value;
        }

        ColumnTypes operationType = type;
        String actualOperation = operation;

        // Explicitly typed transformations
        int dotIndex = operation.indexOf('.');

        if (dotIndex >= 0) {

            String typeName = operation.substring(
                    0,
                    dotIndex
            );

            actualOperation = operation.substring(
                    dotIndex + 1
            );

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

    private static String resolveOperand(
            String expression,
            Map<String, String> rowValues) {

        if (rowValues == null) {
            throw new IllegalArgumentException(
                    "Row values are required for cross-column calculations"
            );
        }

        String input = expression.trim();

        if (input.isEmpty()) {
            throw new IllegalArgumentException(
                    "Empty calculation operand"
            );
        }

        // Fixed text: literal(\s-) becomes " -"
        if (input.startsWith("literal(") && input.endsWith(")")) {

            String literal = input.substring(
                    "literal(".length(),
                    input.length() - 1
            );

            return literal.replace("\\s", " ");
        }

        // Transform a column before using it in a calculation.
        // Example: accountingnegative(B)
        int opening = input.indexOf('(');

        if (opening > 0 && input.endsWith(")")) {

            String operation = input.substring(
                    0,
                    opening
            ).trim().toLowerCase(Locale.ENGLISH);

            String columnName = input.substring(
                    opening + 1,
                    input.length() - 1
            ).trim();

            String value = getColumnValue(rowValues, columnName);

            if (value == null || value.isBlank()) {
                return value;
            }

            return switch (operation) {

                case "accountingnegative" ->
                        applyTransformation(
                                value,
                                ColumnTypes.DECIMAL,
                                new DataTypes.Transformation(
                                        "accountingnegative",
                                        null
                                )
                        );

                case "trim" ->
                        value.trim();

                case "uppercase" ->
                        value.toUpperCase(Locale.ENGLISH);

                case "lowercase" ->
                        value.toLowerCase(Locale.ENGLISH);

                case "removespaces" ->
                        value.replaceAll("\\s+", "");

                default ->
                        throw new IllegalArgumentException(
                                "Unsupported operand transformation: "
                                        + operation
                        );
            };
        }

        // Normal column reference
        return getColumnValue(rowValues, input);
    }

    private static BigDecimal resolveNumericOperand(
            String expression,
            Map<String, String> rowValues) {

        String value = resolveOperand(
                expression,
                rowValues
        );

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Empty numeric operand: " + expression
            );
        }

        try {
            return new BigDecimal(value.trim());

        } catch (NumberFormatException e) {

            throw new IllegalArgumentException(
                    "Cannot use value '" + value
                            + "' as a number in expression '"
                            + expression + "'",
                    e
            );
        }
    }

    private static String sumColumns(
            String argument,
            Map<String, String> rowValues) {

        String configuration =
                requireArgument("sum", argument);

        List<String> operands =
                splitTopLevel(configuration, ',');

        if (operands.size() < 2) {
            throw new IllegalArgumentException(
                    "sum requires at least two operands"
            );
        }

        BigDecimal total = BigDecimal.ZERO;

        for (String operand : operands) {

            BigDecimal number = resolveNumericOperand(
                    operand,
                    rowValues
            );

            total = total.add(number);
        }

        return total.stripTrailingZeros()
                .toPlainString();
    }

    private static String concatenateColumns(
            String argument,
            Map<String, String> rowValues) {

        List<String> operands = splitTopLevel(
                requireArgument("concat", argument),
                ','
        );

        if (operands.isEmpty()) {
            throw new IllegalArgumentException(
                    "concat requires at least one operand"
            );
        }

        StringBuilder result = new StringBuilder();

        for (String operand : operands) {

            String value = resolveOperand(
                    operand,
                    rowValues
            );

            if (value != null) {
                result.append(value);
            }
        }

        return result.toString();
    }

    private static String concatenateWithSeparator(
            String argument,
            Map<String, String> rowValues) {

        List<String> operands = splitTopLevel(
                requireArgument("concatwith", argument),
                ','
        );

        if (operands.size() < 3) {
            throw new IllegalArgumentException(
                    "concatwith requires a separator and at least two columns"
            );
        }

        String separator = operands.get(0)
                .replace("\\s", " ");

        List<String> values = new ArrayList<>();

        for (int i = 1; i < operands.size(); i++) {

            String value = resolveOperand(
                    operands.get(i),
                    rowValues
            );

            values.add(value == null ? "" : value);
        }

        return String.join(separator, values);
    }
    private static String copyColumn(
            String argument,
            Map<String, String> rowValues) {

        return resolveOperand(
                requireArgument("copy", argument),
                rowValues
        );
    }

    private static String setValue(
            String argument) {

        return requireArgument("set", argument);
    }

    private static String compareColumnValue(
            String argument,
            Map<String, String> rowValues) {

        List<String> parts = splitTopLevel(
                requireArgument("equals", argument),
                ','
        );

        if (parts.size() != 2) {
            throw new IllegalArgumentException(
                    "equals requires equals(ColumnName,expectedValue)"
            );
        }

        String actualValue = resolveOperand(
                parts.get(0),
                rowValues
        );

        String expectedValue = parts.get(1).trim();

        return String.valueOf(
                Objects.equals(actualValue, expectedValue)
        );
    }

    private static String applyRowTransformation(
            String operation,
            String argument,
            Map<String, String> rowValues) {

        return switch (operation) {

            case "sum" ->
                    sumColumns(argument, rowValues);

            case "concat" ->
                    concatenateColumns(argument, rowValues);

            case "concatwith" ->
                    concatenateWithSeparator(argument, rowValues);

            case "copy" ->
                    copyColumn(argument, rowValues);

            case "set" ->
                    setValue(argument);

            case "equals" ->
                    compareColumnValue(argument, rowValues);
            case "formula" ->
                    evaluateFormula(argument, rowValues);
            default ->
                    throw new IllegalArgumentException(
                            "Unsupported row transformation: "
                                    + operation
                    );
        };
    }

    private static String evaluateFormula(
            String expression,
            Map<String, String> rowValues) {

        if (expression == null || expression.isBlank()) {
            throw new IllegalArgumentException(
                    "Formula cannot be empty"
            );
        }

        if (rowValues == null) {
            throw new IllegalArgumentException(
                    "Row values are required for formula calculations"
            );
        }

        class FormulaParser {

            private final String input = expression;
            private int position = 0;

            private void skipSpaces() {
                while (position < input.length()
                        && Character.isWhitespace(input.charAt(position))) {
                    position++;
                }
            }

            private boolean consume(char expected) {
                skipSpaces();

                if (position < input.length()
                        && input.charAt(position) == expected) {

                    position++;
                    return true;
                }

                return false;
            }

            private BigDecimal parseExpression() {

                BigDecimal result = parseTerm();

                while (true) {

                    if (consume('+')) {
                        result = result.add(parseTerm());

                    } else if (consume('-')) {
                        result = result.subtract(parseTerm());

                    } else {
                        return result;
                    }
                }
            }

            private BigDecimal parseTerm() {

                BigDecimal result = parseFactor();

                while (true) {

                    if (consume('*')) {
                        result = result.multiply(parseFactor());

                    } else if (consume('/')) {

                        BigDecimal divisor = parseFactor();

                        if (divisor.compareTo(BigDecimal.ZERO) == 0) {
                            throw new ArithmeticException(
                                    "Division by zero in formula: " + input
                            );
                        }

                        result = result.divide(
                                divisor,
                                10,
                                RoundingMode.HALF_UP
                        );

                    } else {
                        return result;
                    }
                }
            }

            private BigDecimal parseFactor() {

                skipSpaces();

                if (consume('+')) {
                    return parseFactor();
                }

                if (consume('-')) {
                    return parseFactor().negate();
                }

                // Explicit zero() handling
                if (input.startsWith("zero(", position)) {

                    position += "zero(".length();

                    String columnName = parseColumnReference();

                    if (!consume(')')) {
                        throw new IllegalArgumentException(
                                "Missing ')' after zero() in formula: " + input
                        );
                    }

                    String value = getColumnValue(
                            rowValues,
                            columnName
                    );

                    if (value == null || value.isBlank()) {
                        return BigDecimal.ZERO;
                    }

                    return parseNumericValue(value, columnName);
                }

                if (consume('(')) {

                    BigDecimal result = parseExpression();

                    if (!consume(')')) {
                        throw new IllegalArgumentException(
                                "Missing closing parenthesis in formula: "
                                        + input
                        );
                    }

                    return result;
                }

                return parseValue();
            }

            private String parseColumnReference() {

                skipSpaces();

                if (consume('[')) {

                    int start = position;

                    while (position < input.length()
                            && input.charAt(position) != ']') {
                        position++;
                    }

                    if (position >= input.length()) {
                        throw new IllegalArgumentException(
                                "Missing closing ']' in formula: " + input
                        );
                    }

                    String column = input.substring(
                            start,
                            position
                    ).trim();

                    position++; // Skip ']'

                    if (column.isEmpty()) {
                        throw new IllegalArgumentException(
                                "Empty column reference in formula"
                        );
                    }

                    return column;
                }

                int start = position;

                while (position < input.length()) {

                    char current = input.charAt(position);

                    if (Character.isLetterOrDigit(current)
                            || current == '_') {
                        position++;
                    } else {
                        break;
                    }
                }

                if (start == position) {
                    throw new IllegalArgumentException(
                            "Expected column reference at position "
                                    + position + " in formula: " + input
                    );
                }

                return input.substring(start, position);
            }

            private BigDecimal parseValue() {

                skipSpaces();

                // Bracketed column reference
                if (position < input.length()
                        && input.charAt(position) == '[') {

                    String columnName = parseColumnReference();

                    String value = getColumnValue(
                            rowValues,
                            columnName
                    );

                    if (value == null || value.isBlank()) {
                        throw new IllegalArgumentException(
                                "Empty numeric value for column: "
                                        + columnName
                        );
                    }

                    return parseNumericValue(value, columnName);
                }

                int start = position;

                while (position < input.length()) {

                    char current = input.charAt(position);

                    if (Character.isLetterOrDigit(current)
                            || current == '_'
                            || current == '.') {
                        position++;
                    } else {
                        break;
                    }
                }

                if (start == position) {
                    throw new IllegalArgumentException(
                            "Unexpected character at position "
                                    + position + " in formula: " + input
                    );
                }

                String token = input.substring(start, position);

                // Numeric constant
                try {
                    return new BigDecimal(token);
                } catch (NumberFormatException ignored) {
                    // Column reference
                }

                String value = getColumnValue(
                        rowValues,
                        token
                );

                if (value == null || value.isBlank()) {
                    throw new IllegalArgumentException(
                            "Empty numeric value for column: " + token
                    );
                }

                return parseNumericValue(value, token);
            }

            private BigDecimal parseNumericValue(
                    String value,
                    String columnName) {

                String normalized = value.trim();

                // Accounting negative: (100) -> -100
                if (normalized.startsWith("(")
                        && normalized.endsWith(")")) {

                    normalized = "-"
                            + normalized.substring(
                            1,
                            normalized.length() - 1
                    ).trim();
                }

                try {
                    return new BigDecimal(normalized);

                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException(
                            "Column '" + columnName
                                    + "' contains nonnumeric value '"
                                    + value + "'",
                            e
                    );
                }
            }
        }

        FormulaParser parser = new FormulaParser();

        BigDecimal result = parser.parseExpression();

        parser.skipSpaces();

        if (parser.position != expression.length()) {
            throw new IllegalArgumentException(
                    "Unexpected content in formula at position "
                            + parser.position + ": " + expression
            );
        }

        return result.stripTrailingZeros()
                .toPlainString();
    }

    private static boolean evaluateCondition(
            String condition,
            String currentValue,
            Map<String, String> rowValues) {

        if (condition == null || condition.isBlank()) {
            throw new IllegalArgumentException(
                    "Condition cannot be empty"
            );
        }

        String expression =
                removeOuterConditionParentheses(condition.trim());

        // OR has lower precedence than AND
        List<String> orConditions =
                splitBooleanConditions(expression, "||");

        if (orConditions.size() > 1) {

            for (String part : orConditions) {

                if (evaluateCondition(
                        part,
                        currentValue,
                        rowValues)) {

                    return true;
                }
            }

            return false;
        }

        // AND has higher precedence than OR
        List<String> andConditions =
                splitBooleanConditions(expression, "&&");

        if (andConditions.size() > 1) {

            for (String part : andConditions) {

                if (!evaluateCondition(
                        part,
                        currentValue,
                        rowValues)) {

                    return false;
                }
            }

            return true;
        }

        // Single condition
        return evaluateSingleCondition(
                expression,
                currentValue,
                rowValues
        );
    }
    private static List<String> splitBooleanConditions(
            String expression,
            String operator) {

        List<String> parts = new ArrayList<>();

        int depth = 0;
        int start = 0;

        for (int i = 0; i < expression.length(); i++) {

            char current = expression.charAt(i);

            if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;

                if (depth < 0) {
                    throw new IllegalArgumentException(
                            "Unbalanced condition parentheses: "
                                    + expression
                    );
                }
            }

            if (depth == 0
                    && expression.startsWith(operator, i)) {

                String part = expression.substring(
                        start,
                        i
                ).trim();

                if (part.isEmpty()) {
                    throw new IllegalArgumentException(
                            "Empty condition before " + operator
                    );
                }

                parts.add(part);

                i += operator.length() - 1;
                start = i + 1;
            }
        }

        if (depth != 0) {
            throw new IllegalArgumentException(
                    "Unbalanced condition parentheses: "
                            + expression
            );
        }

        String lastPart = expression.substring(start).trim();

        if (lastPart.isEmpty()) {
            throw new IllegalArgumentException(
                    "Empty condition after " + operator
            );
        }

        parts.add(lastPart);

        return parts;
    }
    private static String removeOuterConditionParentheses(
            String expression) {

        String result = expression.trim();

        while (result.startsWith("(")
                && result.endsWith(")")) {

            int depth = 0;
            boolean wrapsEntireExpression = true;

            for (int i = 0; i < result.length(); i++) {

                char current = result.charAt(i);

                if (current == '(') {
                    depth++;
                } else if (current == ')') {
                    depth--;

                    if (depth < 0) {
                        throw new IllegalArgumentException(
                                "Unbalanced parentheses: " + result
                        );
                    }

                    if (depth == 0
                            && i < result.length() - 1) {

                        wrapsEntireExpression = false;
                        break;
                    }
                }
            }

            if (!wrapsEntireExpression) {
                break;
            }

            if (depth != 0) {
                throw new IllegalArgumentException(
                        "Unbalanced parentheses: " + result
                );
            }

            result = result.substring(
                    1,
                    result.length() - 1
            ).trim();
        }

        return result;
    }
    private static boolean evaluateSingleCondition(
            String condition,
            String currentValue,
            Map<String, String> rowValues) {

        // Current value is a date
        if (condition.equalsIgnoreCase("isdate")) {

            return currentValue != null
                    && !currentValue.isBlank()
                    && Helpers.isDate(currentValue);
        }

        // Current value is empty
        if (condition.equalsIgnoreCase("isempty")) {

            return currentValue == null
                    || currentValue.isBlank();
        }

        // Current value is not empty
        if (condition.equalsIgnoreCase("isnotempty")) {

            return currentValue != null
                    && !currentValue.isBlank();
        }

        // Cross-column equality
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
                        "Missing column name in condition: "
                                + condition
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
                    actualValue == null
                            ? null
                            : actualValue.trim(),
                    expectedValue
            );
        }

        // Same-column equality
        return Objects.equals(
                currentValue == null
                        ? null
                        : currentValue.trim(),
                condition
        );
    }
    private static String fixEncoding(String value) {

        if (value == null || value.isEmpty()) {
            return value;
        }

        String result = value;

        // ============================================================
        // 1. CORRUPTED MULTI-CHARACTER SEQUENCES
        // ============================================================

        Map<String, String> replacements = new LinkedHashMap<>();

        // Quotation marks
        replacements.put("â€œ", "“");
        replacements.put("â€\u009D", "”");
        replacements.put("â€\u009C", "“");
        replacements.put("â€˜", "‘");
        replacements.put("â€™", "’");
        replacements.put("â€’", "’");

        // Dashes
        replacements.put("â€“", "–");
        replacements.put("â€”", "—");
        replacements.put("â€\u0093", "–");
        replacements.put("â€\u0094", "—");

        // Currency
        replacements.put("â‚¬", "€");
        replacements.put("Â£", "£");
        replacements.put("Â¥", "¥");

        // Bullets and symbols
        replacements.put("â€¢", "•");
        replacements.put("â€¦", "…");
        replacements.put("â„¢", "™");
        replacements.put("Â®", "®");
        replacements.put("Â©", "©");
        replacements.put("Â°", "°");
        replacements.put("Â±", "±");

        // Spaces
        replacements.put("Â\u00A0", " ");
        replacements.put("Â ", " ");
        replacements.put("\u00A0", " ");

        // ============================================================
        // 2. APPLY MULTI-CHARACTER REPLACEMENTS FIRST
        // ============================================================

        for (Map.Entry<String, String> entry : replacements.entrySet()) {

            result = result.replace(
                    entry.getKey(),
                    entry.getValue()
            );
        }

        // ============================================================
        // 3. NORMALIZE INDIVIDUAL CHARACTERS
        // ============================================================

        Map<String, String> individualCharacters = new LinkedHashMap<>();

        // Smart quotes
        individualCharacters.put("‘", "'");
        individualCharacters.put("’", "'");
        individualCharacters.put("“", "\"");
        individualCharacters.put("”", "\"");

        // Dashes
        individualCharacters.put("–", "-");
        individualCharacters.put("—", "-");

        // Spaces
        individualCharacters.put("\u00A0", " ");
        individualCharacters.put("\u2007", " ");
        individualCharacters.put("\u202F", " ");

        // Invisible characters
        individualCharacters.put("\u200B", "");
        individualCharacters.put("\uFEFF", "");
// Bullets
        replacements.put("\u00E2\u20AC\u00A2", "•"); // â€¢
        replacements.put("\u00E2\u201A\u00A2", "•"); // â‚¢

// Opening double quotation marks
        replacements.put("\u00E2\u20AC\u0153", "“"); // â€œ
        replacements.put("\u00E2\u20AC\u009C", "“");

// Closing double quotation marks
        replacements.put("\u00E2\u20AC\u009D", "”"); // â€
        replacements.put("\u00E2\u20AC\u009D", "”");

// Opening single quotation marks
        replacements.put("\u00E2\u20AC\u02DC", "‘"); // â€˜
        replacements.put("\u00E2\u20AC\u0098", "‘");

// Closing single quotation marks
        replacements.put("\u00E2\u20AC\u2122", "’"); // â€™
        replacements.put("\u00E2\u20AC\u0099", "’");

// Dashes
        replacements.put("\u00E2\u20AC\u201C", "–"); // â€“
        replacements.put("\u00E2\u20AC\u0093", "–");
        replacements.put("\u00E2\u20AC\u201D", "—"); // â€”
        replacements.put("\u00E2\u20AC\u0094", "—");

// Currency
        replacements.put("\u00E2\u201A\u00AC", "€"); // â‚¬

// Ellipsis
        replacements.put("\u00E2\u20AC\u00A6", "…"); // â€¦
// Opening double quotation mark: â€œ -> “
        replacements.put("\u00E2\u20AC\u0153", "\u201C");

// Closing double quotation mark: â€ -> ”
        replacements.put("\u00E2\u20AC\u009D", "\u201D");

// Corrupted standalone Â
        replacements.put("\u00C2\u00A0", " "); // Â + non-breaking space
        replacements.put("\u00C2 ", " ");      // Â + normal space
        // Corrupted Euro symbol: â‚¬ -> €
        replacements.put("\u00E2\u201A\u00AC", "\u20AC");

// Corrupted non-breaking space: Â  -> normal space
        replacements.put("\u00C2\u00A0", " ");

// Corrupted opening double quote: â€œ -> “
        replacements.put("\u00E2\u20AC\u0153", "\u201C");
        for (Map.Entry<String, String> entry : individualCharacters.entrySet()) {

            result = result.replace(
                    entry.getKey(),
                    entry.getValue()
            );
        }

        // ============================================================
        // 4. REMOVE REMAINING CORRUPTED MARKERS
        // ============================================================

        result = result.replace("\uFFFD", "");
        result = result.replace("\u0080", "");
        result = result.replace("\u009D", "");

        // ============================================================
        // 5. NORMALIZE WHITESPACE
        // ============================================================

        result = result.replaceAll("[ \\t]+", " ");

        return result;
    }

    public static boolean hasFixEncoding(
            DataTypes.SpecialColumnConfig config) {

        if (config == null || config.transformations() == null) {
            return false;
        }

        return config.transformations()
                .stream()
                .anyMatch(transformation ->
                        transformation.operation()
                                .equalsIgnoreCase("fixencoding")
                );
    }
    public static String transformValue(
            String originalValue,
            DataTypes.SpecialColumnConfig config,
            Map<String, String> rowValues,
            EncodingFixTracker tracker,
            String file,
            int rowNumber,
            String column) {

        // Preserve all existing transformation behavior.
        String transformedValue = transformValue(
                originalValue,
                config,
                rowValues
        );

        // Only track columns configured with fixencoding.
        if (tracker != null
                && hasTransformation(config, "fixencoding")
                && !Objects.equals(originalValue, transformedValue)) {

            tracker.record(
                    file,
                    rowNumber,
                    column,
                    originalValue,
                    transformedValue
            );
        }

        return transformedValue;
    }

    private static final Map<String, String> ENCODING_REPLACEMENTS =
            createEncodingReplacements();

    private static Map<String, String> createEncodingReplacements() {

        Map<String, String> replacements = new LinkedHashMap<>();

        // Add ALL your existing encoding replacements here.
        replacements.put("â€¢", "•");
        replacements.put("â€œ", "“");
        replacements.put("â€\u009D", "”");
        replacements.put("â€˜", "‘");
        replacements.put("â€™", "’");
        replacements.put("â€“", "–");
        replacements.put("â€”", "—");
        replacements.put("â‚¬", "€");
        replacements.put("Â\u00A0", " ");
        replacements.put("\u00A0", " ");

        return Collections.unmodifiableMap(replacements);
    }
}