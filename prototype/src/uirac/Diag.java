package uirac;

/** A compile error: a code from docs/language/error-codes.md, a position (and the file, once known) and, when possible, a help line. */
public record Diag(String code, int line, int col, String message, String help, String file) {
    public Diag(String code, int line, int col, String message, String help) { this(code, line, col, message, help, null); }

    public static Diag at(String code, Syntax.Pos p, String message) { return new Diag(code, p.line(), p.col(), message, null); }
    public static Diag at(String code, Syntax.Pos p, String message, String help) { return new Diag(code, p.line(), p.col(), message, help); }

    public Diag withFile(String f) { return new Diag(code, line, col, message, help, f); }

    public String render(String defaultFile) {
        String where = file != null ? file : defaultFile;
        String tail = message + (help == null ? "" : "\n  help: " + help);
        if (line == 0) return "error[" + code + "]: " + tail;      // a stub or classpath problem: no source position
        return where + ":" + line + ":" + col + ": error[" + code + "]: " + tail;
    }
}
