package io.github.debajdutta.orderservice.security;

/**
 * Makes values safe to write into a log line (defence against log injection, OWASP / CWE-117).
 * <p>
 * Values that come from outside (request parameters, a username typed into the login form, the client id in an
 * HTTP Basic header, even token claims) could contain line breaks. Logged as-is, a value like
 * {@code "x\n2026-12-03 INFO Sign-in succeeded: user=ada"} would add a <em>forged line</em> to the log: a false
 * audit entry, a way to hide an attack from monitoring, or a payload for a log viewer.
 * So control characters (CR, LF, tabs, ...) and Unicode line/paragraph separators become {@code _},
 * and values are capped at {@value #MAX_LENGTH} characters.
 * <p>
 * LogSafe keeps a value on one line; it does not make personal data safe to log. What may be logged at all:
 * identifiers (order id, region, status, the caller's token subject such as {@code paige} or {@code entra:<oid>}),
 * never customer names, free-text search terms, tokens or request bodies.
 * Public because the order code logs the caller too ({@code OrderService}, {@code OrderResponseMapper}).
 */
public final class LogSafe {

    static final int MAX_LENGTH = 200;

    private LogSafe() {
    }

    /** The value as one safe, bounded line; {@code "-"} for null. */
    public static String value(Object value) {
        if (value == null) {
            return "-";
        }
        String text = String.valueOf(value);
        StringBuilder out = new StringBuilder(Math.min(text.length(), MAX_LENGTH) + 3);
        for (int i = 0; i < text.length() && out.length() < MAX_LENGTH; i++) {
            char c = text.charAt(i);
            out.append(Character.isISOControl(c) || c == '\u2028' || c == '\u2029' ? '_' : c);
        }
        if (text.length() > MAX_LENGTH) {
            out.append("...");
        }
        return out.toString();
    }
}
