package engine.utils.ExcelHandlers;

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

    public static void compareRows(String configurationFile) {
        // Load configuration
        Map<String, Object> configFile =
                PropertyLoader.loadAsMap(configurationFile);
        // Get List for both special columns
        List<DataTypes.SpecialColumnConfig> file1SpecialColumns =
                parseSpecialColumns(
                        (String) configFile.get("file1SpecialColumns")
                );
        List<DataTypes.SpecialColumnConfig> file2SpecialColumns =
                parseSpecialColumns(
                        (String) configFile.get("file2SpecialColumns")
                );
        // Convert lists into a map containing
        Map<String, DataTypes.SpecialColumnConfig> file1SpecialColumnMap =
                createSpecialColumnMap(file1SpecialColumns);

        Map<String, DataTypes.SpecialColumnConfig> file2SpecialColumnMap =
                createSpecialColumnMap(file2SpecialColumns);

        //reporting variables
        int countOfMismatchValues=0;
        int countOfMatchedAfterTransformation=0;
        int countOfPIIData=0;
        int countOfBothEmpty=0;
        int countOfSheet1=0;
        int countOfSheet2=0;
        int countOfMatched=0;



        // Read File 1 (Excel or CSV)
        List<DataTypes.ExcelRow> file1Rows = readFile(
                (String) configFile.get("firstFile"),
                (String) configFile.get("file1Sheet")
        );

// Read File 2 (Excel or CSV)
        List<DataTypes.ExcelRow> file2Rows = readFile(
                (String) configFile.get("secondFile"),
                (String) configFile.get("file2Sheet")
        );

// Sort File 1
        List<DataTypes.ExcelRow> sorted1 = sortRows(
                file1Rows,
                parseSortingValues(
                        (String) configFile.get("file1Sorting")
                ).toArray(DataTypes.SortConfig[]::new)
        );

// Sort File 2
        List<DataTypes.ExcelRow> sorted2 = sortRows(
                file2Rows,
                parseSortingValues(
                        (String) configFile.get("file2Sorting")
                ).toArray(DataTypes.SortConfig[]::new)
        );
        String file1UniqueColumn =
                (String) configFile.get("file1UniqueColumn");
        String file2UniqueColumn =
                (String) configFile.get("file2UniqueColumn");

        // Prepare the header for the CSV file
        List<String[]> csvRows = new ArrayList<>();
        csvRows.add(new String[]{
                configFile.get("firstFile") + " Excel Row",
                configFile.get("secondFile") + " Excel Row",
                "Column",
                "Unique columns "+file1UniqueColumn +" in file "+configFile.get("file1Sheet") ,
                "Unique column Name "+file2UniqueColumn +" in file "+configFile.get("file2Sheet"),
                configFile.get("file1Sheet") + " Original Value",
                configFile.get("file1Sheet") + " Compared Value",
                configFile.get("file2Sheet") + " Original Value",
                configFile.get("file2Sheet") + " Compared Value",
                "Transformation",
                "Mismatch Type"
        });

        boolean hasDifferences = false;
        if (file1UniqueColumn != null &&
                !file1UniqueColumn.isBlank() &&
                file2UniqueColumn != null &&
                !file2UniqueColumn.isBlank()) {

            RowExistenceResult result = validateRowExistence(
                    sorted1,
                    sorted2,
                    file1UniqueColumn,
                    file2UniqueColumn
            );


// Extra records in File 1
            if (!result.extraInFile1().isEmpty()) {

                csvRows.add(new String[]{
                        result.extraInFile1().stream()
                                .map(row -> buildCompositeKey(row, file1UniqueColumn))
                                .collect(Collectors.joining(", ")),
                        "", "", "", "", "", "", "",
                        "Extra record using unique columns in file1"
                });
                hasDifferences = true;

            }

// Extra records in File 2
            if (!result.extraInFile2().isEmpty()) {

                csvRows.add(new String[]{
                        result.extraInFile2().stream()
                                .map(row -> buildCompositeKey(row, file2UniqueColumn))
                                .collect(Collectors.joining(", ")),
                        "", "", "", "", "", "", "",
                        "Extra record using unique columns  in file2"
                });
                hasDifferences = true;
            }

            sorted1 = result.matchedFile1();
            sorted2 = result.matchedFile2();
        }

        // Check for number of records
        int maxRows = Math.max(sorted1.size(), sorted2.size());
        countOfSheet1=sorted1.size();
        countOfSheet2=sorted2.size();

        // Validation check if files are empty
        if (sorted1.isEmpty() && sorted2.isEmpty()) {
            throw new CustomExceptions("ُEither the files are empty or no matched rows");
        }
        // Get the headers of the excel sheet
        Map<String, String> headers1 =
                sorted1.isEmpty()
                        ? new HashMap<>()
                        : sorted1.getFirst()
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
                sorted2.isEmpty()
                        ? new HashMap<>()
                        : sorted2.getFirst()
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
        List<String> missingColumnsFromSheet2 =
                headers1.keySet()
                        .stream()
                        .filter(column -> !headers2.containsKey(column))
                        .toList();

        List<String> missingColumnsFromSheet1 =
                headers2.keySet()
                        .stream()
                        .filter(column -> !headers1.containsKey(column))
                        .toList();

        // check missing columns in both sheets and report them
        if (!missingColumnsFromSheet1.isEmpty()) {
            Loggers.logWarn(
                    missingColumnsFromSheet1
                            + " are extra columns in the second file "
                            + "that do not exist in the first file"
            );
            csvRows.add(new String[]{
                    "",
                    "",
                    missingColumnsFromSheet1.toString(),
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

        if (!missingColumnsFromSheet2.isEmpty()) {
            Loggers.logWarn(
                    missingColumnsFromSheet2
                            + " are extra columns in the first file "
                            + "that do not exist in the second file"
            );
            csvRows.add(new String[]{
                    "",
                    "",
                    missingColumnsFromSheet2.toString(),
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
        headers1.keySet().removeAll(missingColumnsFromSheet2);
        headers2.keySet().removeAll(missingColumnsFromSheet1);
        columns.addAll(headers1.keySet());
        columns.addAll(headers2.keySet());


// Compare the row count and detect extra row in every sheet
        for (int i = 0; i < maxRows; i++) {
            if (i >= sorted1.size()) {
                DataTypes.ExcelRow row2 = sorted2.get(i);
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

            if (i >= sorted2.size()) {
                DataTypes.ExcelRow row1 = sorted1.get(i);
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
            DataTypes.ExcelRow row1 = sorted1.get(i);
            DataTypes.ExcelRow row2 = sorted2.get(i);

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

                // create special configs
                DataTypes.SpecialColumnConfig specialConfig1 =
                        file1SpecialColumnMap.get(column);
                DataTypes.SpecialColumnConfig specialConfig2 =
                        file2SpecialColumnMap.get(column);

                List<String> appliedTransformations = new ArrayList<>();
                if (specialConfig1 != null) {

                    comparedValue1 = TransformationHelpers.transformValue(
                            originalValue1,
                            specialConfig1,
                            row1.values()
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
                            row2.values()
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
                            file1UniqueColumn == null || file1UniqueColumn.isBlank()
                                    ? ""
                                    : buildCompositeKey(row1, file1UniqueColumn),
                            file2UniqueColumn == null || file2UniqueColumn.isBlank()
                                    ? ""
                                    : buildCompositeKey(row2, file2UniqueColumn),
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
            List<DataTypes.ExcelRow> file1Rows,
            List<DataTypes.ExcelRow> file2Rows,
            String file1UniqueColumns,
            String file2UniqueColumns) {

        Map<String, DataTypes.ExcelRow> file1Map = new LinkedHashMap<>();
        Map<String, DataTypes.ExcelRow> file2Map = new LinkedHashMap<>();

        // Build File 1 lookup
        for (DataTypes.ExcelRow row : file1Rows) {

            String id = buildCompositeKey(row, file1UniqueColumns);

            if (id.isBlank()) {
                throw new IllegalArgumentException(
                        "Empty unique columns in File 1 at row " + row.rowNumber()
                );
            }
            DataTypes.ExcelRow existingRow =
                    file1Map.putIfAbsent(id, row);

            if (existingRow != null) {
                throw new IllegalArgumentException(
                        "Duplicate composite unique key '" + id
                                + "' in File 1. First occurrence at row "
                                + existingRow.rowNumber()
                                + ", duplicate at row "
                                + row.rowNumber()
                );
            }
        }

        // Build File 2 lookup
        for (DataTypes.ExcelRow row : file2Rows) {

            String id = buildCompositeKey(row, file2UniqueColumns);

            if (id.isBlank()) {
                throw new IllegalArgumentException(
                        "Empty unique columns in File 2 at row " + row.rowNumber()
                );
            }

            DataTypes.ExcelRow existingRow =
                    file1Map.putIfAbsent(id, row);

            if (existingRow != null) {
                throw new IllegalArgumentException(
                        "Duplicate composite unique key '" + id
                                + "' in File 2. First occurrence at row "
                                + existingRow.rowNumber()
                                + ", duplicate at row "
                                + row.rowNumber()
                );
            }
        }

        List<DataTypes.ExcelRow> extraInFile1 = new ArrayList<>();
        List<DataTypes.ExcelRow> extraInFile2 = new ArrayList<>();

        List<DataTypes.ExcelRow> matchedFile1 = new ArrayList<>();
        List<DataTypes.ExcelRow> matchedFile2 = new ArrayList<>();

        // Check File 1 against File 2
        for (Map.Entry<String, DataTypes.ExcelRow> entry : file1Map.entrySet()) {

            String id = entry.getKey();

            DataTypes.ExcelRow file2Row = file2Map.get(id);

            if (file2Row == null) {
                extraInFile1.add(entry.getValue());
            } else {
                matchedFile1.add(entry.getValue());
                matchedFile2.add(file2Row);
            }
        }

        // Check File 2 against File 1
        for (Map.Entry<String, DataTypes.ExcelRow> entry : file2Map.entrySet()) {

            if (!file1Map.containsKey(entry.getKey())) {
                extraInFile2.add(entry.getValue());
            }
        }

        return new RowExistenceResult(
                extraInFile1,
                extraInFile2,
                matchedFile1,
                matchedFile2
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

            String[] parts = columnConfig.trim().split(":", -1);

            if (parts.length > 2) {
                throw new IllegalArgumentException(
                        "Invalid unique column configuration: " + columnConfig
                );
            }

            String column = parts[0].trim();

            boolean isDate = parts.length == 2
                    && parts[1].trim().equalsIgnoreCase("date");

            if (column.isEmpty()) {
                throw new IllegalArgumentException(
                        "Empty column name in unique columns configuration "
                );
            }

            if (parts.length == 2 && !isDate) {
                throw new IllegalArgumentException(
                        "Unsupported unique column type: " + parts[1]
                );
            }

            String value = getSortValue(row, column);

            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(
                        "Empty unique key component for column '"
                                + column + "' at row " + row.rowNumber()
                );
            }
            value = normalizeCompositeKeyValue(value, isDate);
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
            List<DataTypes.ExcelRow> extraInFile1,
            List<DataTypes.ExcelRow> extraInFile2,
            List<DataTypes.ExcelRow> matchedFile1,
            List<DataTypes.ExcelRow> matchedFile2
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



}
