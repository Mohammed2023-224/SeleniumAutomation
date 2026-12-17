package engine.utils.CSVHandlers;

import engine.utils.DataTypes;
import engine.reporters.Loggers;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

public class CsvReader {

    private final String filePath;

    public CsvReader(String filePath) {
        this.filePath = filePath;
    }

    public List<DataTypes.ExcelRow> readListedMapNoColumnCondition() {

        List<DataTypes.ExcelRow> rows = new ArrayList<>();

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(false)
                .get();

        try (
                Reader reader = Files.newBufferedReader(
                        Path.of(filePath),
                        StandardCharsets.UTF_8
                );

                CSVParser parser = format.parse(reader)
        ) {

            List<String> headers = parser.getHeaderNames();

            if (headers.isEmpty()) {
                throw new IllegalArgumentException(
                        "CSV file has no headers: " + filePath
                );
            }

            // Prevent duplicate headers from overwriting values
            Set<String> uniqueHeaders = new HashSet<>();

            for (String header : headers) {

                if (header == null || header.isBlank()) {
                    throw new IllegalArgumentException(
                            "Empty column header in CSV file: " + filePath
                    );
                }

                if (!uniqueHeaders.add(header)) {
                    throw new IllegalArgumentException(
                            "Duplicate column header: " + header
                    );
                }
            }

            for (CSVRecord record : parser) {

                LinkedHashMap<String, String> row =
                        new LinkedHashMap<>();

                boolean hasData = false;

                for (int j = 0; j < headers.size(); j++) {

                    String currentKey = headers.get(j);

                    String currentValue = j < record.size()
                            ? record.get(j)
                            : "";

                    if (currentValue == null) {
                        currentValue = "";
                    }

                    currentValue = currentValue.trim();

                    if (!currentValue.isEmpty()) {
                        hasData = true;
                    }

                    row.put(currentKey, currentValue);
                }

                // Skip completely empty rows
                if (hasData) {

                    rows.add(
                            new DataTypes.ExcelRow(
                                    Math.toIntExact(
                                            record.getRecordNumber() + 1
                                    ),
                                    row
                            )
                    );
                }
            }

            Loggers.logInfo(
                    "CSV file loaded successfully: " + filePath
                            + " | Records: " + rows.size()
            );

        } catch (Exception e) {

            Loggers.logError(
                    "Failed to read CSV file: "
                            + filePath + " " + e
            );

            throw new RuntimeException(
                    "Failed to read CSV file: " + filePath,
                    e
            );
        }

        return rows;
    }
}