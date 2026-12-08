package uirac;

/** A compile error: a code from docs/language/error-codes.md, a position and, when possible, a help line. */
public record Diag(String code, int line, int col, String message, String help) {
    public static Diag at(String code, Syntax.Pos p, String message) { return new Diag(code, p.line(), p.col(), message, null); }
    public static Diag at(String code, Syntax.Pos p, String message, String help) { return new Diag(code, p.line(), p.col(), message, help); }

    public String render(String file) {
        if (line == 0) return "error[" + code + "]: " + message + (help == null ? "" : "\n  help: " + help);      // a stub or classpath problem: no source position
        return file + ":" + line + ":" + col + ": error[" + code + "]: " + message + (help == null ? "" : "\n  help: " + help);
    }
}
