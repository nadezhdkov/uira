package uirac;

import java.util.*;

/**
 * Everything the compiler knows about the program being compiled, across files: the units, the top-level functions of each package, and
 * their signatures. A module is one compilation (ADR 0004): `pub` and module-internal functions are visible to every file of it,
 * `private` ones only to their own file.
 */
public final class Module {
    /** A source file after parsing. `className` is the file class of ADR 0002: `orders.uira` is `OrdersFile`. */
    public record Unit(String fileName, Syntax.File ast, String className) {
        public String pkg() { return ast.pkg(); }
        public String internalName() { return ast.pkg().replace('.', '/') + "/" + className; }
    }

    /** A top-level function: where it is, what it is called, who may see it, and its signature (filled in by the checker). */
    public static final class FnSym {
        final Unit unit;
        final Syntax.Fn ast;
        Ir.Fn sig;
        FnSym(Unit unit, Syntax.Fn ast) { this.unit = unit; this.ast = ast; }
        boolean isPrivate() { return ast.vis().equals("private"); }
    }

    final List<Unit> units = new ArrayList<>();
    private final Map<String, Map<String, FnSym>> byPackage = new HashMap<>();
    private final Map<Syntax.Fn, FnSym> symOf = new IdentityHashMap<>();
    final List<Diag> diags = new ArrayList<>();

    static String fileClassName(String fileName) {
        String base = fileName.substring(fileName.lastIndexOf('/') + 1);
        base = base.contains(".") ? base.substring(0, base.lastIndexOf('.')) : base;
        StringBuilder b = new StringBuilder();
        boolean up = true;
        for (char c : base.toCharArray()) {                  // `order_items` is `OrderItemsFile`
            if (c == '_' || c == '-') { up = true; continue; }
            b.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return b + "File";
    }

    /** Adds a parsed file; reports two files of one package that would become the same class (U0501). */
    void add(String fileName, Syntax.File ast) {
        Unit u = new Unit(fileName, ast, fileClassName(fileName));
        for (Unit o : units)
            if (o.pkg().equals(u.pkg()) && o.className().equals(u.className()))
                diags.add(new Diag("U0501", 1, 1, "`" + fileName + "` and `" + o.fileName() + "` are both the class `" + u.pkg() + "." + u.className() + "`",
                        "rename one of the files", fileName));
        units.add(u);
    }

    /** Declares every top-level function; a second declaration of a name in a package is U0207 and is not visible to anyone. */
    void declare() {
        for (Unit u : units) {
            Map<String, FnSym> pkg = byPackage.computeIfAbsent(u.pkg(), k -> new LinkedHashMap<>());
            for (Syntax.Fn fn : u.ast().fns()) {
                FnSym s = new FnSym(u, fn);
                symOf.put(fn, s);
                FnSym old = pkg.get(fn.name());
                if (old != null && !(old.isPrivate() && old.unit != u) && !(s.isPrivate() && old.unit != u)) {
                    diags.add(Diag.at("U0207", fn.pos(), "`" + fn.name() + "` is already declared in package `" + u.pkg() + "` (" + old.unit.fileName() + ":" + old.ast.pos().line() + ")").withFile(u.fileName()));
                    continue;
                }
                if (old == null) pkg.put(fn.name(), s);
            }
        }
    }

    boolean hasPackage(String pkg) { return byPackage.containsKey(pkg); }
    FnSym symOf(Syntax.Fn fn) { return symOf.get(fn); }

    /** The function `name` of `pkg`, or null. Visibility is the caller's business. */
    FnSym lookup(String pkg, String name) {
        Map<String, FnSym> m = byPackage.get(pkg);
        return m == null ? null : m.get(name);
    }
}
