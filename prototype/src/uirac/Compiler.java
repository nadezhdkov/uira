package uirac;

import java.util.*;

/** One compilation: every source file of the program, parsed, declared, resolved, checked. */
public final class Compiler {
    public record Source(String name, String text) {}
    public record Result(List<Ir.File> files, List<Diag> diags) {}

    private Compiler() {}

    /**
     * A file that does not parse is reported and left out; the others are still checked, so one run shows every mistake it can.
     * Files are processed in the order given and diagnostics are sorted by file, line and column, so the output is deterministic.
     */
    public static Result compile(List<Source> sources, JavaIndex java) {
        Module module = new Module();
        List<Diag> diags = new ArrayList<>();
        for (Source s : sources) {
            try { module.add(s.name(), Parser.parse(s.text())); }
            catch (Parser.ParseError e) { diags.add(e.diag().withFile(s.name())); }
        }
        module.declare();
        diags.addAll(module.diags);
        List<Checker> checkers = new ArrayList<>();
        for (Module.Unit u : module.units) checkers.add(new Checker(java, module, u));
        for (Checker c : checkers) c.prepare();          // imports and signatures of every file first
        List<Ir.File> files = new ArrayList<>();
        for (Checker c : checkers) files.add(c.check());
        for (Checker c : checkers) diags.addAll(c.diags());
        diags.addAll(java.diags);
        List<String> order = sources.stream().map(Source::name).toList();
        diags.sort(Comparator.comparingInt((Diag d) -> d.file() == null ? -1 : order.indexOf(d.file()))
                .thenComparingInt(Diag::line).thenComparingInt(Diag::col).thenComparing(Diag::code));
        return new Result(files, diags);
    }
}
