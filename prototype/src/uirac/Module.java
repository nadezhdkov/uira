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

    /** A record: its class and its components (resolved by the checker of its file). */
    public static final class RecordSym {
        final Unit unit;
        final Syntax.RecordDecl ast;
        final String cls;
        List<Ir.Param> comps = List.of();
        RecordSym(Unit unit, Syntax.RecordDecl ast) { this.unit = unit; this.ast = ast; this.cls = unit.pkg().replace('.', '/') + (unit.pkg().isEmpty() ? "" : "/") + ast.name(); }
    }

    /** An enum and its variants (components resolved by the checker of its file). */
    public static final class VariantSym {
        final Syntax.Variant ast;
        final String name, cls;
        List<Ir.Param> comps = List.of();
        VariantSym(Syntax.Variant ast, String enumCls) { this.ast = ast; this.name = ast.name(); this.cls = enumCls + "$" + ast.name(); }
    }
    public static final class EnumSym {
        final Unit unit;
        final Syntax.EnumDecl ast;
        final String cls;
        final List<VariantSym> variants = new ArrayList<>();
        EnumSym(Unit unit, Syntax.EnumDecl ast) {
            this.unit = unit; this.ast = ast;
            this.cls = unit.pkg().replace('.', '/') + (unit.pkg().isEmpty() ? "" : "/") + ast.name();
            for (Syntax.Variant v : ast.variants()) variants.add(new VariantSym(v, cls));
        }
        VariantSym variant(String name) { for (VariantSym v : variants) if (v.name.equals(name)) return v; return null; }
    }

    private final Map<String, Map<String, EnumSym>> enumsByPackage = new HashMap<>();
    private final Map<String, EnumSym> enumsByClass = new HashMap<>();
    private final Map<Syntax.EnumDecl, EnumSym> enumSymOf = new IdentityHashMap<>();
    EnumSym enumOf(String pkg, String name) { var m = enumsByPackage.get(pkg); return m == null ? null : m.get(name); }
    EnumSym enumByClass(String cls) { return enumsByClass.get(cls); }
    EnumSym enumSymOf(Syntax.EnumDecl e) { return enumSymOf.get(e); }
    Collection<EnumSym> enumsOf(String pkg) { var m = enumsByPackage.get(pkg); return m == null ? List.of() : m.values(); }

    private final Map<String, Map<String, RecordSym>> recordsByPackage = new HashMap<>();
    private final Map<String, RecordSym> recordsByClass = new HashMap<>();
    private final Map<Syntax.RecordDecl, RecordSym> recordSymOf = new IdentityHashMap<>();
    RecordSym recordOf(String pkg, String name) { var m = recordsByPackage.get(pkg); return m == null ? null : m.get(name); }
    RecordSym recordByClass(String cls) { return recordsByClass.get(cls); }
    RecordSym recordSymOf(Syntax.RecordDecl r) { return recordSymOf.get(r); }
    Collection<RecordSym> recordsOf(String pkg) { var m = recordsByPackage.get(pkg); return m == null ? List.of() : m.values(); }

    final List<Unit> units = new ArrayList<>();
    /** The visible functions of each package: module-internal and `pub` ones. A `private` function is not in here (it is file-local). */
    private final Map<String, Map<String, FnSym>> byPackage = new HashMap<>();
    private final Map<String, Map<String, List<FnSym>>> privates = new HashMap<>();
    private final Map<Syntax.Fn, FnSym> symOf = new IdentityHashMap<>();
    final List<Diag> diags = new ArrayList<>();

    /** Separators are normalized so the same project gives the same classes on every operating system. */
    static String baseName(String fileName) {
        String f = fileName.replace('\\', '/');
        String base = f.substring(f.lastIndexOf('/') + 1);
        return base.contains(".") ? base.substring(0, base.lastIndexOf('.')) : base;
    }

    /** `order_items` is `OrderItemsFile` (ADR 0002). Returns null when the file name cannot make a Java class name. */
    static String fileClassName(String fileName) {
        String base = baseName(fileName);
        StringBuilder b = new StringBuilder();
        boolean up = true;
        for (char c : base.toCharArray()) {
            if (c == '_' || c == '-') { up = true; continue; }
            if (!(b.length() == 0 ? Character.isJavaIdentifierStart(c) : Character.isJavaIdentifierPart(c))) return null;   // `x.y.uira`, `3d.uira`, spaces
            b.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return b.length() == 0 ? null : b + "File";
    }

    /** Adds a parsed file; reports a file name that cannot be a class (U0503) and two files that would become the same class (U0501). */
    void add(String fileName, Syntax.File ast) {
        String cls = fileClassName(fileName);
        if (cls == null) {
            diags.add(new Diag("U0503", 1, 1, "`" + fileName + "` cannot be turned into a class name: use letters, digits, `_` and `-`, and not a leading digit",
                    "rename the file", fileName));
            return;
        }
        Unit u = new Unit(fileName, ast, cls);
        for (Unit o : units)
            if (o.pkg().equals(u.pkg()) && o.className().equals(u.className()))
                diags.add(new Diag("U0501", 1, 1, "`" + fileName + "` and `" + o.fileName() + "` are both the class `" + u.pkg() + "." + u.className() + "`",
                        "rename one of the files", fileName));
        units.add(u);
    }

    /**
     * Declares every top-level function. Rules: a name is declared once per file (U0207); a visible name is declared once per package
     * (U0207, whatever the order of the files); a `private` name is file-local, so it may repeat in other files, and in its own file it
     * hides the visible one of the same name.
     */
    void declare() {
        // Records first: a record's constructor shares the namespace of the functions of its package.
        for (Unit u : units) {
            Map<String, RecordSym> m = recordsByPackage.computeIfAbsent(u.pkg(), k -> new LinkedHashMap<>());
            for (Syntax.RecordDecl r : u.ast().records()) {
                RecordSym s = new RecordSym(u, r);
                recordSymOf.put(r, s);
                RecordSym old = m.get(r.name());
                if (old != null) { diags.add(Diag.at("U0207", r.pos(), "`" + r.name() + "` is already declared in package `" + u.pkg() + "` (" + old.unit.fileName() + ":" + old.ast.pos().line() + ")").withFile(u.fileName())); continue; }
                m.put(r.name(), s);
                recordsByClass.put(s.cls, s);
            }
        }
        for (Unit u : units) {
            Map<String, EnumSym> m = enumsByPackage.computeIfAbsent(u.pkg(), k -> new LinkedHashMap<>());
            for (Syntax.EnumDecl e : u.ast().enums()) {
                EnumSym s = new EnumSym(u, e);
                enumSymOf.put(e, s);
                EnumSym old = m.get(e.name());
                RecordSym rec = recordOf(u.pkg(), e.name());
                if (old != null || rec != null) {
                    diags.add(Diag.at("U0207", e.pos(), "`" + e.name() + "` is already declared in package `" + u.pkg() + "`").withFile(u.fileName()));
                    continue;
                }
                m.put(e.name(), s);
                enumsByClass.put(s.cls, s);
            }
        }
        for (Unit u : units) {
            for (Syntax.Fn fn : u.ast().fns()) {
                EnumSym en = enumOf(u.pkg(), fn.name());
                if (en != null) diags.add(Diag.at("U0207", fn.pos(), "`" + fn.name() + "` is already declared as an enum in package `" + u.pkg() + "`").withFile(u.fileName()));
                RecordSym r = recordOf(u.pkg(), fn.name());
                if (r != null) diags.add(Diag.at("U0207", fn.pos(), "`" + fn.name() + "` is already declared as a record in package `" + u.pkg() + "`").withFile(u.fileName()));
            }
        }
        for (Unit u : units) {
            Map<String, FnSym> visible = byPackage.computeIfAbsent(u.pkg(), k -> new LinkedHashMap<>());
            Set<String> inFile = new HashSet<>();
            for (Syntax.Fn fn : u.ast().fns()) {
                FnSym s = new FnSym(u, fn);
                symOf.put(fn, s);
                if (!inFile.add(fn.name())) {
                    diags.add(Diag.at("U0207", fn.pos(), "`" + fn.name() + "` is already declared in this file").withFile(u.fileName()));
                    continue;
                }
                if (s.isPrivate()) { privates.computeIfAbsent(u.pkg(), k -> new HashMap<>()).computeIfAbsent(fn.name(), k -> new ArrayList<>()).add(s); continue; }
                FnSym old = visible.get(fn.name());
                if (old != null) {
                    diags.add(Diag.at("U0207", fn.pos(), "`" + fn.name() + "` is already declared in package `" + u.pkg() + "` (" + old.unit.fileName() + ":" + old.ast.pos().line() + ")").withFile(u.fileName()));
                    continue;
                }
                visible.put(fn.name(), s);
            }
        }
    }

    boolean hasPackage(String pkg) { return byPackage.containsKey(pkg) || privates.containsKey(pkg); }
    FnSym symOf(Syntax.Fn fn) { return symOf.get(fn); }

    /** The visible (module-internal or `pub`) function `name` of `pkg`, or null. */
    FnSym lookup(String pkg, String name) {
        Map<String, FnSym> m = byPackage.get(pkg);
        return m == null ? null : m.get(name);
    }

    /** A `private` function `name` of `pkg` in some file, to say who owns it when it is used from another; null when there is none. */
    FnSym privateOf(String pkg, String name) {
        Map<String, List<FnSym>> m = privates.get(pkg);
        List<FnSym> l = m == null ? null : m.get(name);
        return l == null ? null : l.get(0);
    }
}
