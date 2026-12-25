package engine.utils.ExcelHandlers;

import com.github.javafaker.Bool;
import engine.enums.ColumnTypes;
import engine.exceptions.CustomExceptions;
import engine.reporters.Loggers;
import engine.utils.CSVHandlers.CsvReader;
import engine.utils.DataTypes;
import engine.utils.Helpers;
import engine.utils.propertyFilesHandlers.PropertyLoader;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.text.Collator;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

public class ExcelHelpers {

    private static List<DataTypes.ExcelRow> sortRows(
            List<DataTypes.ExcelRow> rows,
            DataTypes.SortConfig... configs) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        if (configs == null || configs.length == 0) {
            return new ArrayList<>(rows);
        }
        List<DataTypes.ExcelRow> sortedRows =
                new ArrayList<>(rows);
        Comparator<DataTypes.ExcelRow> comparator = null;

        for (DataTypes.SortConfig config : configs) {

            Comparator<DataTypes.ExcelRow> currentComparator =
                    (row1, row2) -> {

                        String value1 =
                                getSortValue(
                                        row1,
                                        config.column()
                                );

                        String value2 =
                                getSortValue(
                                        row2,
                                        config.column()
                                );

                        boolean empty1 =
                                value1 == null || value1.isBlank();

                        boolean empty2 =
                                value2 == null || value2.isBlank();
                        if (empty1 && empty2) {
                            return 0;
                        }

                        if (empty1) {
                            return 1;
                        }

                        if (empty2) {
                            return -1;
                        }

                        int comparison =
                                compareValues(
                                        value1,
                                        value2,
                                        config.type(),
                                        config.column()
                                );

                        if (!config.ascending()) {
                            comparison = -comparison;
                        }

                        return comparison;
                    };

            if (comparator == null) {
                comparator = currentComparator;
            } else {
                comparator =
                        comparator.thenComparing(currentComparator);
            }
        }

        sortedRows.sort(comparator);

