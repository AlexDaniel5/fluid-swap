package fluidswap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * A level file's text, for the level editor. An edit changes only the part of
 * the line it has to, so the comments, the spacing and the order of the file
 * stay as they were written. It never changes: each edit gives a new one,
 * which is what undo goes back to.
 *
 * <p>Lines count from 0 here ({@link LevelFile}'s messages count from 1). A
 * line's words count from 0 too, so word 1 is the first after the keyword.
 */
final class LevelText {

    private final List<String> lines; // split at '\n' only: each keeps a '\r' it has

    private LevelText(List<String> lines) {
        this.lines = List.copyOf(lines);
    }

    static LevelText of(String text) {
        return new LevelText(Arrays.asList(text.split("\n", -1)));
    }

    /** The whole text, just as it would be in the file. */
    String text() {
        return String.join("\n", lines);
    }

    /** Read it as a level; mistakes are thrown as {@link LevelFile.LevelException}, naming {@code source}. */
    LevelFile.Loaded parse(String source) {
        return LevelFile.parse(source, lines);
    }

    int size() {
        return lines.size();
    }

    /** Line {@code i}, without its line ending. */
    String line(int i) {
        String s = lines.get(i);
        return s.endsWith("\r") ? s.substring(0, s.length() - 1) : s;
    }

    /** The keyword line {@code i} starts with, or "" for a comment or an empty line. */
    String keyword(int i) {
        return words(i) == 0 ? "" : word(i, 0).toLowerCase(Locale.ROOT);
    }

    /** The first line with this keyword, or -1. */
    int find(String keyword) {
        for (int i = 0; i < size(); i++) if (keyword(i).equals(keyword)) return i;
        return -1;
    }

    /** How many words line {@code i} has before any comment. */
    int words(int i) {
        String s = uncommented(line(i)).strip();
        return s.isEmpty() ? 0 : s.split("\\s+").length;
    }

    String word(int i, int n) {
        int[] at = span(line(i), n);
        return line(i).substring(at[0], at[1]);
    }

    double number(int i, int n) {
        return Double.parseDouble(word(i, n));
    }

    /** With word {@code n} of line {@code i} changed to a number. A comment after it keeps its column if it can. */
    LevelText withNumber(int i, int n, double value) {
        String s = line(i), now = LevelFile.num(value);
        int[] at = span(s, n);
        int hash = uncommented(s).length();
        String before = s.substring(0, at[0]) + now + s.substring(at[1], hash);
        if (hash == s.length()) return withLine(i, before);
        String kept = before.stripTrailing();
        return withLine(i, kept + " ".repeat(Math.max(1, hash - kept.length())) + s.substring(hash));
    }

    LevelText withLine(int i, String line) {
        List<String> out = new ArrayList<>(lines);
        out.set(i, line + (lines.get(i).endsWith("\r") ? "\r" : ""));
        return new LevelText(out);
    }

    /** With a new line that becomes line {@code i}. */
    LevelText withInserted(int i, String line) {
        List<String> out = new ArrayList<>(lines);
        out.add(i, line + (lines.get(0).endsWith("\r") ? "\r" : ""));
        return new LevelText(out);
    }

    LevelText without(int i) {
        List<String> out = new ArrayList<>(lines);
        out.remove(i);
        return new LevelText(out);
    }

    /** Where a line added at the end goes: after the last one with anything on it. */
    int end() {
        int i = size();
        while (i > 0 && line(i - 1).isBlank()) i--;
        return i;
    }

    private static String uncommented(String s) {
        int hash = s.indexOf('#');
        return hash < 0 ? s : s.substring(0, hash);
    }

    /** Where word {@code n} of {@code s} starts and ends. */
    private static int[] span(String s, int n) {
        String code = uncommented(s);
        int at = 0;
        for (int w = 0; ; w++) {
            while (at < code.length() && Character.isWhitespace(code.charAt(at))) at++;
            int start = at;
            while (at < code.length() && !Character.isWhitespace(code.charAt(at))) at++;
            if (start == at) throw new IndexOutOfBoundsException("no word " + n + " in: " + s);
            if (w == n) return new int[] {start, at};
        }
    }

    @Override public boolean equals(Object o) {
        return o instanceof LevelText t && t.lines.equals(lines);
    }

    @Override public int hashCode() {
        return lines.hashCode();
    }
}
