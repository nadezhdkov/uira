package uirac;

import java.util.*;

/** One compilation: every source file of the program, parsed, declared, resolved, checked. */
public final class Compiler {
    public record Source(String name, String text) {}
    public record Result(List<Ir.File> files, List<Diag> diags, Map<String, String> superOf, Map<String, List<String>> ifaces, Set<String> interfaces) {}

    private Compiler() {}

    /** The names every program sees without importing them and that live in the runtime jar (`uira.rt`): `Error` (ADR 0023). Checked like a file, never emitted. */
    private static final String PRELUDE = "package uira.rt\n\ninterface Error {\n    message() -> String\n    cause() -> ?Error\n}\n";

    /**
     * A file that does not parse is reported and left out; the others are still checked, so one run shows every mistake it can.
     * Files are processed in name order and diagnostics are sorted by file, line and column, so the output is deterministic.
     */
    public static Result compile(List<Source> given, JavaIndex java) {
        // The order the files are handed over in (a build tool, a file system) must not change what is reported or generated: sort by name.
        List<Source> sources = new ArrayList<>(given);
        sources.sort(Comparator.comparing(Source::name));
        Module module = new Module();
        List<Diag> diags = new ArrayList<>();
        module.add("prelude", Parser.parse(PRELUDE));
        Module.Unit prelude = module.units.get(0);
        for (Source s : sources) {
            try { module.add(s.name(), Parser.parse(s.text())); }
            catch (Parser.ParseError e) { diags.add(e.diag().withFile(s.name())); }
        }
        module.declare();
        diags.addAll(module.diags);
        // The class a file becomes must not already exist: the one on the classpath would be hidden, or hide ours (NoSuchMethodError).
        for (Module.Unit u : module.units)
            if (u != prelude && java.find(u.internalName()).isPresent())
                diags.add(new Diag("U0501", 1, 1, "`" + u.fileName() + "` would become the class `" + u.pkg() + "." + u.className() + "`, which already exists on the classpath",
                        "rename the file", u.fileName()));
        for (Module.Unit u : module.units) {
            if (u == prelude) continue;
            for (Syntax.EnumDecl e : u.ast().enums()) {
                Module.EnumSym es = module.enumSymOf(e);
                if (java.find(es.cls).isPresent() || module.units.stream().anyMatch(o -> o.internalName().equals(es.cls)))
                    diags.add(Diag.at("U0501", e.pos(), "enum `" + e.name() + "` would become the class `" + es.cls.replace('/', '.') + "`, which already exists").withFile(u.fileName()));
            }
            for (Syntax.ClassDecl cd : u.ast().classes()) {
                Module.ClassSym cs = module.classSymOf(cd);
                if (java.find(cs.cls).isPresent() || module.units.stream().anyMatch(o -> o.internalName().equals(cs.cls)))
                    diags.add(Diag.at("U0501", cd.pos(), "class `" + cd.name() + "` would become the class `" + cs.cls.replace('/', '.') + "`, which already exists").withFile(u.fileName()));
            }
            for (Syntax.RecordDecl r : u.ast().records()) {
                Module.RecordSym rs = module.recordSymOf(r);
                if (java.find(rs.cls).isPresent() || module.units.stream().anyMatch(o -> o.internalName().equals(rs.cls)))
                    diags.add(Diag.at("U0501", r.pos(), "record `" + r.name() + "` would become the class `" + rs.cls.replace('/', '.') + "`, which already exists").withFile(u.fileName()));
            }
        }
        List<Checker> checkers = new ArrayList<>();
        for (Module.Unit u : module.units) checkers.add(new Checker(java, module, u));
        for (Checker c : checkers) c.prepare();          // imports and signatures of every file first
        List<Ir.File> files = new ArrayList<>();
        for (Checker c : checkers) files.add(c.check());
        files.remove(0);                                  // the prelude is declared, not emitted: the runtime jar holds `uira.rt.Error`
        for (Checker c : checkers) diags.addAll(c.diags());
        // A violation here is a bug of the compiler, reported as an error instead of bytes that fail to verify.
        if (diags.isEmpty())
            for (Ir.File f : files)
                for (String p : IrVerifier.verify(f, module.superOf(), module.interfacesOf(), java::subtype)) diags.add(new Diag("U0999", 0, 0, "internal compiler error: invalid IR: " + p, "this is a bug in uirac, please report it"));
        diags.addAll(java.diags);
        List<String> order = sources.stream().map(Source::name).toList();
        diags.sort(Comparator.comparingInt((Diag d) -> d.file() == null ? -1 : order.indexOf(d.file()))
                .thenComparingInt(Diag::line).thenComparingInt(Diag::col).thenComparing(Diag::code));
        return new Result(files, diags, module.superOf(), module.interfacesOf(), module.interfaceNames());
    }
}