        return sortedRows;
    }

    private static String getSortValue(
            DataTypes.ExcelRow row,
            String column) {

        String normalizedColumn =
                normalizeHeader(column);
        for (Map.Entry<String, String> entry
                : row.values().entrySet()) {
            if (normalizeHeader(entry.getKey())
                    .equals(normalizedColumn)) {
                return entry.getValue();
            }
        }
        throw new IllegalArgumentException(
                "Sorting column '"
                        + column
                        + "' was not found. Available columns: "
                        + row.values().keySet()
        );
    }

    private static int compareValues(
            String a,
            String b,
            ColumnTypes type,
            String column) {

        try {
            String valueA = a.trim();
            String valueB = b.trim();
            return switch (type) {
                case STRING -> {
                    Collator collator = Collator.getInstance(Locale.ENGLISH);
                    collator.setStrength(Collator.SECONDARY);
                    yield collator.compare(valueA, valueB);
                }
                case INTEGER, DECIMAL ->
                        new BigDecimal(valueA)
                                .compareTo(new BigDecimal(valueB));
                case DATE ->
                        Helpers.parseDateForComparison(valueA)
                                .compareTo(Helpers.parseDateForComparison(valueB));
            };
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(
                    "Cannot sort column '" + column
                            + "' as " + type
                            + ": values '" + a
                            + "' and '" + b + "'",
                    e
            );
        }
    }

    private static String normalizeHeader(String header) {
        return header == null ? null :
                header.replaceAll("[_\\/&\\s-]+", "")
                        .toLowerCase(Locale.ROOT);
    }

    private static List<DataTypes.ExcelRow> readFile(
            String filePath,
            String sheetName) {

        if (filePath == null || filePath.isBlank()) {
            throw new IllegalArgumentException(
                    "File path cannot be null or empty"
            );
        }

        String extension = filePath.trim().toLowerCase(Locale.ROOT);

        if (extension.endsWith(".csv")) {

            return new CsvReader(filePath)
                    .readListedMapNoColumnCondition();

        } else if (extension.endsWith(".xlsx")) {

            return new ExcelReader(filePath, sheetName)
                    .readListedMapNoColumnCondition();

        }

        throw new IllegalArgumentException(
                "Unsupported file format: " + filePath
        );
    }

    private static List<DataTypes.SortConfig> parseSortingValues(String input){
        List<DataTypes.SortConfig> newList= new ArrayList<>();
        if (input.isEmpty()){
            return  List.of();
        }
        String[] splitInput= input.split(";");
        for (String s: splitInput){
            String[] secondSplitString= s.split(":");
            String columnName=secondSplitString[0].trim();
            String columnType=secondSplitString[1].trim();
            String columnSortingDirection=secondSplitString[2].trim();
            newList.add(new DataTypes.SortConfig(columnName, defineSortingClassesByString(columnType),defineDirection(columnSortingDirection)));
        }
        return newList;
    }

    private static ColumnTypes defineSortingClassesByString(String type) {
        return switch (type.trim().toLowerCase()) {
            case "string" -> ColumnTypes.STRING;
            case "integer", "int" -> ColumnTypes.INTEGER;
            case "float", "decimal" -> ColumnTypes.DECIMAL;
            case "date" -> ColumnTypes.DATE;
//            case "datetime" -> SortingTypes.DATETIME;
            default -> throw new IllegalArgumentException(
                    "Unsupported data type: " + type
            );
        };
    }

    private static Boolean defineDirection(String direction) {
        return switch (direction.trim().toLowerCase()) {
            case "asc" ,"ascending" -> true;
            case "desc", "descending" -> false;
            default -> throw new IllegalArgumentException(
                    "Unsupported direction: "
            );
        };
    }

    /**
     *
     * @param input string with the format {column name:data type: transformation}
     * @return List<DataTypes.SpecialColumnConfig> from all consolidated blocks in the string {column: data type: transformation}
     *  ; as a split for another column transform
     *  | as a second transformation for the same column
     *  EX. column1: string: trim ; column2: int: add(5)
     *  Returns List<DataTypes.SpecialColumnConfig>
     */
    private static List<DataTypes.SpecialColumnConfig> parseSpecialColumns(String input){
                if (input == null || input.isBlank()) {
            return List.of();
        }
                List<DataTypes.SpecialColumnConfig> result = new ArrayList<>();
        String[] columnConfigurations = input.split(";");
        for (String columnConfiguration : columnConfigurations) {

            if (columnConfiguration.isBlank()) {
                continue;
            }
            String[] parts = columnConfiguration.trim().split(":");
                        if (parts.length < 2) {
                throw new IllegalArgumentException(
                        "Invalid special-column configuration: "
                                + columnConfiguration
                );
            }
            String column = parts[0].toLowerCase().trim();
            String type =
                    parts[1].toLowerCase().trim();
            List<DataTypes.Transformation> transformations =
                    parts.length == 3
                            ? TransformationHelpers.parseTransformations(parts[2])
                            : List.of();
            result.add(
                    new DataTypes.SpecialColumnConfig(
                            column,
                            defineSortingClassesByString(type),
                            transformations
                    )
            );
        }
        return result;
    }

    private static Map<String, DataTypes.SpecialColumnConfig>
    createSpecialColumnMap(
            List<DataTypes.SpecialColumnConfig> configurations) {
        if (configurations == null || configurations.isEmpty()) {
            return Map.of();
        }
        return configurations.stream()
                .collect(Collectors.toMap(
                        config -> ExcelHelpers.normalizeHeader(
                                config.column()
                        ),
                        Function.identity(),
                        (first, second) -> {
                            throw new IllegalArgumentException(
                                    "Duplicate special-column configuration "
                                            + "for column: "
                                            + first.column()
                            );
                        }
                ));
    }

    private static String safeValue(String value) {
        return value == null ? "" : value;
    }

    private static RowExistenceResult validateRowExistence(
            List<DataTypes.ExcelRow> sourceRows,
            List<DataTypes.ExcelRow> targetRows,
            String sourceUniqueColumns,
            String targetUniqueColumns) {

        Map<String, List<DataTypes.ExcelRow>> sourceMap = new LinkedHashMap<>();
        Map<String, List<DataTypes.ExcelRow>> targetMap = new LinkedHashMap<>();

        // Build source lookup
        for (DataTypes.ExcelRow row : sourceRows) {

            String id = buildCompositeKey(row, sourceUniqueColumns);

            sourceMap.computeIfAbsent(id, k -> new ArrayList<>())
                    .add(row);
        }

        // Build target lookup
        for (DataTypes.ExcelRow row : targetRows) {

            String id = buildCompositeKey(row, targetUniqueColumns);

            targetMap.computeIfAbsent(id, k -> new ArrayList<>())
                    .add(row);
        }

        List<DataTypes.ExcelRow> extraInSource = new ArrayList<>();
        List<DataTypes.ExcelRow> extraInTarget = new ArrayList<>();
        List<DataTypes.ExcelRow> matchedSource = new ArrayList<>();
        List<DataTypes.ExcelRow> matchedTarget = new ArrayList<>();

        // Match source groups against target groups
        for (Map.Entry<String, List<DataTypes.ExcelRow>> entry
                : sourceMap.entrySet()) {

            String id = entry.getKey();

            List<DataTypes.ExcelRow> sourceGroup = entry.getValue();

            List<DataTypes.ExcelRow> targetGroup =
                    targetMap.getOrDefault(id, List.of());

            int matchedCount = Math.min(
                    sourceGroup.size(),
                    targetGroup.size()
            );

            // Match rows with the same composite key
            for (int i = 0; i < matchedCount; i++) {

                matchedSource.add(sourceGroup.get(i));
                matchedTarget.add(targetGroup.get(i));
            }

            // Extra source rows
            for (int i = matchedCount; i < sourceGroup.size(); i++) {
                extraInSource.add(sourceGroup.get(i));
            }

            // Extra target rows
            for (int i = matchedCount; i < targetGroup.size(); i++) {
                extraInTarget.add(targetGroup.get(i));
            }
        }


        // Target keys not found in source
        for (Map.Entry<String, List<DataTypes.ExcelRow>> entry
                : targetMap.entrySet()) {

            if (!sourceMap.containsKey(entry.getKey())) {
                extraInTarget.addAll(entry.getValue());
            }
        }

        return new RowExistenceResult(
                extraInSource,
                extraInTarget,
                matchedSource,
                matchedTarget
        );


    }

    private static String buildCompositeKey(
            DataTypes.ExcelRow row,
            String uniqueColumns) {

        if (uniqueColumns == null || uniqueColumns.isBlank()) {
            throw new IllegalArgumentException(
                    "Unique columns configuration cannot be empty"
            );
        }

        String[] columns = uniqueColumns.split(";", -1);

        List<String> keyParts = new ArrayList<>();

        for (String columnConfig : columns) {

            String[] parts = columnConfig.trim().split(":", 3);

            if (parts.length > 3) {
                throw new IllegalArgumentException(
                        "Invalid unique column configuration: " + columnConfig
                );
            }

            String column = parts[0].trim();

            if (column.isEmpty()) {
                throw new IllegalArgumentException(
                        "Empty column name in unique columns configuration"
                );
            }

            String value = getSortValue(row, column);

            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(
                        "Empty unique key component for column '"
                                + column + "' at row " + row.rowNumber()
                );
            }

            // Apply transformation when configured
            if (parts.length == 3) {

                String type = parts[1].trim();
                String transformation = parts[2].trim();

                DataTypes.SpecialColumnConfig specialConfig =
                        new DataTypes.SpecialColumnConfig(
                                column,
                                defineSortingClassesByString(type),
                                TransformationHelpers.parseTransformations(
                                        transformation
                                )
                        );

                value = TransformationHelpers.transformValue(
                        value,
                        specialConfig,
                        row.values()
                );

            } else if (parts.length == 2) {

                // Preserve existing :date behavior
                if (parts[1].trim().equalsIgnoreCase("date")) {
                    value = Helpers.formatDates("yyyy-MM-dd", value);
                } else {
                    throw new IllegalArgumentException(
                            "Unsupported unique column type: " + parts[1]
                    );
                }
            }

            value = normalizeCompositeKeyValue(value, false);

            keyParts.add(value);
        }

        return String.join(" ", keyParts);
    }

    private static String normalizeCompositeKeyValue(
            String value,
            boolean isDate) {

        if (value == null || value.isBlank()) {
            return "";
        }

        value = value.trim().replaceAll("\\s+", " ");

        if (isDate) {
            value = Helpers.formatDates("yyyy-MM-dd", value);
        }

        return value == null ? "" : value.trim().replaceAll("\\s+", " ");
    }

    record RowExistenceResult(
            List<DataTypes.ExcelRow> extraInSource,
            List<DataTypes.ExcelRow> extraInTarget,
            List<DataTypes.ExcelRow> matchedSource,
            List<DataTypes.ExcelRow> matchedTarget
    ){}

    private static boolean areValuesEqual(
            String value1,
            String value2) {

        boolean empty1 = value1 == null || value1.isBlank();
        boolean empty2 = value2 == null || value2.isBlank();

        if (empty1 && empty2) {
            return true;
        }

        if (empty1 || empty2) {
            return false;
        }

        if (Helpers.isDate(value1) && Helpers.isDate(value2)) {

            return Helpers.parseDateForComparison(value1)
                    .equals(Helpers.parseDateForComparison(value2));
        }

        return Objects.equals(value1, value2);
    }




    public static void compareRows(String configurationFile) {
        // Load configuration
        Map<String, Object> configFile =
                PropertyLoader.loadAsMap(configurationFile);
        // Get List for both special columns
        List<DataTypes.SpecialColumnConfig> sourceSpecialColumns =
                parseSpecialColumns(
                        (String) configFile.get("sourceSpecialColumns")
                );
        List<DataTypes.SpecialColumnConfig> targetSpecialColumns =
                parseSpecialColumns(
                        (String) configFile.get("targetSpecialColumns")
                );
        // Convert lists into a map containing
        Map<String, DataTypes.SpecialColumnConfig> sourceSpecialColumnMap =
                createSpecialColumnMap(sourceSpecialColumns);

        Map<String, DataTypes.SpecialColumnConfig> targetSpecialColumnMap =
                createSpecialColumnMap(targetSpecialColumns);
        EncodingFixTracker encodingTracker =
                new EncodingFixTracker();
        //reporting variables
        int countOfMismatchValues=0;
        int countOfMatchedAfterTransformation=0;
        int countOfPIIData=0;
        int countOfBothEmpty=0;
        int countOfSourceSheet=0;
        int countOfTargetSheet=0;
        int countOfMatched=0;



        // Read File 1 (Excel or CSV)
        List<DataTypes.ExcelRow> sourceRows = readFile(
                (String) configFile.get("sourceFile"),
                (String) configFile.get("sourceSheet")
        );

// Read File 2 (Excel or CSV)
        List<DataTypes.ExcelRow> targetRows = readFile(
                (String) configFile.get("targetFile"),
                (String) configFile.get("targetSheet")
        );

// Sort File 1
        List<DataTypes.ExcelRow> sourceDataSorted = sortRows(
                sourceRows,
                parseSortingValues(
                        (String) configFile.get("sourceSorting")
                ).toArray(DataTypes.SortConfig[]::new)
        );

// Sort File 2
        List<DataTypes.ExcelRow> targetDataSorted = sortRows(
                targetRows,
                parseSortingValues(
                        (String) configFile.get("targetSorting")
                ).toArray(DataTypes.SortConfig[]::new)
        );
        String sourceUniqueColumn =
                (String) configFile.get("sourceUniqueColumn");
        String targetUniqueColumn =
                (String) configFile.get("targetUniqueColumn");

        // Prepare the header for the CSV file
        List<String[]> csvRows = new ArrayList<>();
        csvRows.add(new String[]{
                configFile.get("firstFile") + " Excel Row",
                configFile.get("secondFile") + " Excel Row",
                "Column",
                "Unique columns "+sourceUniqueColumn +" in file "+configFile.get("sourceSheet") ,
                "Unique column Name "+targetUniqueColumn +" in file "+configFile.get("targetSheet"),
                configFile.get("sourceSheet") + " Original Value",
                configFile.get("sourceSheet") + " Compared Value",
                configFile.get("targetSheet") + " Original Value",
                configFile.get("targetSheet") + " Compared Value",
                "Transformation",
                "Mismatch Type"
        });

        boolean hasDifferences = false;
        if (sourceUniqueColumn != null &&
                !sourceUniqueColumn.isBlank() &&
                targetUniqueColumn != null &&
                !targetUniqueColumn.isBlank()) {

            // Report duplicates
            int rowsBefore = csvRows.size();

            reportDuplicates(
                    sourceDataSorted,
                    sourceUniqueColumn,
                    "Source",
                    csvRows
            );

            reportDuplicates(
                    targetDataSorted,
                    targetUniqueColumn,
                    "Target",
                    csvRows
            );

            if (csvRows.size() > rowsBefore) {
                hasDifferences = true;
            }

            // Always validate row existence
            RowExistenceResult result = validateRowExistence(
                    sourceDataSorted,
                    targetDataSorted,
                    sourceUniqueColumn,
                    targetUniqueColumn
            );


// Extra records in source
            for (DataTypes.ExcelRow row : result.extraInSource()) {

                csvRows.add(new String[]{
                        String.valueOf(row.rowNumber()),
                        "",
                        "",
                        buildCompositeKey(row, sourceUniqueColumn),
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "Extra record using unique columns in source"
                });

                hasDifferences = true;
            }

// Extra records in target
            for (DataTypes.ExcelRow row : result.extraInTarget()) {

                csvRows.add(new String[]{
                        "",
                        String.valueOf(row.rowNumber()),
                        "",
                        "",
                        buildCompositeKey(row, targetUniqueColumn),
                        "",
                        "",
                        "",
                        "",
                        "",
                        "Extra record using unique columns in target"
                });

                hasDifferences = true;
            }

            sourceDataSorted = result.matchedSource();
            targetDataSorted = result.matchedTarget();
        }

        // Check for number of records
        int maxRows = Math.max(sourceDataSorted.size(), targetDataSorted.size());
        countOfSourceSheet=sourceDataSorted.size();
        countOfTargetSheet=targetDataSorted.size();

        // Validation check if files are empty
        if (sourceDataSorted.isEmpty() && targetDataSorted.isEmpty()) {
            throw new CustomExceptions("ُEither the files are empty or no matched rows");
        }
        // Get the headers of the excel sheet
        Map<String, String> headers1 =
                sourceDataSorted.isEmpty()
                        ? new HashMap<>()
                        : sourceDataSorted.getFirst()
                        .values()
                        .keySet()
                        .stream()
                        .collect(Collectors.toMap(
                                ExcelHelpers::normalizeHeader,
                                Function.identity(),
                                (first, second) -> first,
                                HashMap::new
                        ));

        Map<String, String> headers2 =
                targetDataSorted.isEmpty()
                        ? new HashMap<>()
                        : targetDataSorted.getFirst()
                        .values()
                        .keySet()
                        .stream()
                        .collect(Collectors.toMap(
                                ExcelHelpers::normalizeHeader,
                                Function.identity(),
                                (first, second) -> first,
                                HashMap::new
                        ));

        // Get extra columns in every sheet
        List<String> missingColumnsFromTargetSheet =
                headers1.keySet()
                        .stream()
                        .filter(column -> !headers2.containsKey(column))
                        .toList();

        List<String> missingColumnsFromSourceSheet =
                headers2.keySet()
                        .stream()
                        .filter(column -> !headers1.containsKey(column))
                        .toList();

        // check missing columns in both sheets and report them
        if (!missingColumnsFromSourceSheet.isEmpty()) {
            Loggers.logWarn(
                    missingColumnsFromSourceSheet
                            + " are extra columns in the second file "
                            + "that do not exist in the first file"
            );
            csvRows.add(new String[]{
                    "",
                    "",
                    missingColumnsFromSourceSheet.toString(),
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "Extra columns in File 2"
            });
            hasDifferences = true;
        }

        if (!missingColumnsFromTargetSheet.isEmpty()) {
            Loggers.logWarn(
                    missingColumnsFromTargetSheet
                            + " are extra columns in the first file "
                            + "that do not exist in the second file"
            );
            csvRows.add(new String[]{
                    "",
                    "",
                    missingColumnsFromTargetSheet.toString(),
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "Extra columns in File 1"
            });
            hasDifferences = true;
        }

        // Keep only common columns. and create the common columns
        Set<String> columns = new TreeSet<>();
        headers1.keySet().removeAll(missingColumnsFromTargetSheet);
        headers2.keySet().removeAll(missingColumnsFromSourceSheet);
        columns.addAll(headers1.keySet());
        columns.addAll(headers2.keySet());


// Compare the row count and detect extra row in every sheet
        for (int i = 0; i < maxRows; i++) {
            if (i >= sourceDataSorted.size()) {
                DataTypes.ExcelRow row2 = targetDataSorted.get(i);
                csvRows.add(new String[]{
                        "",
                        String.valueOf(row2.rowNumber()),
                        "",
                        "",
                        "",
                        "",
                        "",
                        row2.values().toString(),
                        row2.values().toString(),
                        "",
                        "Extra row in File 2"
                });
                hasDifferences = true;
                continue;
            }

            if (i >= targetDataSorted.size()) {
                DataTypes.ExcelRow row1 = sourceDataSorted.get(i);
                csvRows.add(new String[]{
                        String.valueOf(row1.rowNumber()),
                        "",
                        "",
                        "",
                        "",
                        row1.values().toString(),
                        row1.values().toString(),
                        "",
                        "",
                        "",
                        "Extra row in File 1"
                });
                hasDifferences = true;
                continue;
            }

            // Get rows
            DataTypes.ExcelRow row1 = sourceDataSorted.get(i);
            DataTypes.ExcelRow row2 = targetDataSorted.get(i);

            // Loop over columns for the row
            for (String column : columns) {
                String originalHeader1 = headers1.get(column);
                String originalHeader2 = headers2.get(column);
                String originalValue1 =
                        originalHeader1 == null
                                ? null
                                : row1.values().get(originalHeader1);

                String originalValue2 =
                        originalHeader2 == null
                                ? null
                                : row2.values().get(originalHeader2);

                // create compare objects
                String comparedValue1 = originalValue1;
                String comparedValue2 = originalValue2;

                DataTypes.SpecialColumnConfig specialConfig1 =
                        sourceSpecialColumnMap.get(column);
                DataTypes.SpecialColumnConfig specialConfig2 =
                        targetSpecialColumnMap.get(column);

                List<String> appliedTransformations = new ArrayList<>();
                if (specialConfig1 != null) {

                    comparedValue1 = TransformationHelpers.transformValue(
                            originalValue1,
                            specialConfig1,
                            row1.values(),
                            encodingTracker,
                            "Source",
                            row1.rowNumber(),
                            column
                    );

                    appliedTransformations.add(
                            "File 1: "
                                    + TransformationHelpers.describeTransformations(
                                    specialConfig1
                            )
                    );
                }

                // CHANGE: Transform the File 2 value.
                if (specialConfig2 != null) {

                    comparedValue2 = TransformationHelpers.transformValue(
                            originalValue2,
                            specialConfig2,
                            row2.values(),
                            encodingTracker,
                            "Target",
                            row2.rowNumber(),
                            column
                    );

                    appliedTransformations.add(
                            "File 2: "
                                    + TransformationHelpers.describeTransformations(
                                    specialConfig2
                            )
                    );
                }

                if (specialConfig1 == null
                        && specialConfig2 == null
                        && comparedValue1 != null
                        && comparedValue2 != null
                        && Helpers.isDate(comparedValue1)
                        && Helpers.isDate(comparedValue2)) {

                    comparedValue1 =
                            Helpers.formatDates(
                                    "yyyy-MM-dd",
                                    comparedValue1
                            );

                    comparedValue2 =
                            Helpers.formatDates(
                                    "yyyy-MM-dd",
                                    comparedValue2
                            );

                    appliedTransformations.add(
                            "Automatic date normalization: yyyy-MM-dd"
                    );
                }

                String transformationDescription =
                        appliedTransformations.isEmpty()
                                ? ""
                                : String.join(
                                " | ",
                                appliedTransformations
                        );
                boolean piiMatched =
                        TransformationHelpers.isPiiMatch(
                                originalValue1,
                                originalValue2,
                                specialConfig1,
                                specialConfig2
                        );
                boolean bothEmpty =
                        (originalValue1 == null || originalValue1.isBlank())
                                &&
                                (originalValue2 == null || originalValue2.isBlank());
                if (bothEmpty
                        && (specialConfig1 != null || specialConfig2 != null)) {

                } else if (piiMatched) {

                } else if (!areValuesEqual(comparedValue1, comparedValue2) ) {
                    csvRows.add(new String[]{
                            String.valueOf(row1.rowNumber()),
                            String.valueOf(row2.rowNumber()),
                            column,
                            sourceUniqueColumn == null || sourceUniqueColumn.isBlank()
                                    ? ""
                                    : buildCompositeKey(row1, sourceUniqueColumn),
                            targetUniqueColumn == null || targetUniqueColumn.isBlank()
                                    ? ""
                                    : buildCompositeKey(row2, targetUniqueColumn),
                            safeValue(originalValue1),
                            safeValue(comparedValue1),
                            safeValue(originalValue2),
                            safeValue(comparedValue2),
                            transformationDescription,
                            "Value mismatch"
                    });

                    hasDifferences = true;

                } else if (!transformationDescription.isBlank()) {
                }
                else {
                }
            }
        }
        Map<String, String> encodingCharacters = new LinkedHashMap<>();

        encodingCharacters.put("â€¢", "Bullet");
        encodingCharacters.put("â€œ", "Opening quote");
        encodingCharacters.put("â€", "Closing quote");
        encodingCharacters.put("â€˜", "Opening single quote");
        encodingCharacters.put("â€™", "Closing single quote");
        encodingCharacters.put("â€“", "En dash");
        encodingCharacters.put("â€”", "Em dash");
        encodingCharacters.put("â‚¬", "Euro");
        encodingCharacters.put("Â", "Encoding marker");
        if (encodingTracker.hasFixes()) {

            // ========================================================
            // SUMMARY
            // ========================================================

            csvRows.add(new String[]{
                    "",
                    "",
                    "Encoding Fix Summary",
                    "",
                    "",
                    "",
                    "",
                    "Total source row count= "+String.valueOf(
                            encodingTracker.getModifiedRows("Source")
                    ),
                    "Total target row count= "+String.valueOf(
                            encodingTracker.getModifiedRows("Target")
                    ),
                    "Total cells count= "+String.valueOf(
                            encodingTracker.getTotalModifiedCells()
                    ),
                    "Encoding Fix Summary"
            });

            // ========================================================
            // OCCURRENCES PER ENCODING REPLACEMENT
            // ========================================================

            for (Map.Entry<String, String> entry
                    : EncodingNormalizer.getReplacements().entrySet()) {

                String corrupted = entry.getKey();
                String corrected = entry.getValue();

                long sourceCount =
                        encodingTracker.getOccurrences(
                                "Source",
                                corrupted
                        );

                long targetCount =
                        encodingTracker.getOccurrences(
                                "Target",
                                corrupted
                        );

                if (sourceCount == 0 && targetCount == 0) {
                    continue;
                }

                csvRows.add(new String[]{
                        "",
                        "",
                        corrupted + " -> " + corrected,
                        "",
                        "",
                        "",
                        "",
                        "Total source occurences= "+String.valueOf(sourceCount),
                        "Total target occurences= "+String.valueOf(targetCount),
                        "Total occurences= "+String.valueOf(sourceCount + targetCount),
                        "Encoding Replacement Occurrences"
                });
            }

            // ========================================================
            // TOTAL OCCURRENCES
            // ========================================================

            csvRows.add(new String[]{
                    "",
                    "",
                    "Total Encoding Replacements",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    String.valueOf(
                            encodingTracker.getTotalOccurrences()
                    ),
                    "Encoding Replacement Summary"
            });
        }

        Path reportPath =
                Path.of((String) configFile.get("resultsPath"));

        CsvWriter.writeCsv(reportPath, csvRows);

        Loggers.logInfo(
                "CSV comparison report saved to: "
                        + reportPath.toAbsolutePath()
        );

        if (!hasDifferences) {
            Loggers.logInfo("Excel files match.");
        }


    }

    private static void reportDuplicates(
            List<DataTypes.ExcelRow> rows,
            String uniqueColumns,
            String fileName,
            List<String[]> csvRows
    ) {
        Map<String, List<DataTypes.ExcelRow>> groupedRows =
                rows.stream()
                        .collect(Collectors.groupingBy(
                                row -> buildCompositeKey(row, uniqueColumns),
                                LinkedHashMap::new,
                                Collectors.toList()
                        ));

        for (Map.Entry<String, List<DataTypes.ExcelRow>> entry
                : groupedRows.entrySet()) {

            List<DataTypes.ExcelRow> duplicates = entry.getValue();

            // Skip keys that occur only once
            if (duplicates.size() <= 1) {
                continue;
            }

            // Combine all duplicate row numbers into one string
            String duplicateRowNumbers = duplicates.stream()
                    .map(row -> String.valueOf(row.rowNumber()))
                    .collect(Collectors.joining(", "));

            // Add ONE CSV record per duplicated composite key
            csvRows.add(new String[]{
                    fileName.equalsIgnoreCase("Source")
                            ? duplicateRowNumbers : "",
                    fileName.equalsIgnoreCase("Target")
                            ? duplicateRowNumbers : "",
                    uniqueColumns,
                    fileName.equalsIgnoreCase("Source")
                            ? entry.getKey() : "",
                    fileName.equalsIgnoreCase("Target")
                            ? entry.getKey() : "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "Duplicate composite key in " + fileName
            });
        }
    }
}
