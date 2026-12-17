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
        /** The methods and interfaces of the body seen as a class without fields (never registered as a class): the checker reuses the rules of classes for them. Null when the record has neither. */
        ClassSym view;
        RecordSym(Unit unit, Syntax.RecordDecl ast) {
            this.unit = unit; this.ast = ast; this.cls = unit.pkg().replace('.', '/') + (unit.pkg().isEmpty() ? "" : "/") + ast.name();
            if (!ast.ifaces().isEmpty() || !ast.methods().isEmpty())
                this.view = new ClassSym(unit, new Syntax.ClassDecl(ast.pos(), ast.name(), false, null, null, List.of(), List.of(), ast.methods(), false, ast.ifaces()), this);
        }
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

    /** A class: its fields, constructors and methods, resolved by the checker of its file (`superSym` too). */
    public static final class FieldSym {
        final Syntax.FieldDecl ast; final String name; final boolean pub, mutable; ClassSym owner; Ty ty = Ty.Prim.ERROR;
        FieldSym(Syntax.FieldDecl ast, ClassSym owner) { this.ast = ast; this.name = ast.name(); this.pub = ast.pub(); this.mutable = ast.mutable(); this.owner = owner; }
    }
    public static final class CtorSym {
        final Syntax.InitDecl ast; List<Ir.Param> params = List.of();
        CtorSym(Syntax.InitDecl ast) { this.ast = ast; }
    }
    public static final class MethodSym {
        final Syntax.MethodDecl ast; final String name, vis; final boolean override, open; List<Ir.Param> params = List.of(); Ty ret = Ty.Prim.UNIT; ClassSym owner;
        MethodSym(Syntax.MethodDecl ast, ClassSym owner) { this.ast = ast; this.name = ast.name(); this.vis = ast.vis(); this.override = ast.override(); this.open = ast.open(); this.owner = owner; }
        boolean isPrivate() { return vis.equals("private"); }
    }
    public static final class ClassSym {
        final Unit unit; final Syntax.ClassDecl ast; final String cls; final boolean open, iface;
        ClassSym superSym;
        boolean superError;                                    // the superclass was named but could not be used (already reported)
        final List<ClassSym> ifaces = new ArrayList<>();       // the interfaces it names
        final List<FieldSym> fields = new ArrayList<>(); final List<CtorSym> ctors = new ArrayList<>(); final List<MethodSym> methods = new ArrayList<>();
        RecordSym record;                                      // set on the view of a record
        ClassSym(Unit unit, Syntax.ClassDecl ast) { this(unit, ast, null); }
        ClassSym(Unit unit, Syntax.ClassDecl ast, RecordSym record) {
            this.record = record;
            this.unit = unit; this.ast = ast; this.open = ast.open(); this.iface = ast.iface();
            this.cls = unit.pkg().replace('.', '/') + (unit.pkg().isEmpty() ? "" : "/") + ast.name();
            for (Syntax.FieldDecl f : ast.fields()) fields.add(new FieldSym(f, this));
            for (Syntax.InitDecl i : ast.inits()) ctors.add(new CtorSym(i));
            for (Syntax.MethodDecl m : ast.methods()) methods.add(new MethodSym(m, this));
        }
        String superCls() { return superSym != null ? superSym.cls : "java/lang/Object"; }
        FieldSym ownField(String name) { for (FieldSym f : fields) if (f.name.equals(name)) return f; return null; }
        /** The field `name` of this class or of the nearest superclass declaring it. */
        FieldSym field(String name) { for (ClassSym c = this; c != null; c = c.superSym) { FieldSym f = c.ownField(name); if (f != null) return f; } return null; }
        MethodSym ownMethod(String name, int arity) { for (MethodSym m : methods) if (m.name.equals(name) && m.params.size() == arity) return m; return null; }
        /** The method `name/arity` of this class or of the nearest superclass declaring it (private ones of a superclass are not inherited). */
        MethodSym method(String name, int arity) {
            for (ClassSym c = this; c != null; c = c.superSym) { MethodSym m = c.ownMethod(name, arity); if (m != null && (c == this || !m.isPrivate())) return m; }
            return null;
        }
        CtorSym ctor(int arity) { for (CtorSym c : ctors) if (c.params.size() == arity) return c; return null; }
        boolean isSubclassOf(ClassSym o) { for (ClassSym c = this; c != null; c = c.superSym) { if (c == o) return true; if (c.ifaces.contains(o)) return true; } return false; }
        /** Every interface this class implements, its superclasses' included. */
        List<ClassSym> allIfaces() { List<ClassSym> out = new ArrayList<>(); for (ClassSym c = this; c != null; c = c.superSym) for (ClassSym i : c.ifaces) if (!out.contains(i)) out.add(i); return out; }
    }

    private final Map<String, Map<String, ClassSym>> classesByPackage = new HashMap<>();
    private final Map<String, ClassSym> classesByClass = new HashMap<>();
    private final Map<Syntax.ClassDecl, ClassSym> classSymOf = new IdentityHashMap<>();
    ClassSym classOf(String pkg, String name) { var m = classesByPackage.get(pkg); return m == null ? null : m.get(name); }
    ClassSym classByClass(String cls) { return classesByClass.get(cls); }
    ClassSym classSymOf(Syntax.ClassDecl c) { return classSymOf.get(c); }
    Collection<ClassSym> classesOf(String pkg) { var m = classesByPackage.get(pkg); return m == null ? List.of() : m.values(); }

    /** Is class `a` the same as `b`, a subclass of it, or is `b` `Object`? Only the classes of the program are known; others are only equal to themselves. */
    boolean isSubclass(String a, String b) {
        if (a.equals(b) || b.equals("java/lang/Object")) return true;
        ClassSym c = classesByClass.get(a);
        if (c == null && recordsByClass.get(a) != null) c = recordsByClass.get(a).view;       // a record that names interfaces
        return c != null && classesByClass.get(b) != null && c.isSubclassOf(classesByClass.get(b));
    }

    /** The direct superclass of every class the program declares: what the verifier and the frame computation need. */
    Map<String, String> superOf() {
        Map<String, String> m = new HashMap<>();
        for (ClassSym c : classesByClass.values()) m.put(c.cls, c.superCls());
        for (EnumSym e : enumsByClass.values()) { m.put(e.cls, "java/lang/Object"); for (VariantSym v : e.variants) m.put(v.cls, e.cls); }
        for (RecordSym r : recordsByClass.values()) m.put(r.cls, "java/lang/Record");
        return m;
    }

    /** The interfaces each program class names, and which program classes are interfaces: the verifier and the emitter need them. */
    Map<String, List<String>> interfacesOf() {
        Map<String, List<String>> m = new HashMap<>();
        for (ClassSym c : classesByClass.values()) if (!c.ifaces.isEmpty()) {
            List<String> l = new ArrayList<>(c.ifaces.stream().map(i -> i.cls).toList());
            m.put(c.cls, l);
        }
        for (RecordSym r : recordsByClass.values()) if (r.view != null && !r.view.ifaces.isEmpty()) m.put(r.cls, r.view.ifaces.stream().map(i -> i.cls).toList());
        return m;
    }
    Set<String> interfaceNames() { Set<String> s = new HashSet<>(); for (ClassSym c : classesByClass.values()) { if (c.iface) s.add(c.cls); } return s; }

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
                if (s.view != null) classSymOf.put(s.view.ast, s.view);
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
            Map<String, ClassSym> m = classesByPackage.computeIfAbsent(u.pkg(), k -> new LinkedHashMap<>());
            for (Syntax.ClassDecl c : u.ast().classes()) {
                ClassSym s = new ClassSym(u, c);
                classSymOf.put(c, s);
                if (m.containsKey(c.name()) || recordOf(u.pkg(), c.name()) != null || enumOf(u.pkg(), c.name()) != null) {
                    diags.add(Diag.at("U0207", c.pos(), "`" + c.name() + "` is already declared in package `" + u.pkg() + "`").withFile(u.fileName()));
                    continue;
                }
                m.put(c.name(), s);
                classesByClass.put(s.cls, s);
            }
        }
        for (Unit u : units) {
            for (Syntax.Fn fn : u.ast().fns()) {
                ClassSym cl = classOf(u.pkg(), fn.name());
                if (cl != null) diags.add(Diag.at("U0207", fn.pos(), "`" + fn.name() + "` is already declared as a class in package `" + u.pkg() + "`").withFile(u.fileName()));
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
