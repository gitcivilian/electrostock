package com.electrostock.reporting.service;

import java.util.List;

/**
 * Formats RFC 4180 CSV rows with spreadsheet formula-injection protection for text cells.
 */
public final class CsvExportHelper {

    private CsvExportHelper() {
    }

    public static String toCsv(List<String> headers, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder();
        appendRow(sb, headers.stream().map(h -> (Object) h).toList());
        for (List<Object> row : rows) {
            appendRow(sb, row);
        }
        return sb.toString();
    }

    private static void appendRow(StringBuilder sb, List<Object> values) {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escapeCell(values.get(i)));
        }
        sb.append("\r\n");
    }

    private static String escapeCell(Object rawValue) {
        if (rawValue == null) {
            return "";
        }
        if (rawValue instanceof Number || rawValue instanceof Boolean) {
            return rawValue.toString();
        }

        String text = rawValue.toString();
        if (!text.isEmpty()) {
            char first = text.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                text = "'" + text;
            }
        }

        boolean needsQuotes = text.indexOf(',') >= 0
            || text.indexOf('"') >= 0
            || text.indexOf('\n') >= 0
            || text.indexOf('\r') >= 0;

        if (!needsQuotes) {
            return text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }
}
