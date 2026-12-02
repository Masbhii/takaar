package dev.takar.inventory.domain;

/**
 * Pure RFC 4180 CSV cell/row formatter with OWASP CSV Formula Injection protection for untrusted text fields.
 */
public final class CsvFormatter {

    private CsvFormatter() {}

    /**
     * Formats an untrusted text cell: neutralizes leading formula trigger characters
     * ({@code =}, {@code +}, {@code -}, {@code @}, tab, CR) with a leading apostrophe,
     * then applies RFC 4180 quoting if needed.
     */
    public static String text(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        char first = raw.charAt(0);
        String safe = (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r')
                ? "'" + raw
                : raw;
        return quoteIfNeeded(safe);
    }

    /** Formats a trusted non-text value (numbers, enums, booleans, ISO timestamps) with RFC 4180 quoting only. */
    public static String raw(Object value) {
        return value == null ? "" : quoteIfNeeded(value.toString());
    }

    /** Joins pre-formatted cells with commas and ends the line with CRLF per RFC 4180. */
    public static String row(String... cells) {
        return String.join(",", cells) + "\r\n";
    }

    private static String quoteIfNeeded(String value) {
        boolean needsQuotes = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ',' || c == '"' || c == '\n' || c == '\r') {
                needsQuotes = true;
                break;
            }
        }
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
