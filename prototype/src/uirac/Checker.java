package uirac;

import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.util.*;
import uirac.Syntax.*;

/**
 * Names, types and nullness. The rules checked here are the ones the round trip must prove (ADR 0001):
 * a `?T` is never used as a `T`, a member is never read from a `?T`, and the result of a Java call is `?T` unless a stub says
 * otherwise. `if x == null { return ... }` narrows `x` to `T` afterwards (flow typing, local variables only).
 */
public final class Checker {
    private final JavaIndex java;
    private final List<Diag> diags = new ArrayList<>();
    private final Map<String, String> classes = new HashMap<>();          // simple name -> internal name
    private final Module module;
    private final Module.Unit unit;
    private final Map<String, Module.FnSym> imported = new HashMap<>();   // Uira functions brought in by `import`
    private String pkg, fileClass;

    /** The variables in scope with their current type (narrowing replaces the entry) and slot. */
    private static final class Env {
        final Map<String, Ty> types = new HashMap<>();
        final Map<String, Integer> slots = new HashMap<>();
        final Map<String, Ty> declared = new HashMap<>();   // the type a name was declared with; `types` may hold a narrower one
        final Set<String> mutable = new HashSet<>();        // the `var`s
        final Set<String> uninit = new HashSet<>();         // `var x T` not yet assigned on every path to here
        int next;
        Env copy() {
            Env e = new Env();
            e.types.putAll(types); e.slots.putAll(slots); e.declared.putAll(declared); e.mutable.addAll(mutable); e.uninit.addAll(uninit); e.next = next;
            return e;
        }
    }

    private final Ir.Annotations notes = new Ir.Annotations();      // what the declarations of this file carry (ADR 0012)

    private static final Set<String> DECLARATION_TARGETS = Set.of("TYPE", "FIELD", "METHOD", "PARAMETER", "CONSTRUCTOR", "LOCAL_VARIABLE", "ANNOTATION_TYPE", "PACKAGE", "MODULE", "RECORD_COMPONENT");

    private record Resolved(Syntax.Annot ast, Ir.Annot ir, Set<String> targets) {}

    /** The class a written annotation name stands for (`@Tag` through imports, `@java.lang.Deprecated` in full, `@Deprecated` from `java.lang`), or null after reporting. */
    private String annotationClass(Syntax.Annot a) {
        String name = a.name();
        if (name.equals("uira.compiler") || name.startsWith("uira.compiler.")) { report(Diag.at("U0901", a.pos(), "compiler attributes (`@" + name + "`) are not supported yet")); return null; }
        String cls;
        if (name.contains(".")) cls = qualifiedClass(name);
        else if (classes.get(name) != null) cls = classes.get(name);
        else cls = "java/lang/" + name;
        if (module.classByClass(cls) != null || module.recordByClass(cls) != null || module.enumByClass(cls) != null) {
            report(Diag.at("U0234", a.pos(), "`" + name + "` is a type of this program, not an annotation", "annotation types are written in Java for now"));
            return null;
        }
        if (java.find(cls).isEmpty()) { report(Diag.at("U0201", a.pos(), "unknown annotation `@" + name + "`", "import it with `import some.package." + name + "`")); return null; }
        if (!accessible(cls)) { report(Diag.at("U0234", a.pos(), "`@" + name + "` is not public and cannot be used from package `" + pkg + "`")); return null; }
        return cls;
    }

    /** The class a written type name stands for: an imported or declared one, `Outer.Inner` of a Java class, or a fully qualified one; null when unknown. */
    private String classNamed(String name) {
        String c = classes.get(name);
        if (c != null || !name.contains(".")) return c;
        int dot = name.indexOf('.');
        String head = classes.get(name.substring(0, dot));
        if (head != null) {
            String nested = head + "$" + name.substring(dot + 1).replace('.', '$');
            if (java.find(nested).isPresent()) return nested;
        }
        String q = qualifiedClass(name);
        return java.find(q).isPresent() ? q : null;
    }

    /** A class written with dots: `a.b.Outer.Inner` is `a/b/Outer$Inner` when `a/b/Outer/Inner` does not exist. */
    private String qualifiedClass(String dotted) {
        String cls = dotted.replace('.', '/');
        while (java.find(cls).isEmpty()) {
            int slash = cls.lastIndexOf('/');
            if (slash < 0) return dotted.replace('.', '/');
            cls = cls.substring(0, slash) + "$" + cls.substring(slash + 1);
        }
        return cls;
    }

    /** Public, or in the package being compiled. */
    private boolean accessible(String cls) {
        int slash = cls.lastIndexOf('/');
        String p = slash < 0 ? "" : cls.substring(0, slash).replace('/', '.');
        return p.equals(pkg) || java.isPublic(cls);
    }

    /** Checks the arguments of `a` against the annotation type and builds what to write; null (after reporting) when something is wrong. */
    private Resolved resolveAnnotation(Syntax.Annot a) {
        String cls = annotationClass(a);
        if (cls == null) return null;
        Optional<JavaIndex.AnnotType> found = java.annotationType(cls);
        if (found.isEmpty()) { report(Diag.at("U0234", a.pos(), "`" + a.name() + "` is not an annotation type")); return null; }
        JavaIndex.AnnotType at = found.get();
        if (at.targets() != null && at.targets().isEmpty()) { report(Diag.at("U0235", a.pos(), "`@" + a.name() + "` has an empty `@Target`: it applies to nothing")); return null; }
        if (at.targets() != null && Collections.disjoint(at.targets(), DECLARATION_TARGETS)) {
            report(Diag.at("U0901", a.pos(), "`@" + a.name() + "` applies to types (`TYPE_USE`): annotations on types are not supported yet"));
            return null;
        }
        boolean ok = true;
        Map<String, Ir.AnnotValue> given = new LinkedHashMap<>();
        boolean shorthand = a.args().stream().anyMatch(x -> x.name() == null);
        if (shorthand && a.args().size() > 1) { report(Diag.at("U0236", a.args().get(1).pos(), "a lone value stands for `value = ...`: name every argument when there are several")); return null; }
        for (Syntax.AnnotArg arg : a.args()) {
            String en = arg.name() == null ? "value" : arg.name();
            JavaIndex.AnnotElement el = at.elements().stream().filter(x -> x.name().equals(en)).findFirst().orElse(null);
            if (el == null) { report(Diag.at("U0236", arg.pos(), "`@" + a.name() + "` has no element `" + en + "`", "its elements are " + (at.elements().isEmpty() ? "none" : String.join(", ", at.elements().stream().map(JavaIndex.AnnotElement::name).toList())))); ok = false; continue; }
            if (given.containsKey(en)) { report(Diag.at("U0236", arg.pos(), "element `" + en + "` is given twice")); ok = false; continue; }
            Ir.AnnotValue v = annotationValue(arg.value(), el.desc());
            if (v == null) ok = false; else given.put(en, v);
        }
        for (JavaIndex.AnnotElement el : at.elements())
            if (!el.hasDefault() && !given.containsKey(el.name()) && !(a.args().isEmpty() ? false : given.isEmpty())) { report(Diag.at("U0237", a.pos(), "`@" + a.name() + "` needs a value for `" + el.name() + "`", "write `@" + a.name() + "(" + el.name() + " = ...)`")); ok = false; }
        if (!ok || at.retention().equals("SOURCE")) return ok ? new Resolved(a, null, at.targets()) : null;
        List<Ir.AnnotElem> elems = new ArrayList<>();
        for (var e : given.entrySet()) elems.add(new Ir.AnnotElem(e.getKey(), e.getValue()));
        return new Resolved(a, new Ir.Annot("L" + cls + ";", at.retention().equals("RUNTIME"), elems), at.targets());
    }

    /** `v` as a value for an element whose type has descriptor `desc`; null (after reporting) when it does not fit. */
    private Ir.AnnotValue annotationValue(Syntax.AnnotValue v, String desc) {
        if (desc.startsWith("[")) {
            List<Syntax.AnnotValue> src = v instanceof Syntax.AVArray arr ? arr.items() : List.of(v);
            List<Ir.AnnotValue> items = new ArrayList<>();
            boolean ok = true;
            if (src.size() > 65535) { report(Diag.at("U0238", v.pos(), "an annotation array holds at most 65535 values")); return null; }
            for (Syntax.AnnotValue x : src) { Ir.AnnotValue c = annotationValue(x, desc.substring(1)); if (c == null) ok = false; else items.add(c); }
            return ok ? new Ir.AnnotValue('[', null, null, items) : null;
        }
        switch (desc) {
            case "I" -> {
                if (v instanceof Syntax.AVInt n && n.value() >= Integer.MIN_VALUE && n.value() <= Integer.MAX_VALUE) return new Ir.AnnotValue('I', (int) n.value(), null, null);
                report(Diag.at("U0238", v.pos(), "this element is an `Int`: expected a whole number that fits"));
                return null;
            }
            case "Z" -> {
                if (v instanceof Syntax.AVBool b) return new Ir.AnnotValue('Z', b.value(), null, null);
                report(Diag.at("U0238", v.pos(), "this element is a `Bool`: expected `true` or `false`"));
                return null;
            }
            case "Ljava/lang/String;" -> {
                if (v instanceof Syntax.AVStr s && s.value().getBytes(StandardCharsets.UTF_8).length > 65535) { report(Diag.at("U0238", v.pos(), "a string in an annotation is at most 65535 bytes")); return null; }
                if (v instanceof Syntax.AVStr s) return new Ir.AnnotValue('s', s.value(), null, null);
                report(Diag.at("U0238", v.pos(), "this element is a `String`: expected a string"));
                return null;
            }
            default -> {}
        }
        if (desc.startsWith("L")) {
            String ec = desc.substring(1, desc.length() - 1);
            Optional<Set<String>> consts = java.enumConstants(ec);
            if (consts.isPresent()) {
                if (!(v instanceof Syntax.AVName n) || !n.name().contains(".")) { report(Diag.at("U0238", v.pos(), "this element is the enum `" + ec.substring(ec.lastIndexOf('/') + 1) + "`: expected one of its constants, as `" + ec.substring(ec.lastIndexOf('/') + 1) + ".NAME`")); return null; }
                int dot = n.name().lastIndexOf('.');
                String typeName = n.name().substring(0, dot), constant = n.name().substring(dot + 1);
                String named = typeName.contains(".") ? qualifiedClass(typeName) : classes.get(typeName) != null ? classes.get(typeName) : "java/lang/" + typeName;
                if (!named.equals(ec)) { report(Diag.at("U0238", v.pos(), "`" + n.name() + "` is not a constant of `" + ec.replace('/', '.') + "`")); return null; }
                if (!consts.get().contains(constant)) { report(Diag.at("U0238", v.pos(), "`" + typeName + "` has no constant `" + constant + "`", "its constants are " + String.join(", ", new TreeSet<>(consts.get())))); return null; }
                return new Ir.AnnotValue('e', constant, desc, null);
            }
        }
        report(Diag.at("U0901", v.pos(), "an element of type `" + desc + "` (a class literal, a nested annotation or a number other than `Int`) is not supported yet"));
        return null;
    }

    private List<Resolved> resolveAll(List<Syntax.Annot> as) {
        List<Resolved> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Syntax.Annot a : as) {
            Resolved r = resolveAnnotation(a);
            if (r == null) continue;
            String key = annotationClass(a);
            if (!seen.add(key)) {
                if (java.annotationType(key).map(JavaIndex.AnnotType::repeatable).orElse(false)) report(Diag.at("U0901", a.pos(), "a repeated annotation (`@" + a.name() + "` has a container) is not supported yet"));
                else report(Diag.at("U0239", a.pos(), "`@" + a.name() + "` is written twice and is not repeatable"));
                continue;
            }
            out.add(r);
        }
        return out;
    }

    private static boolean applies(Set<String> targets, String target) { return targets == null || targets.contains(target); }

    /** Resolves what is written before a declaration and records it for the emitter; `target` is the `ElementType` of the declaration. */
    private void annotate(Object node, List<Syntax.Annot> as, String target) {
        if (as.isEmpty()) return;
        List<Ir.Annot> out = new ArrayList<>();
        for (Resolved r : resolveAll(as)) {
            if (!applies(r.targets(), target)) { report(Diag.at("U0235", r.ast().pos(), "`@" + r.ast().name() + "` cannot be written on " + describe(target), "it applies to " + String.join(", ", new TreeSet<>(r.targets())))); continue; }
            if (r.ir() != null) out.add(r.ir());
        }
        notes.put(node, "", out);
    }

    private static String describe(String target) {
        return switch (target) {
            case "TYPE" -> "a class, an interface or a record";
            case "FIELD" -> "a field";
            case "METHOD" -> "a function or a method";
            case "CONSTRUCTOR" -> "an `init`";
            case "PARAMETER" -> "a parameter";
            default -> "this";
        };
    }

    /** A record component: Java copies the annotation to the component, the field, the accessor and the constructor parameter, wherever its targets allow. */
    private void annotateComponent(Ir.Param comp, List<Syntax.Annot> as) {
        if (as.isEmpty()) return;
        Map<String, List<Ir.Annot>> slots = new LinkedHashMap<>();
        for (Resolved r : resolveAll(as)) {
            boolean any = false;
            for (String[] pair : new String[][] {{"RECORD_COMPONENT", "component"}, {"FIELD", "field"}, {"METHOD", "accessor"}, {"PARAMETER", "ctor"}})
                if (applies(r.targets(), pair[0])) { any = true; if (r.ir() != null) slots.computeIfAbsent(pair[1], k -> new ArrayList<>()).add(r.ir()); }
            if (!any) report(Diag.at("U0235", r.ast().pos(), "`@" + r.ast().name() + "` cannot be written on a record component", "it applies to " + String.join(", ", new TreeSet<>(r.targets()))));
        }
        for (var e : slots.entrySet()) notes.put(comp, e.getKey(), e.getValue());
    }

    private final Set<String> failedImports = new HashSet<>();      // imports that were reported: their uses do not add errors
    private Module.ClassSym curClass;          // the class whose members are being checked, or null
    private boolean inInit;                    // checking the body of an `init`
    private Ty curRet = Ty.Prim.UNIT;          // the return type of the function (method, lambda) being checked: `?` needs it to be a `Result`
    private final Map<Expr, Ty> expected = new IdentityHashMap<>();    // the `Result` type a value is written for (a `return`, a binding with a type): what `Ok(...)` and `Err(...)` need
    private boolean beforeSuper;               // checking the arguments of `super(...)`: `this` does not exist yet
    private Set<String> maybeSet = new HashSet<>();   // `let` fields possibly assigned on some path to here (inside an `init`)
    private final Deque<boolean[]> loops = new ArrayDeque<>();    // one flag per enclosing loop: did a `break` target it
    private int hidden;                                           // numbers the hidden variables of `for`

    /** The names a block assigns, anywhere inside it. */
    private static Set<String> assignedNames(List<Stmt> ss) {
        Set<String> out = new HashSet<>();
        for (Stmt s : ss) switch (s) {
            case Assign a -> out.add(a.name());
            case If i -> { out.addAll(assignedNames(i.then())); out.addAll(assignedNames(i.otherwise())); }
            case While w -> out.addAll(assignedNames(w.body()));
            case ForRange f -> out.addAll(assignedNames(f.body()));
            case ForIn f -> out.addAll(assignedNames(f.body()));
            default -> { }
        }
        return out;
    }

    /** Forgets a narrowing (`?T` known to be `T`) of a name that is assigned: the value may be null again. */
    private static void forgetNarrowing(Env env, Set<String> names) {
        for (String n : names) if (env.declared.containsKey(n)) env.types.put(n, env.declared.get(n));
    }

    public Checker(JavaIndex java, Module module, Module.Unit unit) {
        this.java = java; this.module = module; this.unit = unit;
        this.pkg = unit.pkg(); this.fileClass = unit.className();
    }

    public List<Diag> diags() { return diags; }

    private void report(Diag d) { Diag x = d.withFile(unit.fileName()); if (!diags.contains(x)) diags.add(x); }       // a field initializer is checked once per constructor

    /**
     * First pass over this file: its imports and the signatures of its functions. Every file is prepared before any body is checked,
     * so a function can call one that is defined later in the file, in another file, or in another package.
     */
    public void prepare() {
        Syntax.File f = unit.ast();
        // java.lang is implicit, as in Java.
        for (String s : List.of("Object", "String", "Integer", "Math", "Boolean", "Character", "StringBuilder")) classes.put(s, "java/lang/" + s);
        for (Module.RecordSym r : module.recordsOf(pkg)) classes.put(r.ast.name(), r.cls);       // the records of this package, in every file
        for (Module.EnumSym e : module.enumsOf(pkg)) classes.put(e.ast.name(), e.cls);          // and its enums
        for (Module.ClassSym c : module.classesOf(pkg)) classes.put(c.ast.name(), c.cls);       // and its classes
        for (Import imp : f.imports()) {
            String name = imp.name(), simple = name.substring(name.lastIndexOf('.') + 1);
            String owner = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : "";
            Module.FnSym sym = module.lookup(owner, simple);
            Module.FnSym hidden = sym == null ? module.privateOf(owner, simple) : null;
            Module.RecordSym rec = module.recordOf(owner, simple);
            Module.EnumSym en = module.enumOf(owner, simple);
            Module.ClassSym cl = module.classOf(owner, simple);
            if (cl != null && sym == null) {                             // a class of the program being compiled
                classes.put(simple, cl.cls);
            } else if (rec != null && sym == null) {                            // a record of the program being compiled
                classes.put(simple, rec.cls);
            } else if (en != null && sym == null) {                      // an enum of the program being compiled
                classes.put(simple, en.cls);
            } else if (sym != null) {                                           // a function of the program being compiled
                imported.put(simple, sym);
            } else if (hidden != null) {
                failedImports.add(simple);
                report(Diag.at("U0502", imp.pos(), "`" + simple + "` is private to `" + hidden.unit.fileName() + "`", "make it `public` or move the code into that file"));
            } else if (java.find(name.replace('.', '/')).isPresent()) {  // a Java class
                classes.put(simple, name.replace('.', '/'));
            } else {
                failedImports.add(simple);
                report(Diag.at("U0208", imp.pos(), module.hasPackage(owner) ? "package `" + owner + "` has no function `" + simple + "`" : "nothing is called `" + name + "`: no package of this program and no class on the classpath"));
            }
        }
        for (Syntax.RecordDecl r : f.records()) module.recordSymOf(r).comps = components(r.comps(), r.name());
        for (Syntax.EnumDecl e : f.enums()) {
            Module.EnumSym es = module.enumSymOf(e);
            if (e.variants().isEmpty()) report(Diag.at("U0221", e.pos(), "enum `" + e.name() + "` has no variants", "an enum is a closed set of at least one variant"));
            Set<String> seenVariants = new HashSet<>();
            for (Module.VariantSym v : es.variants) {
                if (!seenVariants.add(v.name)) report(Diag.at("U0206", v.ast.pos(), "`" + v.name + "` is already a variant of `" + e.name() + "`"));
                v.comps = components(v.ast.comps(), e.name() + "." + v.name);
            }
        }
        for (Syntax.ClassDecl cd : f.classes()) prepareClass(cd);
        for (Fn fn : f.fns()) {
            if (fn.name().equals("main") && (!fn.params().isEmpty() || fn.ret() != null))
                report(Diag.at("U0219", fn.pos(), "`main` takes no parameters and returns nothing (the prototype)", "write `fn main() { ... }`"));
            List<Ir.Param> ps = new ArrayList<>();
            for (Param p : fn.params()) ps.add(new Ir.Param(p.name(), type(p.type())));
            Ty ret = fn.ret() == null ? Ty.Prim.UNIT : type(fn.ret());
            module.symOf(fn).sig = new Ir.Fn(fn.vis(), fn.name(), ps, ret, List.of());
        }
    }

    /** Second pass: the bodies. Call after `prepare` on every file. */
    public Ir.File check() {
        List<Ir.Fn> out = new ArrayList<>();
        for (Fn fn : unit.ast().fns()) {
            Ir.Fn sig = module.symOf(fn).sig;
            Env env = new Env();
            if (isMain(fn)) env.next = 1;                  // slot 0 of `public static void main(String[] args)` is the arguments
            for (Ir.Param p : sig.params()) { env.types.put(p.name(), p.ty()); env.declared.put(p.name(), p.ty()); env.slots.put(p.name(), env.next); env.next += p.ty().width(); }
            List<Ir.Stmt> body = new ArrayList<>();
            List<Stmt> stmts = fn.body();
            // a `match` at the end of a function body is its value
            if (sig.ret() != Ty.Prim.UNIT && !stmts.isEmpty() && stmts.get(stmts.size() - 1) instanceof Do d && d.expr() instanceof Match) {
                stmts = new ArrayList<>(stmts);
                stmts.set(stmts.size() - 1, new Return(d.pos(), d.expr()));
            }
            curRet = sig.ret();
            boolean terminates = block(stmts, env, sig.ret(), body);
            if (!terminates && sig.ret() != Ty.Prim.UNIT) report(Diag.at("U0210", fn.pos(), "function `" + fn.name() + "` can end without returning a `" + sig.ret().show() + "`"));
            Ir.Fn irFn = new Ir.Fn(fn.vis(), fn.name(), sig.params(), sig.ret(), body);
            out.add(irFn);
            annotate(irFn, unit.ast().annotsOf(fn), "METHOD");
            for (int k = 0; k < fn.params().size(); k++) annotate(sig.params().get(k), unit.ast().annotsOf(fn.params().get(k)), "PARAMETER");
        }
        List<Ir.RecordDef> records = new ArrayList<>();
        for (Syntax.RecordDecl r : unit.ast().records()) {
            Module.RecordSym rs = module.recordSymOf(r);
            if (module.recordByClass(rs.cls) == rs) {                                                      // a duplicate is reported, not emitted
                Ir.RecordDef def = new Ir.RecordDef(rs.cls, rs.comps);
                records.add(def);
                annotate(def, unit.ast().annotsOf(r), "TYPE");
                for (int k = 0; k < r.comps().size() && k < rs.comps.size(); k++) annotateComponent(rs.comps.get(k), unit.ast().annotsOf(r.comps().get(k)));
            }
        }
        List<Ir.EnumDef> enums = new ArrayList<>();
        for (Syntax.EnumDecl e : unit.ast().enums()) {
            Module.EnumSym es = module.enumSymOf(e);
            if (module.enumByClass(es.cls) != es) continue;
            enums.add(new Ir.EnumDef(es.cls, es.variants.stream().map(v -> new Ir.VariantDef(v.name, v.cls, v.comps)).toList()));
        }
        List<Ir.ClassDef> classDefs = new ArrayList<>();
        for (Syntax.ClassDecl cd : unit.ast().classes()) {
            Module.ClassSym cs = module.classSymOf(cd);
            if (module.classByClass(cs.cls) == cs) { Ir.ClassDef def = checkClass(cs); classDefs.add(def); annotateClass(cs, def); }
        }
        classDefs.addAll(synthetic);
        return new Ir.File(pkg, fileClass, out, records, enums, classDefs, notes);
    }

    /**
     * A class names a Java interface after `:`. An interface whose methods the prototype cannot express, that has a generic or varargs method
     * (its own type parameters, or its class's), is U0901: lambdas and generic callbacks come with the next step of M2.
     */
    private void addJavaIface(Module.ClassSym cs, String ic, Syntax.Pos pos, String name) {
        if (cs.javaIfaces.contains(ic)) return;
        if (!java.isPublic(ic)) { report(Diag.at("U0203", pos, "`" + name + "` is not public")); return; }
        for (JavaIndex.IfaceMethod im : javaDecls(ic))
            if (im.methodGeneric() || im.method() != null && (im.method().generic() || im.method().varargs()) || im.method() == null && im.isAbstract()) {
                report(Diag.at("U0901", pos, "implementing `" + name + "` is not supported yet: `" + im.name() + "` is generic, has varargs or uses a type the compiler cannot express", "generic Java callbacks come with lambdas, later in M2"));
                return;
            }
        cs.javaIfaces.add(ic);
        cs.javaSupers.add(ic);
        cs.javaSupers.addAll(java.superInterfaces(ic));
    }

    private final Map<String, List<JavaIndex.IfaceMethod>> declsCache = new HashMap<>();
    private List<JavaIndex.IfaceMethod> javaDecls(String ic) { return declsCache.computeIfAbsent(ic, java::interfaceMethods); }

    private final Map<String, List<JavaIndex.IfaceMethod>> classDeclsCache = new HashMap<>();

    /** What a Java superclass offers to override: its methods and its superclasses', and the methods of every interface any of them names. */
    private List<JavaIndex.IfaceMethod> javaClassDecls(String jc) {
        return classDeclsCache.computeIfAbsent(jc, k -> {
            List<JavaIndex.IfaceMethod> out = new ArrayList<>(java.classMethods(k));
            for (String c = k; c != null && !c.equals("java/lang/Object"); c = java.superclassOf(c).orElse(null))
                for (String ic : java.directInterfaces(c)) out.addAll(javaDecls(ic));
            return out;
        });
    }

    /** The Java classes and interfaces a Java superclass brings (itself, its superclasses, their interfaces). */
    private Set<String> javaChainNames(String jc) {
        Set<String> s = new LinkedHashSet<>();
        for (String c = jc; c != null && !c.equals("java/lang/Object"); c = java.superclassOf(c).orElse(null)) {
            s.add(c);
            for (String ic : java.directInterfaces(c)) { s.add(ic); s.addAll(java.superInterfaces(ic)); }
        }
        return s;
    }

    /** Every declaration of the Java interfaces `cs` and its superclasses name, grouped by name and descriptor (the same method seen through several interfaces). */
    private Map<String, List<JavaIndex.IfaceMethod>> javaGroups(Module.ClassSym cs, boolean ownOnly) {
        Map<String, List<JavaIndex.IfaceMethod>> groups = new LinkedHashMap<>();
        for (Module.ClassSym c = cs; c != null; c = ownOnly ? null : c.superSym) {
            List<JavaIndex.IfaceMethod> all = new ArrayList<>();
            for (String ic : c.javaIfaces) all.addAll(javaDecls(ic));
            if (c.javaSuper != null) all.addAll(javaClassDecls(c.javaSuper));
            for (JavaIndex.IfaceMethod im : all) {
                List<JavaIndex.IfaceMethod> g = groups.computeIfAbsent(im.name() + im.desc(), k -> new ArrayList<>());
                if (!g.contains(im)) g.add(im);
            }
        }
        return groups;
    }

    /** A class must write the method of a group when a most specific declaration is abstract, or two unrelated defaults compete (the JVM would fail at run time). */
    private boolean mustImplement(List<JavaIndex.IfaceMethod> group) {
        List<JavaIndex.IfaceMethod> maximal = new ArrayList<>();
        for (JavaIndex.IfaceMethod d : group)
            if (group.stream().noneMatch(o -> !o.declaring().equals(d.declaring()) && java.subtype(o.declaring(), d.declaring()))) maximal.add(d);
        return maximal.stream().anyMatch(JavaIndex.IfaceMethod::isAbstract) || maximal.stream().filter(d -> !d.isAbstract()).count() >= 2;
    }

    /** The groups of Java declarations that a method `name/arity` of `cs` relates to (it overrides or implements them), those with its descriptor first. */
    private List<JavaIndex.IfaceMethod> javaRelated(Module.ClassSym cs, Module.MethodSym m) {
        String want = methodDesc(m);
        List<JavaIndex.IfaceMethod> same = new ArrayList<>(), other = new ArrayList<>();
        for (var g : javaGroups(cs, false).values()) {
            JavaIndex.IfaceMethod first = g.get(0);
            if (!first.name().equals(m.name) || arity(first.desc()) != m.params.size()) continue;
            (first.desc().equals(want) ? same : other).addAll(g);
        }
        return same.isEmpty() ? other : same;
    }

    private static int arity(String desc) { return MethodTypeDesc.ofDescriptor(desc).parameterCount(); }

    private String methodDesc(Module.MethodSym m) {
        StringBuilder d = new StringBuilder("(");
        for (Ir.Param p : m.params) d.append(descriptor(p.ty()));
        return d + ")" + descriptor(m.ret);
    }

    /** Do two types have the same classes and type arguments, ignoring nullness (reads and entries check non-null elements anyway)? */
    private static boolean sameStructure(Ty a, Ty b) {
        if (!(a instanceof Ty.Ref x) || !(b instanceof Ty.Ref y)) return a == b;
        if (!x.cls().equals(y.cls()) || x.readOnly() != y.readOnly() || x.args().size() != y.args().size()) return false;
        for (int k = 0; k < x.args().size(); k++) if (!sameStructure(x.args().get(k), y.args().get(k))) return false;
        return true;
    }

    /**
     * Why `m` cannot implement or override the Java declarations `decls` (all with one name and descriptor, or the nearest ones), or null:
     * another descriptor, other type arguments (a `MutList[Int]` for Java's `List<String>`), non-null where any declaration lets Java pass null,
     * a nullable result where any declaration promises non-null.
     */
    private String javaMismatch(List<JavaIndex.IfaceMethod> decls, Module.MethodSym m) {
        String want = methodDesc(m);
        JavaIndex.IfaceMethod first = decls.get(0);
        if (!want.equals(first.desc())) return "Java declares `" + first.name() + first.desc() + "`, this one is `" + m.name + want + "`";
        for (JavaIndex.IfaceMethod d : decls) {
            JavaIndex.Method jm = d.method();
            if (jm == null) continue;
            for (int k = 0; k < m.params.size(); k++) {
                Ty jp = jm.params().get(k), up = m.params.get(k).ty();
                if (!sameStructure(jp, up)) return "parameter `" + m.params.get(k).name() + "` is `" + up.show() + "` but Java's `" + d.declaring().replace('/', '.') + "." + d.name() + "` has `" + jp.show() + "`";
                if (jp instanceof Ty.Ref jr && jr.nullable() && up instanceof Ty.Ref ur && !ur.nullable())
                    return "Java may pass null for `" + m.params.get(k).name() + "` (declared nullable): write `?" + ur.show() + "`";
            }
            if (jm.ret() != null && !sameStructure(jm.ret(), m.ret)) return "the result is `" + m.ret.show() + "` but Java's `" + d.declaring().replace('/', '.') + "." + d.name() + "` has `" + jm.ret().show() + "`";
            if (jm.retChecked() && m.ret instanceof Ty.Ref rr && rr.nullable()) return "Java promises a non-null result: return `" + rr.withNullable(false).show() + "`, not `" + rr.show() + "`";
        }
        return null;
    }

    /**
     * A class names a Java class after `:` (ADR 0020). It must be public, not final, not an enum, a record, an annotation or an interface, not an inner
     * class (it needs an outer instance), without type parameters (a generic superclass is U0901) and with a constructor a subclass can call.
     */
    private void extendJava(Module.ClassSym cs, String sc, Syntax.ClassDecl cd) {
        String name = cd.superName();
        Syntax.Pos at = cd.superPos();
        if (java.isSpecialKind(sc)) report(Diag.at("U0218", at, "`" + name + "` is an enum, a record, an annotation or an interface and cannot be extended here"));
        else if (!java.isPublic(sc)) report(Diag.at("U0203", at, "`" + name + "` is not public"));
        else if (java.isFinal(sc)) report(Diag.at("U0218", at, "the Java class `" + name + "` is final and cannot be extended"));
        else if (java.isInnerInstance(sc)) report(Diag.at("U0901", at, "`" + name + "` is an inner class: it needs an instance of its outer class, which is not supported yet"));
        else if (java.typeParamCount(sc) > 0) report(Diag.at("U0901", at, "extending the generic Java class `" + name + "` is not supported yet", "a class without type parameters can be extended"));
        else if (!java.hasSubclassConstructor(sc)) report(Diag.at("U0203", at, "`" + name + "` has no public or protected constructor: a subclass cannot call one"));
        else cs.javaSuper = sc;
    }

    /** Resolves what a class declares: its superclass and the types of its fields, constructors and methods. */
    private void prepareClass(Syntax.ClassDecl cd) {
        Module.ClassSym cs = module.classSymOf(cd);
        for (Syntax.Ref r : cd.ifaces()) {                                   // every name after the first must be an interface
            String ic = classNamed(r.name());
            Module.ClassSym is = ic == null ? null : module.classByClass(ic);
            if (ic == null) report(Diag.at("U0201", r.pos(), "unknown type `" + r.name() + "`", "import it with `import some.package." + r.name() + "`"));
            else if (is == null && java.isInterface(ic)) addJavaIface(cs, ic, r.pos(), r.name());
            else if (is == null) report(Diag.at("U0901", r.pos(), "implementing a non-class (`" + r.name() + "`) is not supported yet"));
            else if (!is.iface) report(Diag.at("U0231", r.pos(), "`" + r.name() + "` is a class: a class extends one superclass, and it comes first, before the interfaces"));
            else if (!cs.ifaces.contains(is)) cs.ifaces.add(is);
        }
        if (cd.superName() != null) {
            String sc = classNamed(cd.superName());
            if (sc == null) report(Diag.at("U0201", cd.superPos(), "unknown type `" + cd.superName() + "`", "import it with `import some.package." + cd.superName() + "`"));
            else if (module.classByClass(sc) == null && module.recordByClass(sc) == null && module.enumByClass(sc) == null && java.isInterface(sc)) addJavaIface(cs, sc, cd.superPos(), cd.superName());
            else if (module.classByClass(sc) != null && module.classByClass(sc).iface) { if (!cs.ifaces.contains(module.classByClass(sc))) cs.ifaces.add(0, module.classByClass(sc)); }
            else {
                Module.ClassSym sup = module.classByClass(sc);
                if (sup == null && isJavaClass(sc)) extendJava(cs, sc, cd);
                else if (sup == null) report(Diag.at(module.recordByClass(sc) != null || module.enumByClass(sc) != null ? "U0218" : "U0901", cd.superPos(),
                        module.recordByClass(sc) != null || module.enumByClass(sc) != null ? "`" + cd.superName() + "` is a record or an enum and cannot be extended" : "extending `" + cd.superName() + "` is not supported"));
                else if (!sup.open) report(Diag.at("U0218", cd.superPos(), "class `" + cd.superName() + "` is final", "declare it `open class " + cd.superName() + "` to extend it"));
                else {
                    boolean cycle = false;
                    for (Module.ClassSym k = sup; k != null; k = k.superSym) if (k == cs) { cycle = true; break; }
                    if (cycle) report(Diag.at("U0230", cd.superPos(), "class `" + cd.name() + "` would extend itself, directly or through others"));
                    else cs.superSym = sup;
                }
            }
        }
        if (cd.superName() != null && cs.superSym == null) {                 // named, yet unusable: reported above, unless it is an interface
            String sc = classNamed(cd.superName());
            Module.ClassSym named = sc == null ? null : module.classByClass(sc);
            cs.superError = cs.javaSuper == null && (named == null ? !(sc != null && java.isInterface(sc) && module.recordByClass(sc) == null && module.enumByClass(sc) == null) : !named.iface);
        }
        Set<String> names = new HashSet<>();
        for (Module.FieldSym f : cs.fields) {
            if (!names.add(f.name)) report(Diag.at("U0206", f.ast.pos(), "`" + f.name + "` is already a field of `" + cd.name() + "`"));
            f.ty = type(f.ast.type());
            if (f.ty == Ty.Prim.UNIT) { report(Diag.at("U0202", f.ast.pos(), "a field cannot be `Unit`")); f.ty = Ty.Prim.ERROR; }
            if (f.ty == Ty.Prim.LONG) { report(Diag.at("U0901", f.ast.pos(), "a `Long` field is not supported yet", "use `Int`; `Long` works in locals, parameters and results")); f.ty = Ty.Prim.ERROR; }
        }
        Set<Integer> arities = new HashSet<>();
        for (Module.CtorSym k : cs.ctors) {
            k.params = params(k.ast.params());
            if (!arities.add(k.params.size())) report(Diag.at("U0207", k.ast.pos(), "`" + cd.name() + "` already has an `init` with " + k.params.size() + " parameters"));
        }
        Set<String> sigs = new HashSet<>();
        for (Module.MethodSym m : cs.methods) {
            m.params = params(m.ast.params());
            m.ret = m.ast.ret() == null ? Ty.Prim.UNIT : type(m.ast.ret());
            if (!sigs.add(m.name + "/" + m.params.size())) report(Diag.at("U0207", m.ast.pos(), "`" + m.name + "` is already declared in `" + cd.name() + "` with " + m.params.size() + " parameters"));
        }
    }

    private List<Ir.Param> params(List<Param> ps) {
        List<Ir.Param> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Param p : ps) {
            if (p.name().equals("this") || p.name().equals("self")) report(Diag.at("U0206", p.pos(), "`self` is reserved for the receiver and cannot be a parameter name"));
            if (!seen.add(p.name())) report(Diag.at("U0206", p.pos(), "`" + p.name() + "` is already a parameter"));
            Ty t = type(p.type());
            if (t == Ty.Prim.UNIT) { report(Diag.at("U0202", p.pos(), "a parameter cannot be `Unit`")); t = Ty.Prim.ERROR; }
            out.add(new Ir.Param(p.name(), t));
        }
        return out;
    }

    /** The components of a record or of an enum variant: names Java allows, no duplicates, real types. */
    private List<Ir.Param> components(List<Param> ps, String owner) {
        List<Ir.Param> cs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Param p : ps) {
            if (FORBIDDEN_COMPONENTS.contains(p.name())) report(Diag.at("U0220", p.pos(), "`" + p.name() + "` cannot be a component of `" + owner + "`: Java reserves it", "pick another name"));
            if (!seen.add(p.name())) report(Diag.at("U0206", p.pos(), "`" + p.name() + "` is already a component of `" + owner + "`"));
            Ty t = type(p.type());
            if (t == Ty.Prim.UNIT) { report(Diag.at("U0202", p.pos(), "a component cannot be `Unit`")); t = Ty.Prim.ERROR; }
            if (t == Ty.Prim.LONG) { report(Diag.at("U0901", p.pos(), "a `Long` component is not supported yet", "use `Int`; `Long` works in locals, parameters and results")); t = Ty.Prim.ERROR; }
            cs.add(new Ir.Param(p.name(), t));
        }
        return cs;
    }

    /** Names Java does not allow for a record component (JLS 8.10.1). */
    private static final Set<String> FORBIDDEN_COMPONENTS = Set.of("clone", "finalize", "getClass", "hashCode", "notify", "notifyAll", "toString", "wait");

    static boolean isMain(Fn fn) { return fn.name().equals("main") && fn.params().isEmpty() && fn.ret() == null; }

    /** A type argument or a list element: not `Unit`, not nullable (`[?T]` waits for M2). `Int`, `Bool` and `Long` are boxed in the collection. */
    private Ty typeArg(TypeRef a) {
        Ty elem = type(a);
        if (elem == Ty.Prim.ERROR) return elem;
        if (elem == Ty.Prim.UNIT) { report(Diag.at("U0202", a.pos(), "`Unit` cannot be a type argument or a list element")); return Ty.Prim.ERROR; }
        if (elem.isNullableRef()) return unsupported(a.pos(), "a nullable type argument or element (`?T` inside a collection)");
        return elem;
    }

    private Ty type(TypeRef t) {
        if (!t.args().isEmpty() && !t.name().equals("[]") && !t.name().equals("Array") && !t.name().equals("Result") && Ty.mutNamed(t.name()) == null)
            return unsupported(t.pos(), "the generic type `" + t.name() + "[...]` (only `Array`, `MutList`, `MutMap` and `MutSet` take type arguments)");
        return switch (t.name()) {
            case "Int" -> t.nullable() ? unsupported(t.pos(), "`?Int` (a boxed integer)") : Ty.Prim.INT;
            case "Long" -> t.nullable() ? unsupported(t.pos(), "`?Long` (a boxed integer)") : Ty.Prim.LONG;
            case "Bool" -> t.nullable() ? unsupported(t.pos(), "`?Bool`") : Ty.Prim.BOOL;
            case "[]" -> {
                Ty elem = typeArg(t.args().get(0));
                if (elem == Ty.Prim.ERROR) yield Ty.Prim.ERROR;
                yield Ty.list(elem).withNullable(t.nullable());
            }
            case "Array" -> {                                       // `Array[T]`: a Java array (ADR 0014)
                if (t.args().size() != 1) { report(Diag.at("U0202", t.pos(), "`Array` takes 1 type argument, not " + t.args().size(), "write `Array[String]`")); yield Ty.Prim.ERROR; }
                Ty elem = type(t.args().get(0));                      // `Array[?String]` is allowed: Java arrays can hold null, and a `?T` element is read unchecked
                if (elem == Ty.Prim.ERROR) yield Ty.Prim.ERROR;
                if (elem == Ty.Prim.UNIT) { report(Diag.at("U0202", t.args().get(0).pos(), "`Unit` cannot be the element of an array")); yield Ty.Prim.ERROR; }
                yield Ty.array(elem, t.nullable());
            }
            case "Unit" -> Ty.Prim.UNIT;
            case "Result" -> {                                      // `Result[T, E]` and `!T` (ADR 0003)
                if (t.args().size() != 2) { report(Diag.at("U0202", t.pos(), "`Result` takes 2 type arguments, not " + t.args().size(), "write `Result[Int, IOException]`, or `!Int` for any `Throwable`")); yield Ty.Prim.ERROR; }
                if (t.nullable()) yield unsupported(t.pos(), "`?Result`");
                Ty ok = type(t.args().get(0)), err = type(t.args().get(1));
                if (ok == Ty.Prim.ERROR || err == Ty.Prim.ERROR) yield Ty.Prim.ERROR;
                if (ok == Ty.Prim.NULL || ok.isNullableRef()) yield unsupported(t.args().get(0).pos(), "a `?T` success type in a `Result`");
                if (!(err instanceof Ty.Ref er) || er.nullable() || er.isList() || er.isArray() || !isSub(er.cls(), "java/lang/Throwable")) {
                    report(Diag.at("U0302", t.args().get(1).pos(), "the error type of a `Result` must be a throwable class, not `" + err.show() + "`"));
                    yield Ty.Prim.ERROR;
                }
                yield new Ty.Ref(Ty.RESULT, false, List.of(ok, err), false);
            }
            default -> {
                Ty.MutKind mk = Ty.mutNamed(t.name());
                if (mk != null) {                                       // `MutList[T]`, `MutMap[K, V]`, `MutSet[T]` (ADR 0006)
                    if (t.args().size() != mk.arity()) { report(Diag.at("U0202", t.pos(), "`" + mk.name() + "` takes " + mk.arity() + " type argument" + (mk.arity() == 1 ? "" : "s") + ", not " + t.args().size())); yield Ty.Prim.ERROR; }
                    List<Ty> targs = new ArrayList<>();
                    for (TypeRef a : t.args()) { Ty x = typeArg(a); if (x == Ty.Prim.ERROR) yield Ty.Prim.ERROR; targs.add(x); }
                    yield new Ty.Ref(mk.iface(), t.nullable(), targs, false);
                }
                String c = classNamed(t.name());
                if (c == null) { report(Diag.at("U0201", t.pos(), "unknown type `" + t.name() + "`", "import it with `import some.package." + t.name() + "`")); yield Ty.Prim.ERROR; }
                yield new Ty.Ref(c, t.nullable());
            }
        };
    }

    private Ty unsupported(Syntax.Pos p, String what) {
        report(Diag.at("U0901", p, what + " is not supported yet (planned for M1)"));
        return Ty.Prim.ERROR;
    }

    /** Checks statements in order; returns true when the block always returns. */
    private boolean block(List<Stmt> stmts, Env env, Ty ret, List<Ir.Stmt> out) {
        boolean terminates = false;
        for (Stmt s : stmts) {
            if (terminates) { report(Diag.at("U0211", s.pos(), "unreachable code: nothing before it lets control get here", "remove it, or the `return`, `break` or `continue` before it")); return true; }
            switch (s) {
                case Let l -> {
                    Ty declared = l.type() == null ? null : type(l.type());
                    if (declared != null && l.init() != null) markExpected(l.init(), declared);
                    Ir.Expr init = l.init() == null ? null : expr(l.init(), env);
                    Ty ty = declared != null ? declared : (init.ty() == Ty.Prim.NULL ? nullUntyped(l) : init.ty());
                    if (declared != null && init != null) { assign(declared, init.ty(), l.init().pos()); init = widen(declared, init); }
                    if (ty == Ty.Prim.UNIT) { report(Diag.at("U0202", l.pos(), "a `Unit` value cannot be stored in `" + l.name() + "`")); ty = Ty.Prim.ERROR; }
                    if (env.types.containsKey(l.name())) report(Diag.at("U0206", l.pos(), "`" + l.name() + "` is already defined here"));
                    int slot = env.next; env.next += ty.width();
                    env.types.put(l.name(), ty);
                    env.declared.put(l.name(), ty);
                    env.slots.put(l.name(), slot);
                    if (l.mutable()) env.mutable.add(l.name());
                    if (init == null) env.uninit.add(l.name());
                    out.add(new Ir.Let(l.name(), slot, ty, init));
                }
                case Assign a when !env.declared.containsKey(a.name()) && curClass != null && env.types.containsKey("this") && curClass.field(a.name()) != null -> {
                    assignField(thisLocal(env), curClass.field(a.name()), a.pos(), a.value(), true, env, out);
                }
                case AssignMember am when am.recv() instanceof Name cn && !env.types.containsKey(cn.name()) && classes.containsKey(cn.name()) && isJavaClass(classes.get(cn.name())) ->
                    javaFieldWrite(am, classes.get(cn.name()), null, env, out);               // `Constructors.observed = x`: a static field of a Java class
                case AssignMember am -> {
                    boolean thisRecv = am.recv() instanceof Name tn && tn.name().equals("this") && env.types.containsKey("this");
                    Ir.Expr recv = thisRecv ? thisLocal(env) : expr(am.recv(), env);
                    if (recv.ty() == Ty.Prim.ERROR) { expr(am.value(), env); }
                    else if (!(recv.ty() instanceof Ty.Ref r)) { report(Diag.at("U0202", am.pos(), "`" + recv.ty().show() + "` has no fields")); expr(am.value(), env); }
                    else if (r.nullable()) { report(Diag.at("U0304", am.pos(), "`." + am.name() + "` on `" + recv.ty().show() + "`, which can be null", "check it first: `if x == null { return ... }`")); expr(am.value(), env); }
                    else if (module.recordByClass(r.cls()) != null) { report(Diag.at("U0214", am.pos(), "`" + am.name() + "` is a component of a record and cannot be assigned", "records are immutable: build a new one")); expr(am.value(), env); }
                    else if (module.classByClass(r.cls()) == null) javaFieldWrite(am, r.cls(), recv, env, out);
                    else {
                        Module.FieldSym f = module.classByClass(r.cls()).field(am.name());
                        if (f == null) { report(Diag.at("U0203", am.pos(), "class `" + module.classByClass(r.cls()).ast.name() + "` has no field `" + am.name() + "`")); expr(am.value(), env); }
                        else assignField(recv, f, am.pos(), am.value(), thisRecv, env, out);
                    }
                }
                case SuperCall sc -> report(Diag.at("U0224", sc.pos(), "`super(...)` must be the first statement of an `init`"));
                case Assign a -> {
                    Ty t = env.declared.get(a.name());
                    if (t != null) markExpected(a.value(), t);
                    Ir.Expr v = expr(a.value(), env);
                    if (t == null) report(Diag.at("U0201", a.pos(), "unknown name `" + a.name() + "`"));
                    else {
                        if (!env.mutable.contains(a.name())) report(Diag.at("U0214", a.pos(), "`" + a.name() + "` cannot be assigned: it is not a `var`", "declare it with `var " + a.name() + " = ...`"));
                        else { assign(t, v.ty(), a.value().pos()); v = widen(t, v); }
                        // the new value decides what is known about the name: a non-null value makes it non-null, anything else forgets
                        env.types.put(a.name(), t instanceof Ty.Ref r && r.nullable() && v.ty() instanceof Ty.Ref vr && !vr.nullable() ? r.withNullable(false) : t);
                        env.uninit.remove(a.name());
                        out.add(new Ir.Assign(a.name(), env.slots.get(a.name()), t, v));
                    }
                }
                case While w -> {
                    forgetNarrowing(env, assignedNames(w.body()));         // the body may run before the condition is evaluated again
                    Ir.Expr cond = expr(w.cond(), env);
                    if (cond.ty() != Ty.Prim.BOOL && cond.ty() != Ty.Prim.ERROR) report(Diag.at("U0202", w.cond().pos(), "the condition must be `Bool`, not `" + cond.ty().show() + "`"));
                    Env bodyEnv = env.copy();
                    List<Ir.Stmt> bodyOut = new ArrayList<>();
                    loops.push(new boolean[1]);
                    block(w.body(), bodyEnv, ret, bodyOut);
                    boolean broke = loops.pop()[0];
                    out.add(new Ir.While(cond, bodyOut, List.of()));
                    env.next = Math.max(env.next, bodyEnv.next);
                    terminates |= w.cond() instanceof BoolLit bl && bl.value() && !broke;   // `while true` with no `break` never completes
                }
                case ForRange f -> {
                    Ir.Expr from = expr(f.from(), env), to = expr(f.to(), env);
                    for (Ir.Expr bound : List.of(from, to))
                        if (bound.ty() != Ty.Prim.INT && bound.ty() != Ty.Prim.ERROR) report(Diag.at("U0202", f.pos(), "the bounds of a range are `Int`, found `" + bound.ty().show() + "`"));
                    forgetNarrowing(env, assignedNames(f.body()));
                    int n = hidden++;
                    String hi = "$i" + n, he = "$end" + n;
                    int iSlot = env.next++, endSlot = env.next++;
                    out.add(new Ir.Let(hi, iSlot, Ty.Prim.INT, from));
                    out.add(new Ir.Let(he, endSlot, Ty.Prim.INT, to));
                    Env bodyEnv = env.copy();
                    if (bodyEnv.types.containsKey(f.var())) report(Diag.at("U0206", f.pos(), "`" + f.var() + "` is already defined here"));
                    int vSlot = bodyEnv.next++;
                    bodyEnv.types.put(f.var(), Ty.Prim.INT); bodyEnv.declared.put(f.var(), Ty.Prim.INT); bodyEnv.slots.put(f.var(), vSlot);
                    List<Ir.Stmt> bodyOut = new ArrayList<>();
                    bodyOut.add(new Ir.Let(f.var(), vSlot, Ty.Prim.INT, new Ir.Local(hi, iSlot, Ty.Prim.INT)));
                    loops.push(new boolean[1]);
                    block(f.body(), bodyEnv, ret, bodyOut);
                    loops.pop();
                    Ir.Expr cond = new Ir.Bin("<", new Ir.Local(hi, iSlot, Ty.Prim.INT), new Ir.Local(he, endSlot, Ty.Prim.INT), Ty.Prim.BOOL);
                    Ir.Stmt step = new Ir.Assign(hi, iSlot, Ty.Prim.INT, new Ir.Bin("+", new Ir.Local(hi, iSlot, Ty.Prim.INT), new Ir.Lit(1, Ty.Prim.INT), Ty.Prim.INT));
                    out.add(new Ir.While(cond, bodyOut, List.of(step)));
                    env.next = Math.max(env.next, bodyEnv.next);
                }
                case ForIn f -> {
                    Ir.Expr coll = expr(f.collection(), env);
                    if (coll.ty() == Ty.Prim.ERROR) break;
                    if (coll.ty() instanceof Ty.Ref ar && ar.isArray() && !ar.nullable()) {          // an index loop: the array, its length and the index are read once
                        Ty elem = ar.args().get(0);
                        forgetNarrowing(env, assignedNames(f.body()));
                        int n = hidden++;
                        String an = "$a" + n, in = "$i" + n, en = "$n" + n;
                        int aSlot = env.next++, iSlot = env.next++, nSlot = env.next++;
                        Ir.Expr arrL = new Ir.Local(an, aSlot, ar), idxL = new Ir.Local(in, iSlot, Ty.Prim.INT);
                        out.add(new Ir.Let(an, aSlot, ar, coll));
                        out.add(new Ir.Let(in, iSlot, Ty.Prim.INT, new Ir.Lit(0, Ty.Prim.INT)));
                        out.add(new Ir.Let(en, nSlot, Ty.Prim.INT, new Ir.ArrayLen(arrL)));
                        Env bodyEnv = env.copy();
                        if (bodyEnv.types.containsKey(f.var())) report(Diag.at("U0206", f.pos(), "`" + f.var() + "` is already defined here"));
                        int vSlot = bodyEnv.next; bodyEnv.next += elem.width();
                        bodyEnv.types.put(f.var(), elem); bodyEnv.declared.put(f.var(), elem); bodyEnv.slots.put(f.var(), vSlot);
                        List<Ir.Stmt> bodyOut = new ArrayList<>();
                        bodyOut.add(new Ir.Let(f.var(), vSlot, elem, arrayRead(arrL, idxL)));
                        loops.push(new boolean[1]);
                        block(f.body(), bodyEnv, ret, bodyOut);
                        loops.pop();
                        Ir.Expr cond = new Ir.Bin("<", idxL, new Ir.Local(en, nSlot, Ty.Prim.INT), Ty.Prim.BOOL);
                        Ir.Stmt step = new Ir.Assign(in, iSlot, Ty.Prim.INT, new Ir.Bin("+", idxL, new Ir.Lit(1, Ty.Prim.INT), Ty.Prim.INT));
                        out.add(new Ir.While(cond, bodyOut, List.of(step)));
                        env.next = Math.max(env.next, bodyEnv.next);
                        break;
                    }
                    if (!(coll.ty() instanceof Ty.Ref cr && cr.cls().equals(Ty.LIST) && cr.args().size() == 1 && !cr.nullable())) {
                        report(Diag.at("U0202", f.collection().pos(), "`for x in ...` goes over a list `[T]`, a `MutList[T]` or an `Array[T]`, found `" + coll.ty().show() + "`", "a range works too: `for i in 0..n { ... }`"));
                        break;
                    }
                    Ty elem = ((Ty.Ref) coll.ty()).args().get(0);
                    forgetNarrowing(env, assignedNames(f.body()));
                    String itName = "$it" + hidden++;
                    Ty iterTy = new Ty.Ref("java/util/Iterator", false);
                    int itSlot = env.next++;
                    out.add(new Ir.Let(itName, itSlot, iterTy, new Ir.Call("interface", "java/util/List", "iterator", "()Ljava/util/Iterator;", coll, List.of(), iterTy, false)));
                    Env bodyEnv = env.copy();
                    if (bodyEnv.types.containsKey(f.var())) report(Diag.at("U0206", f.pos(), "`" + f.var() + "` is already defined here"));
                    int vSlot = bodyEnv.next; bodyEnv.next += elem.width();
                    bodyEnv.types.put(f.var(), elem); bodyEnv.declared.put(f.var(), elem); bodyEnv.slots.put(f.var(), vSlot);
                    Ir.Expr it = new Ir.Local(itName, itSlot, iterTy);
                    // An element is checked when it is read; a `MutList[?T]` (a contract said its elements may be null) is not.
                    Ir.Expr next = elem.isNullableRef() ? new Ir.Call("interface", "java/util/Iterator", "next", "()Ljava/lang/Object;", it, List.of(), new Ty.Ref("java/lang/Object", true), false)
                                                        : new Ir.Call("interface", "java/util/Iterator", "next", "()Ljava/lang/Object;", it, List.of(), OBJECT_NONNULL, true);
                    List<Ir.Stmt> bodyOut = new ArrayList<>();
                    bodyOut.add(new Ir.Let(f.var(), vSlot, elem, fromList(next, elem)));
                    loops.push(new boolean[1]);
                    block(f.body(), bodyEnv, ret, bodyOut);
                    loops.pop();
                    out.add(new Ir.While(new Ir.Call("interface", "java/util/Iterator", "hasNext", "()Z", it, List.of(), Ty.Prim.BOOL, false), bodyOut, List.of()));
                    env.next = Math.max(env.next, bodyEnv.next);
                }
                case Break b -> {
                    if (loops.isEmpty()) report(Diag.at("U0217", b.pos(), "`break` outside a loop"));
                    else loops.peek()[0] = true;
                    out.add(new Ir.Break());
                    terminates = true;
                }
                case Continue c -> {
                    if (loops.isEmpty()) report(Diag.at("U0217", c.pos(), "`continue` outside a loop"));
                    out.add(new Ir.Continue());
                    terminates = true;
                }
                case Return r -> {
                    if (inInit) report(Diag.at("U0901", r.pos(), "`return` inside an `init` is not supported yet"));
                    if (r.value() == null && isResult(ret) && ((Ty.Ref) ret).args().get(0) == Ty.Prim.UNIT) {      // `Result[Unit, E]`: a bare `return` is success
                        out.add(new Ir.Return(new Ir.Call("static", Ty.RESULT, "ok", "(Ljava/lang/Object;)L" + Ty.RESULT + ";", null,
                                List.of(new Ir.JavaField(null, "uira/rt/Unit", "INSTANCE", "Luira/rt/Unit;", new Ty.Ref("uira/rt/Unit", false), false)), ret, false)));
                    } else if (r.value() == null) {
                        if (ret != Ty.Prim.UNIT) report(Diag.at("U0202", r.pos(), "`return` needs a `" + ret.show() + "`"));
                        out.add(new Ir.Return(null));
                    } else if (r.value() instanceof Call fc && fc.recv() == null && fc.name().equals("fail") && !isDeclared("fail")) {
                        out.add(new Ir.Return(failExpr(fc, ret, env)));
                    } else {
                        markExpected(r.value(), ret);
                        Ir.Expr v = expr(r.value(), env);
                        if (ret == Ty.Prim.UNIT) report(Diag.at("U0202", r.pos(), "this function returns nothing, but `return` has a value"));
                        else v = returned(ret, v, r.value().pos());
                        out.add(new Ir.Return(v));
                    }
                    terminates = true;
                }
                case Do d -> {
                    Ir.Expr e = expr(d.expr(), env);
                    if (isResult(e.ty())) report(Diag.at("U0306", d.expr().pos(), "this `" + e.ty().show() + "` is dropped", "use `?` to propagate the error, `when` on it, or keep it in a binding"));
                    out.add(new Ir.Do(e));
                }
                case UnitBody u -> {                                      // `f() = expr`: no `->` means `Unit` (ADR 0022)
                    Ir.Expr e = expr(u.expr(), env);
                    if (e.ty() != Ty.Prim.UNIT && e.ty() != Ty.Prim.ERROR)
                        report(Diag.at("U0202", u.expr().pos(), "this function returns nothing, but its body `= expr` is a `" + e.ty().show() + "`", "write `-> " + e.ty().show() + "` after the parameters"));
                    out.add(new Ir.Do(e));
                }
                case If i -> terminates |= ifStmt(i, env, ret, out);
            }
        }
        return terminates;
    }

    private Ty nullUntyped(Let l) {
        report(Diag.at("U0202", l.pos(), "`" + l.name() + "` is `null` with no type", "write the type, for example `let " + l.name() + ": ?String = null`"));
        return Ty.Prim.ERROR;
    }

    private boolean ifStmt(If i, Env env, Ty ret, List<Ir.Stmt> out) {
        Ir.Expr cond = expr(i.cond(), env);
        if (cond.ty() != Ty.Prim.BOOL && cond.ty() != Ty.Prim.ERROR) report(Diag.at("U0202", i.cond().pos(), "the condition must be `Bool`, not `" + cond.ty().show() + "`"));
        // `x == null` / `x != null` on a local nullable variable narrows it in one of the branches.
        String narrowed = null; boolean nonNullWhenTrue = false;
        if (i.cond() instanceof Bin b && (b.op().equals("==") || b.op().equals("!=")) && b.left() instanceof Name n && b.right() instanceof NullLit
                && env.types.get(n.name()) instanceof Ty.Ref r && r.nullable()) {
            narrowed = n.name(); nonNullWhenTrue = b.op().equals("!=");
        }
        Env thenEnv = env.copy(), elseEnv = env.copy();
        if (narrowed != null) (nonNullWhenTrue ? thenEnv : elseEnv).types.put(narrowed, env.types.get(narrowed).withNullable(false));
        List<Ir.Stmt> thenOut = new ArrayList<>(), elseOut = new ArrayList<>();
        Set<String> maybeBefore = new HashSet<>(maybeSet);
        boolean thenEnds = block(i.then(), thenEnv, ret, thenOut);
        Set<String> maybeThen = maybeSet;
        maybeSet = new HashSet<>(maybeBefore);
        boolean elseEnds = block(i.otherwise(), elseEnv, ret, elseOut);
        Set<String> maybeElse = maybeSet;
        maybeSet = new HashSet<>();                                     // only the branches that reach what follows count
        if (!thenEnds || thenEnds && elseEnds) maybeSet.addAll(maybeThen);
        if (!elseEnds || thenEnds && elseEnds) maybeSet.addAll(maybeElse);
        out.add(new Ir.If(cond, thenOut, elseOut));
        // A `var x T` is assigned after the `if` only if every branch that continues assigned it.
        if (!(thenEnds && elseEnds)) {
            Set<String> still = new HashSet<>();
            if (!thenEnds) still.addAll(thenEnv.uninit);
            if (!elseEnds) still.addAll(elseEnv.uninit);
            still.retainAll(env.declared.keySet());
            env.uninit.clear(); env.uninit.addAll(still);
        }
        // What a branch assigns is no longer narrowed after the `if`.
        Set<String> assignedThen = assignedNames(i.then()), assignedElse = assignedNames(i.otherwise());
        Set<String> assignedAny = new HashSet<>(assignedThen); assignedAny.addAll(assignedElse);
        forgetNarrowing(env, assignedAny);
        // After the `if`, a variable is non-null if the branch where it could be null always ends (and the other did not assign it).
        if (narrowed != null) {
            boolean nullBranchEnds = nonNullWhenTrue ? elseEnds : thenEnds;
            boolean survivorAssigns = (nonNullWhenTrue ? assignedThen : assignedElse).contains(narrowed);
            if (nullBranchEnds && !survivorAssigns) env.types.put(narrowed, env.types.get(narrowed).withNullable(false));
        }
        env.next = Math.max(env.next, Math.max(thenEnv.next, elseEnv.next));
        return thenEnds && elseEnds;
    }

    /** `to` must accept `from`. A `?T` is not a `T` (U0301). */
    private static boolean isResult(Ty t) { return t instanceof Ty.Ref r && r.cls().equals(Ty.RESULT) && r.args().size() == 2 && !r.nullable() && !r.readOnly(); }

    private void assign(Ty to, Ty from, Syntax.Pos at) {
        if (to == Ty.Prim.ERROR || from == Ty.Prim.ERROR) return;
        if (isResult(to) && !isResult(from) && from != Ty.Prim.NULL && from != Ty.Prim.UNIT) {      // a `T` is wrapped only at a `return` (ADR 0023): anywhere else the program writes `Ok(...)`
            report(Diag.at("U0202", at, "expected `" + to.show() + "`, found `" + from.show() + "`", "write `Ok(...)`: a plain value becomes a `Result` only at the `return` of a function"));
            return;
        }
        if (to instanceof Ty.Ref t && from == Ty.Prim.NULL) {
            if (!t.nullable()) report(Diag.at("U0301", at, "`null` is not a `" + to.show() + "`", "make the type `?" + to.show() + "`"));
            return;
        }
        if (to instanceof Ty.Ref t && from instanceof Ty.Ref f) {
            boolean sub = isSub(f.cls(), t.cls()) || f.isList() && listMayFlowTo(t.cls());      // `[T]` is a `List<T>`, so an `Iterable<T>`
            if (!sub || !t.args().isEmpty() && !t.args().equals(f.args())) { report(Diag.at("U0202", at, "expected `" + to.show() + "`, found `" + from.show() + "`")); return; }
            if (!t.args().isEmpty() && !t.readOnly() && f.readOnly() && !listMayFlowTo(t.cls())) {          // a view cannot be written through
                report(Diag.at("U0202", at, "a read-only list `" + from.show() + "` is not a `" + to.show() + "`", "M1 has no mutable copy yet"));
                return;
            }
            if (f.isList() && t.args().isEmpty() && !listMayFlowTo(t.cls())) {       // a read-only list must not reach Java code that can modify it (ADR 0006)
                report(Diag.at("U0202", at, "a list `" + from.show() + "` cannot be passed as `" + to.show() + "`: Java code could modify it", "M1 has no mutable copy yet"));
                return;
            }
            if (!t.nullable() && f.nullable()) report(Diag.at("U0301", at, "`" + from.show() + "` where `" + to.show() + "` is required",
                    "check it first: `if x == null { return ... }`, or have a stub say that Java never returns null"));
            return;
        }
        if (to == Ty.Prim.LONG && from == Ty.Prim.INT) return;        // widening is implicit (ADR 0005); `widen` inserts the conversion
        if (to != from) report(Diag.at("U0202", at, "expected `" + to.show() + "`, found `" + from.show() + "`"));
    }

    /**
     * The value of a `return`: success injection (ADR 0023, narrow): in a function that returns a `Result[T, E]`, a plain `T` becomes `Result.ok(value)`, once. A `Result`
     * inside a `Result` is never wrapped for you (write `Ok(...)`); a `Result[Unit, E]` is returned with a bare `return` or `Ok()`.
     */
    private Ir.Expr returned(Ty ret, Ir.Expr v, Syntax.Pos at) {
        if (isResult(ret) && !isResult(v.ty()) && v.ty() != Ty.Prim.NULL && v.ty() != Ty.Prim.UNIT && v.ty() != Ty.Prim.ERROR) {
            Ty ok = ((Ty.Ref) ret).args().get(0);
            if (ok == Ty.Prim.UNIT) { report(Diag.at("U0202", at, "expected `" + ret.show() + "`, found `" + v.ty().show() + "`", "a `Result[Unit, E]` is returned with a bare `return` or `return Ok()`")); return v; }
            if (isResult(ok)) { report(Diag.at("U0202", at, "expected `" + ret.show() + "`, found `" + v.ty().show() + "`", "a `Result` inside a `Result` is never wrapped for you: write `Ok(...)`")); return v; }
            assign(ok, v.ty(), at);
            Ir.Expr boxedOk = boxed(widen(ok, v));
            return new Ir.Call("static", Ty.RESULT, "ok", "(Ljava/lang/Object;)L" + Ty.RESULT + ";", null, List.of(boxedOk), ret, false);
        }
        assign(ret, v.ty(), at);
        return widen(ret, v);
    }

    /** `e` is written for a value of type `t`: `Ok(...)` and `Err(...)` read their `Result` type from here, also through `if`, `when` and `??`. */
    private void markExpected(Expr e, Ty t) {
        if (!isResult(t)) return;
        expected.put(e, t);
        if (e instanceof IfExpr x) { markExpected(x.then(), t); markExpected(x.otherwise(), t); }
        else if (e instanceof Match m) for (Arm a : m.arms()) markExpected(a.body(), t);
        else if (e instanceof Coalesce c) markExpected(c.right(), t);
    }

    /** `Ok(value)` and `Err(error)`: constructors of the library `Result`; the type comes from where they are written (a `return` or a binding with a type). */
    private Ir.Expr resultCtor(Call c, Env env) {
        Ir.Expr bad = new Ir.Lit(0, Ty.Prim.ERROR);
        Ty want = expected.get(c);
        if (want == null) {
            report(Diag.at("U0202", c.pos(), "`" + c.name() + "(...)` needs to know which `Result` it builds", "write it at a `return`, or give the binding a type: `r Result[Int, Error] = " + c.name() + "(...)`"));
            for (Expr a : c.args()) expr(a, env);
            return bad;
        }
        if (c.name().equals("Err")) return failExpr(c, want, env);
        Ty ok = ((Ty.Ref) want).args().get(0);
        int want1 = ok == Ty.Prim.UNIT ? 0 : 1;
        if (c.args().size() != want1) { report(Diag.at("U0204", c.pos(), "`Ok` takes " + want1 + " argument" + (want1 == 1 ? "" : "s") + ", not " + c.args().size(), ok == Ty.Prim.UNIT ? "a `Result[Unit, E]` is `Ok()`" : null)); for (Expr a : c.args()) expr(a, env); return bad; }
        if (ok == Ty.Prim.UNIT)
            return new Ir.Call("static", Ty.RESULT, "ok", "(Ljava/lang/Object;)L" + Ty.RESULT + ";", null,
                    List.of(new Ir.JavaField(null, "uira/rt/Unit", "INSTANCE", "Luira/rt/Unit;", new Ty.Ref("uira/rt/Unit", false), false)), want, false);
        Ir.Expr a = expr(c.args().get(0), env);
        if (a.ty() == Ty.Prim.ERROR) return bad;
        assign(ok, a.ty(), c.args().get(0).pos());
        return new Ir.Call("static", Ty.RESULT, "ok", "(Ljava/lang/Object;)L" + Ty.RESULT + ";", null, List.of(boxed(widen(ok, a))), want, false);
    }

    /** The conversion the implicit widening `Int` to `Long` needs, after `assign` accepted the pair. */
    private static Ir.Expr widen(Ty to, Ir.Expr v) {
        return to == Ty.Prim.LONG && v.ty() == Ty.Prim.INT ? new Ir.Widen(v) : v;
    }

    // ---- lists: `[T]` is a read-only `java.util.List<T>`; `Int`, `Bool` and `Long` elements are boxed ----

    private static String boxOf(Ty t) { return t == Ty.Prim.INT ? "java/lang/Integer" : t == Ty.Prim.BOOL ? "java/lang/Boolean" : "java/lang/Long"; }

    /** The value stored in the list: an `Int`, `Bool` or `Long` is boxed. */
    private static Ir.Expr boxed(Ir.Expr v) {
        if (!(v.ty() == Ty.Prim.INT || v.ty() == Ty.Prim.BOOL || v.ty() == Ty.Prim.LONG)) return v;
        String box = boxOf(v.ty());
        return new Ir.Call("static", box, "valueOf", "(" + descriptor(v.ty()) + ")L" + box + ";", null, List.of(v), new Ty.Ref(box, false), false);
    }

    /** A value read out of the list as `Object` (non-null, checked at the boundary), turned into `elem`. */
    private static Ir.Expr fromList(Ir.Expr obj, Ty elem) {
        if (!(elem == Ty.Prim.INT || elem == Ty.Prim.BOOL || elem == Ty.Prim.LONG)) return new Ir.Cast(obj, elem);
        String box = boxOf(elem), prim = elem == Ty.Prim.INT ? "int" : elem == Ty.Prim.BOOL ? "boolean" : "long";
        return new Ir.Call("virtual", box, prim + "Value", "()" + descriptor(elem), new Ir.Cast(obj, new Ty.Ref(box, false)), List.of(), elem, false);
    }

    private static final Ty OBJECT_NONNULL = new Ty.Ref("java/lang/Object", false);

    /** `MutList[String]()`: an `ArrayList` (a `LinkedHashMap`, a `LinkedHashSet`) typed as the Java interface with its arguments (ADR 0006). */
    private Ir.Expr construct(Construct k, Env env) {
        Ty.MutKind mk = Ty.mutNamed(k.name());
        if (mk == null) return javaConstruct(k, env);
        if (k.typeArgs().size() != mk.arity()) { report(Diag.at("U0202", k.pos(), "`" + mk.name() + "` takes " + mk.arity() + " type argument" + (mk.arity() == 1 ? "" : "s") + ", not " + k.typeArgs().size())); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (!k.args().isEmpty()) { report(Diag.at("U0204", k.pos(), "`" + mk.name() + "(...)` takes no arguments yet")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        List<Ty> targs = new ArrayList<>();
        for (TypeRef a : k.typeArgs()) { Ty x = typeArg(a); if (x == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR); targs.add(x); }
        return new Ir.Cast(new Ir.New(mk.impl(), "()V", List.of(), new Ty.Ref(mk.impl(), false)), new Ty.Ref(mk.iface(), false, targs, false));
    }

    private Ty.Ref ctorTy;                    // while a Java constructor call is resolved: the class with its type arguments
    private boolean superMode;                // that call is `super(...)` of a subclass: protected constructors count too

    /**
     * `Hostile.Box[String]()`, `Pair[String, Int]("a", 1)`: a Java class given its type arguments and called (ADR 0019). Its constructors are resolved
     * like a static method's overloads, with the type arguments for its type parameters. The class must be public and concrete, and every type
     * parameter needs an argument. A class that takes no type parameter is built as `Name()` once that is supported; here the brackets are required.
     */
    private Ir.Expr javaConstruct(Construct k, Env env) {
        Ir.Expr bad = new Ir.Lit(0, Ty.Prim.ERROR);
        String cls = classNamed(k.name());
        if (cls == null || java.find(cls).isEmpty()) { report(Diag.at("U0203", k.pos(), "unknown class `" + k.name() + "`", "import it, or use `MutList`, `MutMap` or `MutSet`")); return bad; }
        String simple = cls.substring(cls.lastIndexOf('/') + 1);
        if (java.isInterface(cls) || java.isAbstract(cls)) { report(Diag.at("U0203", k.pos(), "`" + simple + "` is " + (java.isInterface(cls) ? "an interface" : "abstract") + " and cannot be constructed")); return bad; }
        int tc = java.typeParamCount(cls);
        if (k.typeArgs().size() != tc) { report(Diag.at("U0202", k.pos(), "`" + simple + "` takes " + tc + " type argument" + (tc == 1 ? "" : "s") + ", not " + k.typeArgs().size())); return bad; }
        if (java.isInnerInstance(cls)) { report(Diag.at("U0901", k.pos(), "`" + simple + "` is an inner class: it needs an instance of its outer class, which is not supported yet", "a `static` nested class can be built")); return bad; }
        List<Ty> targs = new ArrayList<>();
        for (TypeRef a : k.typeArgs()) { Ty x = typeArg(a); if (x == Ty.Prim.ERROR) return bad; targs.add(x); }
        if (!withinBounds(cls, simple, targs, k)) return bad;
        List<Ir.Expr> args = new ArrayList<>();
        for (Expr a : k.args()) args.add(a instanceof Lambda ? new Ir.Lit(null, Ty.Prim.NULL) : expr(a, env));
        int before = diags.size();
        Ir.Expr r = javaNew(k.pos(), cls, targs, k.args(), args, env);
        for (Expr a : k.args())
            if (a instanceof Lambda l && !converted.contains(l)) {            // a lambda no constructor parameter took
                converted.add(l);
                if (diags.size() != before) return r;
                report(Diag.at("U0202", l.pos(), "a lambda can only be passed to a Java method or constructor whose parameter is a functional interface"));
                return bad;
            }
        return r;
    }

    /** The class a type argument stands for in a bound check: `Int` is `Integer`, and so on. */
    private static String boundClass(Ty t) {
        return switch (t) {
            case Ty.Prim p when p == Ty.Prim.INT -> "java/lang/Integer";
            case Ty.Prim p when p == Ty.Prim.LONG -> "java/lang/Long";
            case Ty.Prim p when p == Ty.Prim.BOOL -> "java/lang/Boolean";
            case Ty.Ref r -> r.isArray() ? "java/lang/Object" : r.cls();
            default -> "java/lang/Object";
        };
    }

    /** Every type argument must satisfy the bounds of its type parameter (`Bound<T extends Number>` takes `Int`, not `String`); a bound the prototype cannot read (another type variable, a parameterised type) is U0901. */
    private boolean withinBounds(String cls, String simple, List<Ty> targs, Construct k) {
        List<List<String>> bounds = java.typeParamBounds(cls);
        for (int i = 0; i < targs.size() && i < bounds.size(); i++)
            for (String b : bounds.get(i)) {
                if (b == null) { report(Diag.at("U0901", k.typeArgs().get(i).pos(), "`" + simple + "` has a type parameter bounded by another type variable or a parameterised type: not supported yet")); return false; }
                String have = boundClass(targs.get(i));
                boolean array = targs.get(i) instanceof Ty.Ref ar && ar.isArray();            // an array only fits `Object` here: the IR does not pass it as a `Serializable` yet
                if (array || !isSub(have, b)) {
                    report(Diag.at("U0202", k.typeArgs().get(i).pos(), "`" + targs.get(i).show() + "` is not a valid type argument for `" + simple + "`: it must be a `" + b.substring(b.lastIndexOf('/') + 1) + "`"));
                    return false;
                }
            }
        return true;
    }

    /** Is `cls` a Java class the program can construct (not one of the program's own classes, records or enums)? */
    private boolean isJavaClass(String cls) {
        return cls != null && module.classByClass(cls) == null && module.recordByClass(cls) == null && module.enumByClass(cls) == null && java.find(cls).isPresent();
    }

    /** `Name(args)` or `Outer.Name(args)` for a Java class that takes no type parameters: arguments are already checked. */
    private Ir.Expr javaConstructPlain(Syntax.Pos pos, String cls, List<Expr> ast, List<Ir.Expr> args, Env env) {
        String simple = cls.substring(cls.lastIndexOf('/') + 1);
        if (java.isInterface(cls) || java.isAbstract(cls)) { report(Diag.at("U0203", pos, "`" + simple + "` is " + (java.isInterface(cls) ? "an interface" : "abstract") + " and cannot be constructed")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        int tc = java.typeParamCount(cls);
        if (tc != 0) { report(Diag.at("U0202", pos, "`" + simple + "` takes " + tc + " type argument" + (tc == 1 ? "" : "s") + ", not 0", "write them: `" + simple + "[...](...)`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        return javaNew(pos, cls, List.of(), ast, args, env);
    }

    private Ir.Expr javaNew(Syntax.Pos pos, String cls, List<Ty> targs, List<Expr> ast, List<Ir.Expr> args, Env env) {
        boolean badArgs = args.stream().anyMatch(a -> a.ty() == Ty.Prim.ERROR);
        Ty.Ref self = new Ty.Ref(cls, false, targs, false);
        Ty.Ref saved = ctorTy;
        ctorTy = self;
        argEnv = env;
        try { return member(new Call(pos, null, "<init>", ast), cls, new Ir.Lit(null, self), args, badArgs, false); }
        finally { ctorTy = saved; }
    }

    /** `super(args)` of a class that extends a Java class: the constructor is chosen like any Java overload (ADR 0019), protected ones included. */
    private Ir.Stmt javaSuperInit(Module.ClassSym cs, Syntax.Pos at, List<Expr> ast, List<Ir.Expr> args, Env env) {
        boolean saved = superMode;
        superMode = true;
        int before = diags.size();
        Ir.Expr r;
        try { r = javaNew(at, cs.javaSuper, List.of(), ast, args, env); } finally { superMode = saved; }
        for (Expr a : ast)
            if (a instanceof Lambda l && !converted.contains(l)) {            // a lambda no constructor parameter took
                converted.add(l);
                if (diags.size() == before) report(Diag.at("U0202", l.pos(), "a lambda can only be passed to a Java method or constructor whose parameter is a functional interface"));
                return new Ir.SuperInit(cs.javaSuper, "()V", List.of());
            }
        if (r instanceof Ir.New n) return new Ir.SuperInit(cs.javaSuper, n.desc(), n.args());
        if (diags.size() == before && args.stream().noneMatch(a -> a.ty() == Ty.Prim.ERROR)) report(Diag.at("U0224", at, "no constructor of `" + cs.javaSuper.substring(cs.javaSuper.lastIndexOf('/') + 1) + "` takes these arguments"));
        return new Ir.SuperInit(cs.javaSuper, "()V", List.of());          // after an error: the program is not emitted
    }

    private Ir.Expr unsupportedExpr(Syntax.Pos at, String what) { unsupported(at, what); return new Ir.Lit(0, Ty.Prim.ERROR); }

    private Ir.Expr listLit(ListLit l, Env env) {
        List<Ir.Expr> items = new ArrayList<>();
        for (Expr x : l.items()) items.add(expr(x, env));
        if (items.stream().anyMatch(x -> x.ty() == Ty.Prim.ERROR)) return new Ir.Lit(0, Ty.Prim.ERROR);
        if (items.isEmpty()) {
            report(Diag.at("U0202", l.pos(), "the element type of `[]` is unknown", "M1 infers it from the elements: write at least one"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        Ty elem = items.get(0).ty();
        if (elem == Ty.Prim.NULL || elem == Ty.Prim.UNIT || elem.isNullableRef()) {
            report(Diag.at("U0202", l.items().get(0).pos(), "a list element cannot be `" + elem.show() + "`"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        for (int k = 1; k < items.size(); k++) {
            Ty t = items.get(k).ty();
            if (t == Ty.Prim.NULL || t.isNullableRef()) { report(Diag.at("U0301", l.items().get(k).pos(), "a list of `" + elem.show() + "` cannot hold `" + t.show() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
            int before = diags.size();
            assign(elem, t, l.items().get(k).pos());
            if (diags.size() != before) return new Ir.Lit(0, Ty.Prim.ERROR);
            items.set(k, widen(elem, items.get(k)));
        }
        String builder = "uira/rt/ListBuilder";
        Ir.Expr chain = new Ir.New(builder, "()V", List.of(), new Ty.Ref(builder, false));
        for (Ir.Expr item : items)
            chain = new Ir.Call("virtual", builder, "add", "(Ljava/lang/Object;)L" + builder + ";", chain, List.of(boxed(item)), new Ty.Ref(builder, false), false);
        return new Ir.Call("virtual", builder, "build", "()Ljava/util/List;", chain, List.of(), Ty.list(elem), false);
    }

    /** Element `idx` of a Java array as Uira reads it: a non-null reference is checked (Java can store null anywhere), a boxed `Integer` is unboxed after that check. */
    private static Ir.Expr arrayRead(Ir.Expr arr, Ir.Expr idx) {
        Ty.Ref ar = (Ty.Ref) arr.ty();
        Ty elem = ar.args().get(0);
        if (elem == Ty.Prim.INT || elem == Ty.Prim.LONG || elem == Ty.Prim.BOOL) {
            if (!ar.boxedElems()) return new Ir.ArrayGet(arr, idx, elem, false);
            String box = boxOf(elem), prim = elem == Ty.Prim.INT ? "int" : elem == Ty.Prim.BOOL ? "boolean" : "long";
            Ir.Expr raw = new Ir.ArrayGet(arr, idx, new Ty.Ref(box, false), true);
            return new Ir.Call("virtual", box, prim + "Value", "()" + descriptor(elem), raw, List.of(), elem, false);
        }
        Ty.Ref er = (Ty.Ref) elem;
        return new Ir.ArrayGet(arr, idx, er, !er.nullable());
    }

    /** `get`, `set` and `size` on an `Array[T]`. An index out of range is Java's `ArrayIndexOutOfBoundsException`, a panic. */
    private Ir.Expr arrayMethod(Call c, Ty.Ref arr, Ir.Expr recv, List<Ir.Expr> args, boolean badArgs) {
        if (badArgs) return new Ir.Lit(0, Ty.Prim.ERROR);
        Ty elem = arr.args().get(0);
        int want = switch (c.name()) { case "size" -> 0; case "get" -> 1; case "set" -> 2; default -> -1; };
        if (want < 0) { report(Diag.at("U0901", c.pos(), "`Array[T]` has `get`, `set` and `size` in M2, not `" + c.name() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (args.size() != want) { report(Diag.at("U0204", c.pos(), "`" + c.name() + "` takes " + want + " argument" + (want == 1 ? "" : "s") + ", not " + args.size())); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (want > 0 && args.get(0).ty() != Ty.Prim.INT) { report(Diag.at("U0202", c.args().get(0).pos(), "the index is an `Int`, found `" + args.get(0).ty().show() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        switch (c.name()) {
            case "size" -> { return new Ir.ArrayLen(recv); }
            case "get" -> { return arrayRead(recv, args.get(0)); }
            default -> {
                int before = diags.size();
                assign(elem, args.get(1).ty(), c.args().get(1).pos());
                if (diags.size() != before) return new Ir.Lit(0, Ty.Prim.ERROR);
                Ir.Expr v = widen(elem, args.get(1));
                return new Ir.ArraySet(recv, args.get(0), arr.boxedElems() ? boxed(v) : v);
            }
        }
    }

    /** `get`, `size` and `isEmpty` on a `[T]`. */
    private Ir.Expr listMethod(Call c, Ty.Ref list, Ir.Expr recv, List<Ir.Expr> args, boolean badArgs) {
        Ty elem = list.args().get(0);
        if (badArgs) return new Ir.Lit(0, Ty.Prim.ERROR);
        switch (c.name()) {
            case "get" -> {
                if (args.size() != 1) { report(Diag.at("U0204", c.pos(), "`get` takes 1 argument, not " + args.size())); return new Ir.Lit(0, Ty.Prim.ERROR); }
                if (args.get(0).ty() != Ty.Prim.INT) { report(Diag.at("U0202", c.args().get(0).pos(), "the index is an `Int`, found `" + args.get(0).ty().show() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                Ir.Expr raw = new Ir.Call("interface", "java/util/List", "get", "(I)Ljava/lang/Object;", recv, args, OBJECT_NONNULL, true);   // an index out of range panics
                return fromList(raw, elem);
            }
            case "size", "isEmpty" -> {
                if (!args.isEmpty()) { report(Diag.at("U0204", c.pos(), "`" + c.name() + "` takes no arguments")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                boolean size = c.name().equals("size");
                return new Ir.Call("interface", "java/util/List", c.name(), size ? "()I" : "()Z", recv, List.of(), size ? Ty.Prim.INT : Ty.Prim.BOOL, false);
            }
            default -> {
                report(Diag.at("U0901", c.pos(), "`[T]` has `get`, `size` and `isEmpty` in M1, not `" + c.name() + "`"));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
        }
    }

    private Ir.Expr expr(Expr e, Env env) {
        switch (e) {
            case Lambda l -> {
                report(Diag.at("U0202", l.pos(), "a lambda has no type of its own: pass it where a Java functional interface is expected", "for example `executor.submit { -> work() }`"));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            case ListLit l -> { return listLit(l, env); }
            case Construct k -> { return construct(k, env); }
            case IfExpr i -> { return ifExpr(i, env); }
            case Coalesce k -> { return coalesce(k, env); }
            case LongLit l -> {
                if (l.value().bitLength() > 63) { report(Diag.at("U0102", l.pos(), "integer literal `" + l.value() + "L` does not fit in `Long` (64 bits)")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                return new Ir.Lit(l.value().longValue(), Ty.Prim.LONG);
            }
            case IntLit l -> {
                if (l.value() > Integer.MAX_VALUE || l.value() < Integer.MIN_VALUE) { report(Diag.at("U0102", l.pos(), "integer literal `" + l.value() + "` does not fit in `Int` (32 bits)")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                return new Ir.Lit((int) l.value(), Ty.Prim.INT);
            }
            case StrLit l -> { return new Ir.Lit(l.value(), Ty.STRING); }
            case Interp in -> {
                List<Ir.Expr> parts = new ArrayList<>();
                boolean bad = false;
                for (Expr x : in.parts()) {
                    Ir.Expr p = expr(x, env);
                    Ty t = p.ty();
                    if (t == Ty.Prim.ERROR) { bad = true; continue; }
                    if (!(t.isInteger() || t == Ty.Prim.BOOL || t instanceof Ty.Ref)) {
                        report(Diag.at("U0202", x.pos(), "`{...}` in a string takes an Int, a Long, a Bool, a String or an object, not `" + t.show() + "`"));
                        bad = true;
                    } else parts.add(p);
                }
                return bad ? new Ir.Lit(0, Ty.Prim.ERROR) : new Ir.Concat(parts);
            }
            case Unary u -> {
                Ir.Expr x = expr(u.operand(), env);
                Ty want = u.op().equals("-") ? (x.ty() == Ty.Prim.LONG ? Ty.Prim.LONG : Ty.Prim.INT) : Ty.Prim.BOOL;
                if (x.ty() == Ty.Prim.ERROR) return x;
                if (x.ty() != want) { report(Diag.at("U0202", u.pos(), "`" + u.op() + "` needs a `" + want.show() + "`, found `" + x.ty().show() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                return u.op().equals("-") ? new Ir.Bin("-", new Ir.Lit(want == Ty.Prim.LONG ? (Object) 0L : (Object) 0, want), x, want)       // 0 - x: the checked subtraction panics on MIN
                                          : new Ir.Bin("==", x, new Ir.Lit(false, Ty.Prim.BOOL), Ty.Prim.BOOL);
            }
            case BoolLit l -> { return new Ir.Lit(l.value(), Ty.Prim.BOOL); }
            case NullLit l -> { return new Ir.Lit(null, Ty.Prim.NULL); }
            case Name n -> {
                if (n.name().equals("this") && env.types.containsKey("this") && thisUnsafe(env)) {
                    report(Diag.at("U0223", n.pos(), "`self` cannot be used here", THIS_HELP));
                    return new Ir.Lit(0, Ty.Prim.ERROR);
                }
                if (!env.types.containsKey(n.name()) && curClass != null && curClass.field(n.name()) != null && env.types.containsKey("this"))
                    return readField(thisLocal(env), curClass.field(n.name()), n.pos(), env, true);
                if (env.uninit.contains(n.name())) report(Diag.at("U0215", n.pos(), "`" + n.name() + "` can be read before it is assigned", "assign it on every path first, or give it a value where it is declared"));
                Ty t = env.types.get(n.name());
                if (t == null) {
                    report(Diag.at("U0201", n.pos(), "unknown name `" + n.name() + "`"));
                    return new Ir.Lit(0, Ty.Prim.ERROR);
                }
                return new Ir.Local(n.name(), env.slots.get(n.name()), t);
            }
            case Match m -> { return matchExpr(m, env); }
            case Propagate p -> {
                Ir.Expr op = expr(p.operand(), env);
                if (op.ty() == Ty.Prim.ERROR) return op;
                return propagateOf(op, env, p.pos());
            }
            case Member m -> {
                if (m.recv() instanceof Name en && !env.types.containsKey(en.name()) && enumNamed(en.name()) != null) {
                    Module.EnumSym es = enumNamed(en.name());
                    Module.VariantSym v = es.variant(m.name());
                    if (v == null) { report(Diag.at("U0203", m.pos(), "enum `" + es.ast.name() + "` has no variant `" + m.name() + "`", "its variants are " + String.join(", ", es.variants.stream().map(x -> x.name).toList()))); return new Ir.Lit(0, Ty.Prim.ERROR); }
                    if (!v.comps.isEmpty()) { report(Diag.at("U0216", m.pos(), "`" + es.ast.name() + "." + v.name + "` has " + v.comps.size() + " component" + (v.comps.size() == 1 ? "" : "s") + ": write `" + es.ast.name() + "." + v.name + "(...)`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                    return new Ir.Instance(v.cls, new Ty.Ref(es.cls, false));
                }
                if (m.recv() instanceof Name cn && !env.types.containsKey(cn.name()) && classes.containsKey(cn.name()) && module.classByClass(classes.get(cn.name())) == null
                        && module.recordByClass(classes.get(cn.name())) == null && module.enumByClass(classes.get(cn.name())) == null)
                    return javaField(m, classes.get(cn.name()), null);         // `NullReturns.field`: a static field of a Java class
                Ir.Expr recv = m.recv() instanceof Name tn && tn.name().equals("this") && env.types.containsKey("this") ? thisLocal(env) : expr(m.recv(), env);
                if (recv.ty() == Ty.Prim.ERROR) return recv;
                if (!(recv.ty() instanceof Ty.Ref r)) { report(Diag.at("U0202", m.pos(), "`" + recv.ty().show() + "` has no components")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                if (r.nullable()) { report(Diag.at("U0304", m.pos(), "`." + m.name() + "` on `" + recv.ty().show() + "`, which can be null", "check it first: `if x == null { return ... }`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                Module.ClassSym cls = module.classByClass(r.cls());
                if (cls != null) {
                    Module.FieldSym f = cls.field(m.name());
                    if (f == null && javaSuperOf(cls) != null && java.field(javaSuperOf(cls), m.name()).isPresent()) {
                        if (m.recv() instanceof Name tn && tn.name().equals("this") && thisUnsafe(env)) { report(Diag.at("U0223", m.pos(), "`self` cannot be used here", THIS_HELP)); return new Ir.Lit(0, Ty.Prim.ERROR); }
                        return javaField(m, javaSuperOf(cls), recv);
                    }      // a public field of the Java superclass
                    if (f == null) { report(Diag.at("U0203", m.pos(), "class `" + cls.ast.name() + "` has no field `" + m.name() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                    return readField(recv, f, m.pos(), env, m.recv() instanceof Name tn && tn.name().equals("this"));
                }
                Module.RecordSym rs = module.recordByClass(r.cls());
                if (rs == null) return javaField(m, r.cls(), recv);
                for (Ir.Param p : rs.comps)
                    if (p.name().equals(m.name())) return p.ty() == Ty.Prim.ERROR ? new Ir.Lit(0, Ty.Prim.ERROR) : new Ir.Call("virtual", rs.cls, m.name(), "()" + descriptor(p.ty()), recv, List.of(), p.ty(), false);
                report(Diag.at("U0203", m.pos(), "record `" + rs.ast.name() + "` has no component `" + m.name() + "`", "its components are " + String.join(", ", rs.comps.stream().map(Ir.Param::name).toList())));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            case Bin b -> { return bin(b, env); }
            case Call c -> { return call(c, env); }
        }
    }

    /**
     * `Cls.field` (`recv` null) or `x.field` on a Java class: a public field. A reference is `?T` unless a contract says non-null, and then
     * every read is checked: Java can store null in it at any time. The symbolic owner is the class the program names, as for calls.
     */
    private Ir.Expr javaField(Member m, String owner, Ir.Expr recv) {
        String simple = owner.substring(owner.lastIndexOf('/') + 1);
        if (java.find(owner).isEmpty()) { report(Diag.at("U0404", m.pos(), "class `" + owner.replace('/', '.') + "` is not on the classpath")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (!java.isPublic(owner)) { report(Diag.at("U0404", m.pos(), "class `" + owner.replace('/', '.') + "` is not public (the prototype reads public API only)")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        Optional<JavaIndex.Field> found = java.field(owner, m.name());
        if (found.isEmpty()) {
            report(Diag.at("U0203", m.pos(), "`" + simple + "` has no public field `" + m.name() + "` the prototype can read", recv == null ? "a static method is called: `" + simple + "." + m.name() + "()`" : "call its method instead: `x." + m.name() + "()`"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        JavaIndex.Field f = found.get();
        if (f.isStatic() != (recv == null)) {
            report(Diag.at("U0203", m.pos(), "`" + m.name() + "` is " + (f.isStatic() ? "a static field: read it as `" + simple + "." + m.name() + "`" : "an instance field of `" + simple + "`: read it from an object")));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (f.conflict() != null) report(Diag.at("U0401", m.pos(), "conflicting nullness contracts for " + f.conflict(), "remove one of them, or settle it with a stub"));
        return new Ir.JavaField(recv, owner, f.name(), f.desc(), f.ty(), f.checked());
    }

    private static final Set<String> OBJECT_METHODS =Set.of("getClass", "notify", "notifyAll", "wait", "clone", "finalize", "toString", "hashCode", "equals");

    private static String accessorName(Module.FieldSym f) { return accessor(f.ty == Ty.Prim.BOOL ? "is" : "get", f.name); }
    private static String accessorName(String prefix, Module.FieldSym f) { return accessor(prefix, f.name); }

    /** Can `this` of the class being constructed be used now? Not before `super(...)` returns, not while a field is unassigned, and not at all in an `open` class (a subclass has fields the superclass cannot see yet). */
    private boolean thisUnsafe(Env env) {
        return inInit && (beforeSuper || curClass.open || env.uninit.stream().anyMatch(u -> u.startsWith("this.")));
    }

    private static final String THIS_HELP = "in an `init`, `self` is usable once `super(...)` is done and every field is assigned, and never in an `open` class";

    private Ir.Expr thisLocal(Env env) { return new Ir.Local("this", 0, env.types.get("this")); }

    private static String accessor(String prefix, String field) { return prefix + Character.toUpperCase(field.charAt(0)) + field.substring(1); }

    /** Reads field `f` of `recv`: directly inside its own class, through its public getter elsewhere. */
    private Ir.Expr readField(Ir.Expr recv, Module.FieldSym f, Syntax.Pos at, Env env, boolean viaThis) {
        if (f.ty == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR);
        boolean own = curClass == f.owner;
        if (viaThis && inInit && beforeSuper) { report(Diag.at("U0223", at, "`self` does not exist yet: `super(...)` has not returned")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (!own && !f.pub) { report(Diag.at("U0228", at, "field `" + f.name + "` is private to `" + f.owner.ast.name() + "`", "declare it `pub " + (f.mutable ? "var" : "let") + " " + f.name + "` to expose it")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (viaThis && inInit && beforeSuper) {
            report(Diag.at("U0223", at, "`self` does not exist yet: `super(...)` has not returned"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (own && viaThis && inInit && env.uninit.contains("this." + f.name)) {
            report(Diag.at("U0215", at, "field `" + f.name + "` can be read before it is assigned", "assign it first"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (own) {
            boolean late = !inInit && lateReads(curClass) && f.ty instanceof Ty.Ref fr && !fr.nullable();      // only a Java constructor can run an override early (Uira's own are stopped by U0223), and deserialization skips constructors
            return new Ir.GetField(recv, f.owner.cls, f.name, f.ty, late);
        }
        String getter = accessor(f.ty == Ty.Prim.BOOL ? "is" : "get", f.name);
        return new Ir.Call("virtual", ((Ty.Ref) recv.ty()).cls(), getter, "()" + descriptor(f.ty), recv, List.of(), f.ty, false);
    }

    /** `recv.f = value`: a `let` only in an `init` (once), a `var` anywhere in its class, or through the public setter from outside. */
    private void assignField(Ir.Expr recv, Module.FieldSym f, Syntax.Pos at, Expr valueAst, boolean viaThis, Env env, List<Ir.Stmt> out) {
        markExpected(valueAst, f.ty);
        Ir.Expr v = expr(valueAst, env);
        boolean own = curClass == f.owner;
        boolean wasUninit = own && viaThis && inInit && env.uninit.contains("this." + f.name) && !maybeSet.contains(f.name) && loops.isEmpty();
        if (own && viaThis && inInit && !f.mutable) maybeSet.add(f.name);
        if (own && viaThis) env.uninit.remove("this." + f.name);       // even when this statement has an error: one mistake, one report
        if (!own && !f.pub) { report(Diag.at("U0228", at, "field `" + f.name + "` is private to `" + f.owner.ast.name() + "`")); return; }
        if (!f.mutable) {
            boolean first = wasUninit;
            if (!first) { report(Diag.at("U0214", at, "`" + f.name + "` is an immutable field: it is assigned once, in an `init`", "declare it `var` to change it later")); return; }
        }
        assign(f.ty, v.ty(), valueAst.pos());
        if (f.ty == Ty.Prim.ERROR || v.ty() == Ty.Prim.ERROR) return;
        v = widen(f.ty, v);                                   // success injection for a `Result` field, `Int` to `Long`
        if (own) {
            out.add(new Ir.SetField(recv, f.owner.cls, f.name, f.ty, v));
        } else out.add(new Ir.Do(new Ir.Call("virtual", ((Ty.Ref) recv.ty()).cls(), accessor("set", f.name), "(" + descriptor(f.ty) + ")V", recv, List.of(v), Ty.Prim.UNIT, false)));
    }

    /**
     * `x.field = v` or `JavaClass.field = v` for a public, non-final field of a Java class. The value must fit the field's type as Java code reads it
     * (a reference field is `?T` unless a contract says otherwise: null can be stored there, and a non-null contract refuses a nullable value).
     */
    private void javaFieldWrite(AssignMember am, String owner, Ir.Expr recv, Env env, List<Ir.Stmt> out) {
        Ir.Expr v = expr(am.value(), env);
        String simple = owner.substring(owner.lastIndexOf('/') + 1);
        Optional<JavaIndex.Field> found = java.field(owner, am.name());
        if (found.isEmpty()) { report(Diag.at("U0203", am.pos(), "`" + simple + "` has no public field `" + am.name() + "` the prototype can read")); return; }
        JavaIndex.Field f = found.get();
        if (f.isStatic() != (recv == null)) { report(Diag.at("U0203", am.pos(), "`" + am.name() + "` is " + (f.isStatic() ? "a static field: write it as `" + simple + "." + am.name() + " = ...`" : "an instance field of `" + simple + "`: write it on an object"))); return; }
        if (f.isFinal()) { report(Diag.at("U0214", am.pos(), "`" + am.name() + "` is a final field of `" + simple + "` and cannot be assigned")); return; }
        if (f.conflict() != null) { report(Diag.at("U0401", am.pos(), "conflicting nullness contracts for " + f.conflict(), "remove one of them, or settle it with a stub")); return; }
        if (v.ty() == Ty.Prim.ERROR) return;
        int before = diags.size();
        assign(f.ty(), v.ty(), am.value().pos());
        if (diags.size() != before) return;
        out.add(new Ir.SetJavaField(recv, owner, f.name(), f.desc(), f.ty(), widen(f.ty(), v)));
    }

    /** Can a field of `cs` be read before its constructor set it: a Java constructor can call an override, deserialization runs no constructor (ADR 0020)? */
    private static boolean lateReads(Module.ClassSym cs) { return javaSuperOf(cs) != null || cs.hasJavaSuper("java/io/Serializable"); }

    /** The Java class a program class extends, directly or through its program superclasses, or null. */
    private static String javaSuperOf(Module.ClassSym cs) {
        for (Module.ClassSym k = cs; k != null; k = k.superSym) if (k.javaSuper != null) return k.javaSuper;
        return null;
    }

    /** Does the Java superclass of `cs` have a public instance method `name` with `n` parameters? */
    private boolean inheritsJavaMethod(Module.ClassSym cs, String name, int n) {
        String js = javaSuperOf(cs);
        return js != null && java.methods(js, name).stream().anyMatch(m -> !m.isStatic() && m.params().size() == n);
    }

    private Ir.Expr callMethod(Call c, Module.ClassSym cs, Ir.Expr recv, List<Ir.Expr> args, boolean badArgs, Env env, boolean viaThis) {
        Module.MethodSym m = cs.method(c.name(), args.size());
        if (m == null && javaSuperOf(cs) != null) {                // a public method inherited from the Java superclass
            if (viaThis && thisUnsafe(env)) { report(Diag.at("U0223", c.pos(), "a method of `self` cannot be called here", THIS_HELP)); return new Ir.Lit(0, Ty.Prim.ERROR); }
            argEnv = env;
            return member(c, javaSuperOf(cs), recv, args, badArgs, false);
        }
        if (m == null) {
            report(Diag.at("U0203", c.pos(), "class `" + cs.ast.name() + "` has no method `" + c.name() + "` with " + args.size() + " parameters"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (m.isPrivate() && curClass != m.owner) { report(Diag.at("U0228", c.pos(), "method `" + m.name + "` is private to `" + m.owner.ast.name() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (viaThis && thisUnsafe(env)) {
            report(Diag.at("U0223", c.pos(), "a method of `self` cannot be called here", THIS_HELP));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        StringBuilder d = new StringBuilder("(");
        for (int k = 0; k < args.size(); k++) { assign(m.params.get(k).ty(), args.get(k).ty(), c.args().get(k).pos()); args.set(k, widen(m.params.get(k).ty(), args.get(k))); d.append(descriptor(m.params.get(k).ty())); }
        if (badArgs || m.ret == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR);
        boolean checked = cs.iface && m.ret instanceof Ty.Ref rr && !rr.nullable();       // a Java class may implement the interface and return null
        return new Ir.Call(cs.iface ? "interface" : "virtual", cs.cls, c.name(), d + ")" + descriptor(m.ret), recv, args, m.ret, checked);
    }

    /** A class: constructors (an implicit one when none is declared), methods, and the rules that tie it to its superclass. */
    private static boolean sameSignature(Module.MethodSym a, Module.MethodSym b) {
        if (!a.ret.equals(b.ret) || a.params.size() != b.params.size()) return false;
        for (int k = 0; k < a.params.size(); k++) if (!a.params.get(k).ty().equals(b.params.get(k).ty())) return false;
        return true;
    }

    /** The annotations of a class, its fields, constructors, methods and their parameters. */
    private void annotateClass(Module.ClassSym cs, Ir.ClassDef def) {
        annotate(def, unit.ast().annotsOf(cs.ast), "TYPE");
        for (int k = 0; k < cs.fields.size() && k < def.fields().size(); k++) annotate(def.fields().get(k), unit.ast().annotsOf(cs.fields.get(k).ast), "FIELD");
        for (int k = 0; k < cs.methods.size() && k < def.methods().size(); k++) {
            Module.MethodSym m = cs.methods.get(k);
            annotate(def.methods().get(k), unit.ast().annotsOf(m.ast), "METHOD");
            for (int j = 0; j < m.params.size(); j++) annotate(m.params.get(j), unit.ast().annotsOf(m.ast.params().get(j)), "PARAMETER");
        }
        if (!cs.ctors.isEmpty())
            for (int k = 0; k < cs.ctors.size() && k < def.ctors().size(); k++) {
                Module.CtorSym c = cs.ctors.get(k);
                annotate(def.ctors().get(k), unit.ast().annotsOf(c.ast), "CONSTRUCTOR");
                for (int j = 0; j < c.params.size(); j++) annotate(c.params.get(j), unit.ast().annotsOf(c.ast.params().get(j)), "PARAMETER");
            }
    }

    private Ir.ClassDef checkClass(Module.ClassSym cs) {
        curClass = cs;
        if (cs.iface) {
            Set<String> sigs = new HashSet<>();
            List<Ir.Fn> ms = new ArrayList<>();
            for (Module.MethodSym m : cs.methods) {
                if (OBJECT_METHODS.contains(m.name)) report(Diag.at("U0207", m.ast.pos(), "`" + m.name + "` is a method of `java.lang.Object` and cannot be declared yet"));
                ms.add(new Ir.Fn("", m.name, withThis(cs, m.params), m.ret, List.of()));
            }
            curClass = null;
            return new Ir.ClassDef(cs.cls, "java/lang/Object", false, List.of(), List.of(), ms, List.of(), true);
        }
        Set<String> taken = new HashSet<>();            // name/arity of what the generated accessors and `java.lang.Object` already use in this hierarchy
        for (Module.ClassSym k = cs.superSym; k != null; k = k.superSym) {
            for (Module.MethodSym m : k.methods) taken.add(m.name + "/" + m.params.size());
            for (Module.FieldSym f : k.fields) if (f.pub) { taken.add(accessorName(f) + "/0"); if (f.mutable) taken.add(accessorName("set", f) + "/1"); }
        }
        Set<String> own = new HashSet<>();
        for (Module.FieldSym f : cs.fields) {
            if (!f.pub) continue;
            if (OBJECT_METHODS.contains(accessorName(f))) report(Diag.at("U0207", f.ast.pos(), "the accessor `" + accessorName(f) + "` of `" + f.name + "` is a method of `java.lang.Object`", "rename the field"));
            for (String a : f.mutable ? List.of(accessorName(f) + "/0", accessorName("set", f) + "/1") : List.of(accessorName(f) + "/0")) {
                if (taken.contains(a) || !own.add(a)) report(Diag.at("U0207", f.ast.pos(), "the accessor `" + a.substring(0, a.indexOf('/')) + "` of `" + f.name + "` clashes with another method or accessor", "rename the field or the method"));
                own.add(a);
            }
        }
        for (Module.MethodSym m : cs.methods) {
            String key = m.name + "/" + m.params.size();
            if (OBJECT_METHODS.contains(m.name)) report(Diag.at("U0207", m.ast.pos(), "`" + m.name + "` is a method of `java.lang.Object` and cannot be declared yet"));
            else if (own.contains(key)) report(Diag.at("U0207", m.ast.pos(), "`" + m.name + "` clashes with an accessor generated for a `public` field"));
            else if (cs.superSym != null && taken.contains(key) && cs.superSym.method(m.name, m.params.size()) == null)
                report(Diag.at("U0207", m.ast.pos(), "`" + m.name + "` clashes with an accessor generated for a `public` field of a superclass"));
            if (m.override && m.isPrivate()) report(Diag.at("U0229", m.ast.pos(), "an override cannot be `private`: it would not override anything at run time", "remove `private`"));
        }
        for (Module.MethodSym m : cs.methods) {
            Module.MethodSym found = cs.superSym == null ? null : cs.superSym.method(m.name, m.params.size());
            Module.MethodSym over = found != null && found.isPrivate() ? null : found;                 // a private method is not inherited, so nothing is overridden
            if (over == null) for (Module.ClassSym i : cs.ifaces) { Module.MethodSym im = i.ownMethod(m.name, m.params.size()); if (im != null) { over = im; break; } }
            List<JavaIndex.IfaceMethod> jm = over == null ? javaRelated(cs, m) : List.of();
            if (!jm.isEmpty() && !m.override) report(Diag.at("U0225", m.ast.pos(), "`" + m.name + "` implements the Java method `" + jm.get(0).declaring().replace('/', '.') + "." + m.name + "`", "write `override " + m.name + "`"));
            else if (over != null && !over.owner.iface && !m.override) report(Diag.at("U0225", m.ast.pos(), "`" + m.name + "` overrides `" + over.owner.ast.name() + "." + m.name + "`", "write `override " + m.name + "`"));        // an interface requirement needs no `override` (ADR 0022)
            else if (over != null && !over.owner.iface && !over.open) report(Diag.at("U0227", m.ast.pos(), "`" + m.name + "` overrides `" + over.owner.ast.name() + "." + m.name + "`, which is not `open`", "write `open " + m.name + "` in `" + over.owner.ast.name() + "`"));
            else if (over == null && jm.isEmpty() && m.override) report(Diag.at("U0226", m.ast.pos(), "`override` but no superclass method `" + m.name + "` with " + m.params.size() + " parameters"));
            else if (over != null && !sameSignature(over, m))
                report(Diag.at("U0229", m.ast.pos(), "`" + m.name + "` has another signature than `" + over.owner.ast.name() + "." + m.name + "`", "an override keeps the parameter and return types"));
        }
        for (Module.ClassSym i : cs.ifaces)                                    // every method of an interface needs a body here or in a superclass
            for (Module.MethodSym im : i.methods) {
                Module.MethodSym impl = cs.method(im.name, im.params.size());
                if (impl == null) report(Diag.at("U0232", cs.ast.pos(), "class `" + cs.ast.name() + "` does not implement `" + i.ast.name() + "." + im.name + "`", "add `override fn " + im.name + "(...)`"));
                else if (!sameSignature(im, impl)) report(Diag.at("U0229", impl.owner == cs ? impl.ast.pos() : cs.ast.pos(), "`" + im.name + "` has another signature than `" + i.ast.name() + "." + im.name + "`", "an override keeps the parameter and return types"));
            }
        // Every group of Java declarations in the chain (this class's interfaces and its superclasses'): is there a body, and does it fit the contract?
        for (var g : javaGroups(cs, false).values()) {
            JavaIndex.IfaceMethod first = g.get(0);
            boolean mine = g.stream().anyMatch(d -> cs.javaSupers.contains(d.declaring()) || cs.javaSuper != null && javaChainNames(cs.javaSuper).contains(d.declaring()));       // this class names an interface of the group (a superclass's alone was checked there)
            int n = arity(first.desc());
            List<Module.MethodSym> named = new ArrayList<>();
            Module.MethodSym impl = null;
            for (Module.ClassSym c = cs; c != null; c = c.superSym)
                for (Module.MethodSym m : c.methods) {
                    if (!m.name.equals(first.name()) || m.params.size() != n || (c != cs && m.isPrivate())) continue;
                    if (impl == null && methodDesc(m).equals(first.desc())) impl = m;
                    named.add(m);
                }
            boolean clash = false;
            for (Module.ClassSym c = cs; c != null && !clash; c = c.superSym)         // the accessors generated for `pub` fields are methods Java can override or call
                for (Module.FieldSym f : c.fields) {
                    if (!f.pub) continue;
                    boolean getter = first.name().equals(accessorName(f)) && first.desc().equals("()" + descriptor(f.ty));
                    boolean setter = f.mutable && first.name().equals(accessorName("set", f)) && first.desc().equals("(" + descriptor(f.ty) + ")V");
                    if ((getter || setter) && (mine || c == cs)) { report(Diag.at("U0207", c == cs ? f.ast.pos() : cs.ast.pos(), "the accessor `" + first.name() + "` of the `public` field `" + f.name + "` is also a method of `" + first.declaring().replace('/', '.') + "`", "rename the field or make it private")); clash = true; break; }
                }
            if (clash) continue;
            Module.MethodSym subject = impl != null ? impl : named.isEmpty() ? null : named.get(0);
            if (subject == null) {
                if (mine && mustImplement(g)) report(Diag.at("U0232", cs.ast.pos(), "class `" + cs.ast.name() + "` does not implement `" + first.declaring().replace('/', '.') + "." + first.name() + "`", "add `override fn " + first.name() + "(...)`"));
                continue;
            }
            if (impl == null && !mustImplement(g)) continue;         // an unrelated overload next to a default: the JVM keeps both
            if (!mine && subject.owner != cs) continue;
            if (subject.owner == cs && impl != null && g.stream().anyMatch(JavaIndex.IfaceMethod::isFinal)) {
                JavaIndex.IfaceMethod fin = g.stream().filter(JavaIndex.IfaceMethod::isFinal).findFirst().get();
                report(Diag.at("U0229", subject.ast.pos(), "`" + first.name() + "` is final in `" + fin.declaring().replace('/', '.') + "`: it cannot be overridden"));
                continue;
            }
            if (subject.owner == cs && cs.javaSuper != null && g.stream().anyMatch(d -> !java.isInterface(d.declaring()) && (d.methodGeneric() || d.method() != null && (d.method().generic() || d.method().varargs())))) {
                report(Diag.at("U0901", subject.ast.pos(), "overriding the Java method `" + first.name() + "` is not supported yet: it is generic or has varargs", "a method without type parameters or varargs can be overridden"));
                continue;
            }
            String why = javaMismatch(g, subject);
            if (why != null) report(Diag.at("U0229", subject.owner == cs ? subject.ast.pos() : cs.ast.pos(), (subject.owner == cs ? "`" : "inherited `") + first.name() + "` does not fit the Java interface: " + why));
        }
        List<Ir.FieldDef> fds = cs.fields.stream().map(f -> new Ir.FieldDef(f.name, f.ty, f.pub, f.mutable, lateReads(cs) && f.ty instanceof Ty.Ref fr && !fr.nullable())).toList();
        List<Ir.Fn> ctors = new ArrayList<>();
        if (cs.ctors.isEmpty()) ctors.add(checkInit(cs, null));
        else for (Module.CtorSym k : cs.ctors) ctors.add(checkInit(cs, k));
        List<Ir.Fn> methods = new ArrayList<>();
        for (Module.MethodSym m : cs.methods) methods.add(checkMethod(cs, m));
        curClass = null;
        return new Ir.ClassDef(cs.cls, cs.superCls(), cs.open, fds, ctors, methods, allIfaces(cs), false);
    }

    /** The interfaces a class names, its own (program) ones first, then the Java ones. */
    private static List<String> allIfaces(Module.ClassSym cs) {
        List<String> out = new ArrayList<>(cs.ifaces.stream().map(i -> i.cls).toList());
        out.addAll(cs.javaIfaces);
        return out;
    }

    private Env classEnv(Module.ClassSym cs, List<Ir.Param> params) {
        Env env = new Env();
        Ty self = new Ty.Ref(cs.cls, false);
        env.types.put("this", self); env.declared.put("this", self); env.slots.put("this", 0); env.next = 1;
        for (Ir.Param p : params) { env.types.put(p.name(), p.ty()); env.declared.put(p.name(), p.ty()); env.slots.put(p.name(), env.next); env.next += p.ty().width(); }
        return env;
    }

    private static List<Ir.Param> withThis(Module.ClassSym cs, List<Ir.Param> params) {
        List<Ir.Param> all = new ArrayList<>();
        all.add(new Ir.Param("this", new Ty.Ref(cs.cls, false)));
        all.addAll(params);
        return all;
    }

    private Ir.Fn checkMethod(Module.ClassSym cs, Module.MethodSym m) {
        Env env = classEnv(cs, m.params);
        List<Stmt> stmts = m.ast.body();
        if (m.ret != Ty.Prim.UNIT && !stmts.isEmpty() && stmts.get(stmts.size() - 1) instanceof Do d && d.expr() instanceof Match) {
            stmts = new ArrayList<>(stmts);
            stmts.set(stmts.size() - 1, new Return(d.pos(), d.expr()));
        }
        List<Ir.Stmt> body = new ArrayList<>();
        curRet = m.ret;
        boolean terminates = block(stmts, env, m.ret, body);
        if (!terminates && m.ret != Ty.Prim.UNIT && m.ret != Ty.Prim.ERROR) report(Diag.at("U0210", m.ast.pos(), "method `" + m.name + "` can end without returning a `" + m.ret.show() + "`"));
        return new Ir.Fn(m.vis, m.name, withThis(cs, m.params), m.ret, body);
    }

    /**
     * A constructor: `super(...)` first (implicit when the superclass has a constructor without parameters), then the field initializers in
     * order, then the body. Every field must be assigned by the end, and `this` cannot be used before that (U0222, U0223).
     */
    private Ir.Fn checkInit(Module.ClassSym cs, Module.CtorSym k) {
        List<Ir.Param> params = k == null ? List.of() : k.params;
        Syntax.Pos at = k == null ? cs.ast.pos() : k.ast.pos();
        curRet = Ty.Prim.UNIT;                                 // an `init` returns nothing: `?` is not allowed in it
        Env env = classEnv(cs, params);
        for (Module.FieldSym f : cs.fields) { env.uninit.add("this." + f.name); env.declared.put("this." + f.name, f.ty); }
        List<Ir.Stmt> out = new ArrayList<>();
        List<Stmt> stmts = k == null ? List.of() : k.ast.body();
        maybeSet = new HashSet<>();
        boolean saved = inInit;
        inInit = true;
        if (!stmts.isEmpty() && stmts.get(0) instanceof SuperCall sc) {
            List<Ir.Expr> args = new ArrayList<>();
            beforeSuper = true;
            for (Expr a : sc.args()) args.add(cs.javaSuper != null && a instanceof Lambda ? new Ir.Lit(null, Ty.Prim.NULL) : expr(a, env));       // a lambda waits for the constructor's parameter type
            if (cs.javaSuper == null) beforeSuper = false;
            stmts = stmts.subList(1, stmts.size());
            Module.CtorSym target = cs.superSym == null ? null : cs.superSym.ctor(sc.args().size());
            if (cs.javaSuper != null) { try { out.add(javaSuperInit(cs, sc.pos(), sc.args(), args, env)); } finally { beforeSuper = false; } }      // `this` does not exist while a lambda argument is converted
            else if (cs.superSym == null) { if (!cs.superError) report(Diag.at("U0224", sc.pos(), "`" + cs.ast.name() + "` has no superclass: `super(...)` has nothing to call")); }
            else if (cs.superSym.ctors.isEmpty() ? !args.isEmpty() : target == null) report(Diag.at("U0224", sc.pos(), "`" + cs.superSym.ast.name() + "` has no `init` with " + args.size() + " parameters"));
            else {
                StringBuilder d = new StringBuilder("(");
                if (target != null) for (int j = 0; j < args.size(); j++) { assign(target.params.get(j).ty(), args.get(j).ty(), sc.args().get(j).pos()); args.set(j, widen(target.params.get(j).ty(), args.get(j))); d.append(descriptor(target.params.get(j).ty())); }
                out.add(new Ir.SuperInit(cs.superCls(), d + ")V", args));
            }
        } else if (cs.javaSuper != null) {
            boolean noArg = java.methods(cs.javaSuper, "<init>", true).stream().anyMatch(m -> m.owner().equals(cs.javaSuper) && m.params().isEmpty());
            if (!noArg) report(Diag.at("U0224", at, "`" + cs.javaSuper.substring(cs.javaSuper.lastIndexOf('/') + 1) + "` has no constructor without parameters that a subclass can call: call `super(...)` first"));
            else out.add(javaSuperInit(cs, at, List.of(), List.of(), env));
        } else {
            if (cs.superSym != null && !cs.superSym.ctors.isEmpty() && cs.superSym.ctor(0) == null)
                report(Diag.at("U0224", at, "`" + cs.superSym.ast.name() + "` has no `init` without parameters: call `super(...)` first"));
            else out.add(new Ir.SuperInit(cs.superCls(), "()V", List.of()));
        }
        for (Module.FieldSym f : cs.fields) {
            if (f.ast.init() == null) continue;
            markExpected(f.ast.init(), f.ty);
            Ir.Expr v = expr(f.ast.init(), env);
            assign(f.ty, v.ty(), f.ast.init().pos());
            if (f.ty != Ty.Prim.ERROR && v.ty() != Ty.Prim.ERROR) out.add(new Ir.SetField(thisLocal(env), cs.cls, f.name, f.ty, widen(f.ty, v)));
            env.uninit.remove("this." + f.name);
        }
        block(stmts, env, Ty.Prim.UNIT, out);
        for (Module.FieldSym f : cs.fields)
            if (env.uninit.contains("this." + f.name) && f.ty != Ty.Prim.ERROR)
                report(Diag.at("U0222", at, "field `" + f.name + "` is not assigned by this constructor", "assign it in the `init`, or give it a value: `" + (f.mutable ? "var" : "let") + " " + f.name + " " + f.ty.show() + " = ...`"));
        inInit = saved;
        return new Ir.Fn("", "<init>", withThis(cs, params), Ty.Prim.UNIT, out);
    }

    /** The arms of a `match` or the branches of an `if` agree on one type; `null` or a `?T` makes it `?T`. Null when they do not (reported). */
    private Ty joinArms(List<Ty> tys, List<Syntax.Pos> poss, Syntax.Pos whole, String what) {
        Ty join = null; boolean sawNull = false, error = false;
        for (int k = 0; k < tys.size(); k++) {
            Ty t = tys.get(k);
            if (t == Ty.Prim.ERROR) { error = true; continue; }
            if (t == Ty.Prim.NULL) { sawNull = true; continue; }
            if (join == null) join = t;
            else if (join instanceof Ty.Ref a && t instanceof Ty.Ref b && a.cls().equals(b.cls()) && a.args().equals(b.args()) && a.readOnly() == b.readOnly()) join = a.withNullable(a.nullable() || b.nullable());
            else if (!join.equals(t)) { report(Diag.at("U0202", poss.get(k), "the " + (what.equals("if") ? "branches of an `if`" : "arms of a `when`") + " must have one type: `" + join.show() + "` and `" + t.show() + "`")); error = true; }
        }
        if (sawNull) {
            if (join instanceof Ty.Ref r) join = r.withNullable(true);
            else if (join == null && !error) { report(Diag.at("U0202", whole, "every " + (what.equals("if") ? "branch" : "arm") + " is `null`: the `" + what + "` has no type")); error = true; }
            else if (join != null) { report(Diag.at("U0301", whole, "a " + (what.equals("if") ? "branch" : "arm") + " is `null` but the others are `" + join.show() + "`")); error = true; }
        }
        return error ? null : join;
    }

    /** `x == null` / `x != null` on a local nullable variable: its name and whether it is non-null when the test is true. Null for anything else. */
    private record Narrow(String name, boolean nonNullWhenTrue) {}

    private Narrow narrowing(Expr cond, Env env) {
        if (cond instanceof Bin b && (b.op().equals("==") || b.op().equals("!=")) && b.left() instanceof Name n && b.right() instanceof NullLit
                && env.types.get(n.name()) instanceof Ty.Ref r && r.nullable()) return new Narrow(n.name(), b.op().equals("!="));
        return null;
    }

    private Ir.Expr ifExpr(IfExpr e, Env env) {
        Ir.Expr cond = expr(e.cond(), env);
        if (cond.ty() != Ty.Prim.BOOL && cond.ty() != Ty.Prim.ERROR) report(Diag.at("U0202", e.cond().pos(), "the condition must be `Bool`, not `" + cond.ty().show() + "`"));
        Narrow n = narrowing(e.cond(), env);
        Env thenEnv = env.copy(), elseEnv = env.copy();
        if (n != null) (n.nonNullWhenTrue() ? thenEnv : elseEnv).types.put(n.name(), env.types.get(n.name()).withNullable(false));
        Ir.Expr a = expr(e.then(), thenEnv), b = expr(e.otherwise(), elseEnv);
        env.next = Math.max(env.next, Math.max(thenEnv.next, elseEnv.next));
        if (cond.ty() == Ty.Prim.ERROR || cond.ty() != Ty.Prim.BOOL) return new Ir.Lit(0, Ty.Prim.ERROR);
        Ty join = joinArms(List.of(a.ty(), b.ty()), List.of(e.then().pos(), e.otherwise().pos()), e.pos(), "if");
        if (join == null) return new Ir.Lit(0, Ty.Prim.ERROR);
        return new Ir.IfExpr(cond, a, b, join);
    }

    /** `a ?? b`: `a` is evaluated once, into a hidden slot. */
    private Ir.Expr coalesce(Coalesce k, Env env) {
        Ir.Expr l = expr(k.left(), env), r = expr(k.right(), env);
        if (l.ty() == Ty.Prim.ERROR || r.ty() == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR);
        if (!(l.ty() instanceof Ty.Ref lr) || !lr.nullable()) {
            report(Diag.at("U0305", k.pos(), "`" + l.ty().show() + "` can never be null: `??` never uses its right side", "`??` takes a `?T` on the left"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (r.ty() == Ty.Prim.NULL) { report(Diag.at("U0202", k.right().pos(), "the right side of `??` is `null`: it gives nothing instead of the missing value")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        Ty.Ref nonNull = (Ty.Ref) lr.withNullable(false);
        boolean rightNullable = r.ty().isNullableRef();
        Ty res = rightNullable ? lr : nonNull;
        int before = diags.size();
        assign(res, r.ty(), k.right().pos());
        if (diags.size() != before) return new Ir.Lit(0, Ty.Prim.ERROR);
        r = widen(res, r);                                    // success injection when the left side holds a `Result`
        String name = "$c" + hidden++;
        int slot = env.next++;
        Ir.Expr test = new Ir.Bin("!=", new Ir.Local(name, slot, lr), new Ir.Lit(null, Ty.Prim.NULL), Ty.Prim.BOOL);
        return new Ir.LetIn(name, slot, lr, l, new Ir.IfExpr(test, new Ir.Local(name, slot, nonNull), r, res));
    }

    /** `match` on a `?T`: `some(x) => ...`, `none => ...`, `_ => ...`. */
    private Ir.Expr optMatch(Match m, Ir.Expr scr, Env env) {
        if (!(scr.ty() instanceof Ty.Ref sr) || !sr.nullable()) {
            report(Diag.at("U0202", m.pos(), "`some(x)` and `none` match a `?T`, found `" + scr.ty().show() + "`"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        Ty.Ref nonNull = (Ty.Ref) sr.withNullable(false);
        String name = "$m" + hidden++;
        int tmp = env.next++;
        Ir.Expr someBody = null, noneBody = null, wildBody = null;
        boolean bad = false;
        List<Ty> tys = new ArrayList<>(); List<Syntax.Pos> poss = new ArrayList<>();
        int maxNext = env.next;
        for (Arm arm : m.arms()) {
            Pattern p = arm.pattern();
            if (wildBody != null || (someBody != null && noneBody != null)) { report(Diag.at("U0211", arm.pos(), "unreachable arm: `some` and `none` are already covered")); bad = true; continue; }
            Env armEnv = env.copy();
            Ir.Expr body;
            if (p.variant() == null) {
                body = expr(arm.body(), armEnv);
                wildBody = body;
            } else if (!p.isOption()) {
                report(Diag.at("U0202", p.pos(), "a `?T` is matched with `some(x)`, `none` or `_`, not with an enum pattern"));
                bad = true; continue;
            } else if (p.variant().equals("none")) {
                if (noneBody != null) { report(Diag.at("U0211", arm.pos(), "unreachable arm: `none` is already covered")); bad = true; continue; }
                body = expr(arm.body(), armEnv);
                noneBody = body;
            } else {
                if (someBody != null) { report(Diag.at("U0211", arm.pos(), "unreachable arm: `some` is already covered")); bad = true; continue; }
                String x = p.binders().get(0);
                int slot = -1;
                if (!x.equals("_")) {
                    if (armEnv.types.containsKey(x)) report(Diag.at("U0206", p.binderPos().get(0), "`" + x + "` is already defined here"));
                    slot = armEnv.next; armEnv.next += 1;
                    armEnv.types.put(x, nonNull); armEnv.declared.put(x, nonNull); armEnv.slots.put(x, slot);
                }
                body = expr(arm.body(), armEnv);
                someBody = slot < 0 ? body : new Ir.LetIn(x, slot, nonNull, new Ir.Local(name, tmp, nonNull), body);
            }
            maxNext = Math.max(maxNext, armEnv.next);
            tys.add(body.ty()); poss.add(arm.body().pos());
        }
        env.next = maxNext;
        if (wildBody == null && (someBody == null || noneBody == null)) {
            report(Diag.at("U0212", m.pos(), "`when` does not cover " + (someBody == null ? "`some(_)`" : "`none`"), "add the missing arm, or a `_ -> ...` arm"));
            bad = true;
        }
        Ty join = bad ? null : joinArms(tys, poss, m.pos(), "match");
        if (join == null) return new Ir.Lit(0, Ty.Prim.ERROR);
        Ir.Expr test = new Ir.Bin("!=", new Ir.Local(name, tmp, sr), new Ir.Lit(null, Ty.Prim.NULL), Ty.Prim.BOOL);
        return new Ir.LetIn(name, tmp, sr, scr, new Ir.IfExpr(test, someBody != null ? someBody : wildBody, noneBody != null ? noneBody : wildBody, join));
    }

    /** `match`: the scrutinee is an enum value (or a `?T`); every variant is covered or there is a `_` arm; the arms agree on a type. */
    // ---- `Result`: `?`, `fail` and `match` (ADR 0003) ----

    private static final Ty OBJ_NN = new Ty.Ref("java/lang/Object", false);
    private static final Ty.Ref OK_CLASS = new Ty.Ref(Ty.RESULT + "$Ok", false);

    /** The `T` read out of the `Ok` held in `slot`: the payload as `Object` (a Java caller may have put null in), checked and turned into `T`. */
    private Ir.Expr okValue(int slot, Ty.Ref result) {
        Ty ok = result.args().get(0);
        if (ok == Ty.Prim.UNIT) return null;
        Ir.Expr raw = new Ir.Call("virtual", Ty.RESULT + "$Ok", "value", "()Ljava/lang/Object;", new Ir.Cast(new Ir.Local("result", slot, result), OK_CLASS), List.of(), OBJ_NN, false);
        Ir.Expr checked = new Ir.Call("static", "uira/rt/Boundary", "nonNull", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;", null, List.of(raw, new Ir.Lit("Result.Ok.value", Ty.STRING)), OBJ_NN, false);
        return fromList(checked, ok);
    }

    /** `operand?`: allowed in a function that returns a `Result` whose error type admits the operand's. */
    private Ir.Expr propagateOf(Ir.Expr operand, Env env, Syntax.Pos at) {
        Ir.Expr bad = new Ir.Lit(0, Ty.Prim.ERROR);
        if (operand.ty() == Ty.Prim.ERROR) return bad;
        if (!isResult(operand.ty())) { report(Diag.at("U0307", at, "`?` needs a `Result`, found `" + operand.ty().show() + "`", "a `Result` comes from a function declared `-> !T` or `-> Result[T, E]`")); return bad; }
        if (!isResult(curRet)) { report(Diag.at("U0307", at, "`?` can only be used in a function that returns a `Result`, this one returns `" + curRet.show() + "`", "declare it `-> !T`")); return bad; }
        Ty.Ref r = (Ty.Ref) operand.ty();
        Ty.Ref e1 = (Ty.Ref) r.args().get(1), e2 = (Ty.Ref) ((Ty.Ref) curRet).args().get(1);
        if (!isSub(e1.cls(), e2.cls())) {
            report(Diag.at("U0303", at, "the error type `" + e1.show() + "` is not a `" + e2.show() + "`: `?` does not convert errors", "change the function's error type, or use `when` on the result and build the error yourself"));
            return bad;
        }
        int slot = env.next++;
        Ty ok = r.args().get(0);
        return new Ir.Propagate(operand, slot, ok, okValue(slot, r), e2.cls());
    }

    /** `return fail(e)`: an `Err` for the function's `Result`. A `String` becomes a `Failure` when the error type admits it; a throwable must be a subtype of the error type. */
    private Ir.Expr failExpr(Call c, Ty ret, Env env) {
        Ir.Expr bad = new Ir.Lit(0, Ty.Prim.ERROR);
        if (!isResult(ret)) { report(Diag.at("U0308", c.pos(), "`fail` is only for a function that returns a `Result`, this one returns `" + ret.show() + "`", "declare it `-> !T`")); return bad; }
        if (c.args().size() != 1) { report(Diag.at("U0204", c.pos(), "`fail` takes 1 argument (a message or an error), not " + c.args().size())); return bad; }
        Ir.Expr a = expr(c.args().get(0), env);
        if (a.ty() == Ty.Prim.ERROR) return bad;
        Ty.Ref e = (Ty.Ref) ((Ty.Ref) ret).args().get(1);
        Ir.Expr error;                                 // `Failure` is a `RuntimeException`, written in the runtime jar (the class path does not hold it)
        if (a.ty() instanceof Ty.Ref ar && ar.cls().equals("java/lang/String") && !ar.nullable()) {
            if (!e.cls().equals("uira/rt/Failure") && !java.subtype("java/lang/RuntimeException", e.cls())) { report(Diag.at("U0308", c.pos(), "`fail(\"...\")` builds a `Failure`, which is not a `" + e.show() + "`", "pass a `" + e.show() + "` to `fail`")); return bad; }
            error = new Ir.Cast(new Ir.New("uira/rt/Failure", "(Ljava/lang/String;)V", List.of(a), new Ty.Ref("uira/rt/Failure", false)), new Ty.Ref("java/lang/Throwable", false));
        } else if (a.ty() instanceof Ty.Ref ar && !ar.nullable() && !ar.isList() && !ar.isArray() && isSub(ar.cls(), e.cls())) error = a;
        else {
            report(Diag.at("U0308", c.args().get(0).pos(), "`fail` takes a message or a `" + e.show() + "`, found `" + a.ty().show() + "`"));
            return bad;
        }
        return new Ir.Call("static", Ty.RESULT, "err", "(Ljava/lang/Throwable;)L" + Ty.RESULT + ";", null, List.of(error), ret, false);
    }

    /** `match` on a `Result`: arms `Result.Ok(x)` and `Result.Err(e)` (or `_`), both covered. The payload is read, checked and typed in the arm. */
    private Ir.Expr resultMatch(Match m, Ir.Expr scr, Env env) {
        Ir.Expr bad = new Ir.Lit(0, Ty.Prim.ERROR);
        Ty.Ref rt = (Ty.Ref) scr.ty();
        Ty okTy = rt.args().get(0), errTy = rt.args().get(1);
        int tmp = env.next++;
        boolean wildcard = false, sawOk = false, sawErr = false;
        List<Ir.MatchArm> arms = new ArrayList<>();
        List<Syntax.Pos> bodyPos = new ArrayList<>();
        int maxNext = env.next;
        Set<String> maybeBeforeArms = new HashSet<>(maybeSet), maybeAll = new HashSet<>(maybeSet);
        for (Arm arm : m.arms()) {
            Pattern p = arm.pattern();
            if (wildcard) { report(Diag.at("U0211", arm.pos(), "unreachable arm: an earlier `_` covers everything")); continue; }
            Env armEnv = env.copy();
            maybeSet = new HashSet<>(maybeBeforeArms);
            List<Ir.Binding> bindings = new ArrayList<>();
            String variantCls = null;
            boolean isOk = false;
            Ty payload = null;
            if (p.variant() == null) wildcard = true;
            else if (p.isOption() || !"Result".equals(p.enumName()) || !(p.variant().equals("Ok") || p.variant().equals("Err"))) {
                report(Diag.at("U0202", p.pos(), "this pattern does not match a `" + rt.show() + "`", "use `Result.Ok(x)`, `Result.Err(e)` or `_`"));
                continue;
            } else {
                isOk = p.variant().equals("Ok");
                if (isOk ? sawOk : sawErr) { report(Diag.at("U0211", arm.pos(), "unreachable arm: `Result." + p.variant() + "` is already covered")); continue; }
                if (isOk) sawOk = true; else sawErr = true;
                variantCls = Ty.RESULT + "$" + p.variant();
                payload = isOk ? okTy : errTy;
                int given = p.binders() == null ? 0 : p.binders().size();
                boolean unitOk = isOk && okTy == Ty.Prim.UNIT;
                if (given > 1 || given == 0 && !unitOk) {
                    report(Diag.at("U0216", p.pos(), "`Result." + p.variant() + "` has one component (" + (isOk ? okTy.show() : errTy.show()) + "), the pattern names " + given, "name it, or `_` to ignore it"));
                    continue;
                }
                if (given == 1 && !p.binders().get(0).equals("_") && !unitOk) {
                    String name = p.binders().get(0);
                    if (armEnv.types.containsKey(name)) report(Diag.at("U0206", p.binderPos().get(0), "`" + name + "` is already defined here"));
                    else {
                        int raw = armEnv.next++;
                        Ty rawTy = isOk ? OBJ_NN : new Ty.Ref("java/lang/Throwable", false);
                        bindings.add(new Ir.Binding(raw, name + "$raw", rawTy, isOk ? "value" : "error"));
                        int slot = armEnv.next; armEnv.next += payload.width();
                        armEnv.types.put(name, payload); armEnv.declared.put(name, payload); armEnv.slots.put(name, slot);
                        Ir.Expr local = new Ir.Local(name + "$raw", raw, rawTy);
                        Ir.Expr init = isOk
                                ? fromList(new Ir.Call("static", "uira/rt/Boundary", "nonNull", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;", null, List.of(local, new Ir.Lit("Result.Ok.value", Ty.STRING)), OBJ_NN, false), payload)
                                : new Ir.Cast(local, payload);
                        Ir.Expr body = expr(arm.body(), armEnv);
                        maxNext = Math.max(maxNext, armEnv.next);
                        maybeAll.addAll(maybeSet);
                        arms.add(new Ir.MatchArm(variantCls, bindings, new Ir.LetIn(name, slot, payload, init, body)));
                        bodyPos.add(arm.body().pos());
                        continue;
                    }
                }
            }
            Ir.Expr body = expr(arm.body(), armEnv);
            maxNext = Math.max(maxNext, armEnv.next);
            maybeAll.addAll(maybeSet);
            arms.add(new Ir.MatchArm(variantCls, bindings, body));
            bodyPos.add(arm.body().pos());
        }
        env.next = maxNext;
        maybeSet = maybeAll;
        if (!wildcard && !(sawOk && sawErr)) report(Diag.at("U0212", m.pos(), "`when` does not cover " + (sawOk ? "Result.Err" : sawErr ? "Result.Ok" : "Result.Ok, Result.Err"), "add the missing arm, or a `_ -> ...` arm"));
        Ty join = joinArms(arms.stream().map(a -> a.body().ty()).toList(), bodyPos, m.pos(), "match");
        if (join == null) return bad;
        return new Ir.Match(scr, tmp, arms, join);
    }

    private Ir.Expr matchExpr(Match m, Env env) {
        Ir.Expr scr = expr(m.scrutinee(), env);
        if (scr.ty() == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR);
        if (isResult(scr.ty())) return resultMatch(m, scr, env);
        boolean wildcardsOnly = m.arms().stream().allMatch(a -> a.pattern().variant() == null);      // `_` covers any `?T`, an enum included
        if (m.arms().stream().anyMatch(a -> a.pattern().isOption()) || scr.ty() instanceof Ty.Ref nr && nr.nullable() && (module.enumByClass(nr.cls()) == null || wildcardsOnly)) return optMatch(m, scr, env);
        Module.EnumSym es = scr.ty() instanceof Ty.Ref r ? module.enumByClass(r.cls()) : null;
        if (es == null) { report(Diag.at("U0202", m.pos(), "`when` needs an enum value, found `" + scr.ty().show() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (((Ty.Ref) scr.ty()).nullable()) { report(Diag.at("U0304", m.pos(), "`when` on `" + scr.ty().show() + "`, which can be null", "check it first: `if x == null { return ... }`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        int tmp = env.next++;
        Set<String> covered = new HashSet<>();
        boolean wildcard = false;
        List<Ir.MatchArm> arms = new ArrayList<>();
        List<Syntax.Pos> bodyPos = new ArrayList<>();
        int maxNext = env.next;
        Set<String> maybeBeforeArms = new HashSet<>(maybeSet), maybeAll = new HashSet<>(maybeSet);
        for (Arm arm : m.arms()) {
            Pattern p = arm.pattern();
            Env armEnv = env.copy();
            maybeSet = new HashSet<>(maybeBeforeArms);
            List<Ir.Binding> bindings = new ArrayList<>();
            String variantCls = null;
            if (wildcard) { report(Diag.at("U0211", arm.pos(), "unreachable arm: an earlier `_` covers everything")); continue; }
            if (p.variant() == null) wildcard = true;
            else if (p.isOption()) { report(Diag.at("U0202", p.pos(), "`some(x)` and `none` match a `?T`, but the value is a `" + es.ast.name() + "`")); continue; }
            else {
                if (!es.cls.equals(classes.get(p.enumName()))) { report(Diag.at("U0202", p.pos(), "this pattern is for `" + p.enumName() + "`, but the value is a `" + es.ast.name() + "`")); continue; }
                Module.VariantSym v = es.variant(p.variant());
                if (v == null) { report(Diag.at("U0203", p.pos(), "enum `" + es.ast.name() + "` has no variant `" + p.variant() + "`", "its variants are " + String.join(", ", es.variants.stream().map(x -> x.name).toList()))); continue; }
                if (!covered.add(v.name)) { report(Diag.at("U0211", arm.pos(), "unreachable arm: `" + es.ast.name() + "." + v.name + "` is already covered")); continue; }
                variantCls = v.cls;
                int given = p.binders() == null ? 0 : p.binders().size();
                if (given != v.comps.size()) {
                    report(Diag.at("U0216", p.pos(), "`" + es.ast.name() + "." + v.name + "` has " + v.comps.size() + " component" + (v.comps.size() == 1 ? "" : "s") + (v.comps.isEmpty() ? "" : " (" + String.join(", ", v.comps.stream().map(x -> x.name() + " " + x.ty().show()).toList()) + ")") + ", the pattern names " + given,
                            v.comps.isEmpty() ? null : "name each one, or `_` to ignore it"));
                    for (String name : p.binders() == null ? List.<String>of() : p.binders())         // the names exist (as errors) so the body does not cascade
                        if (!name.equals("_") && !armEnv.types.containsKey(name)) { armEnv.types.put(name, Ty.Prim.ERROR); armEnv.declared.put(name, Ty.Prim.ERROR); armEnv.slots.put(name, armEnv.next++); }
                } else for (int k = 0; k < given; k++) {
                    String name = p.binders().get(k);
                    if (name.equals("_")) continue;
                    if (armEnv.types.containsKey(name)) { report(Diag.at("U0206", p.binderPos().get(k), "`" + name + "` is already defined here")); continue; }
                    Ty ty = v.comps.get(k).ty();
                    int slot = armEnv.next; armEnv.next += ty.width();
                    armEnv.types.put(name, ty); armEnv.declared.put(name, ty); armEnv.slots.put(name, slot);
                    bindings.add(new Ir.Binding(slot, name, ty, v.comps.get(k).name()));
                }
            }
            Ir.Expr body = expr(arm.body(), armEnv);
            maxNext = Math.max(maxNext, armEnv.next);
            maybeAll.addAll(maybeSet);
            arms.add(new Ir.MatchArm(variantCls, bindings, body));
            bodyPos.add(arm.body().pos());
        }
        env.next = maxNext;
        maybeSet = maybeAll;
        if (!wildcard) {
            List<String> missing = es.variants.stream().map(v -> v.name).filter(n -> !covered.contains(n)).toList();
            if (!missing.isEmpty()) report(Diag.at("U0212", m.pos(), "`when` does not cover " + String.join(", ", missing.stream().map(n -> es.ast.name() + "." + n).toList()), "add the missing arms, or a `_ -> ...` arm"));
        }
        Ty join = joinArms(arms.stream().map(a -> a.body().ty()).toList(), bodyPos, m.pos(), "match");
        if (join == null) return new Ir.Lit(0, Ty.Prim.ERROR);
        return new Ir.Match(scr, tmp, arms, join);
    }

    private Ir.Expr bin(Bin b, Env env) {
        Ir.Expr l = expr(b.left(), env), r = expr(b.right(), env);
        Ty lt = l.ty(), rt = r.ty();
        if (lt == Ty.Prim.ERROR || rt == Ty.Prim.ERROR) return new Ir.Bin(b.op(), l, r, Ty.Prim.ERROR);
        if ((b.op().equals("==") || b.op().equals("!=")) && lt.isInteger() && rt.isInteger() && lt != rt) {      // `Int == Long` compares as `Long`
            l = widen(Ty.Prim.LONG, l); r = widen(Ty.Prim.LONG, r); lt = rt = Ty.Prim.LONG;
        }
        switch (b.op()) {
            case "&&", "||" -> {
                if (lt != Ty.Prim.BOOL || rt != Ty.Prim.BOOL) { report(Diag.at("U0202", b.pos(), "`" + b.op() + "` needs two `Bool`, found `" + lt.show() + "` and `" + rt.show() + "`")); return new Ir.Bin(b.op(), l, r, Ty.Prim.ERROR); }
                return new Ir.Bin(b.op(), l, r, Ty.Prim.BOOL);
            }
            case "+", "-", "*", "/", "%", "+%", "-%", "*%" -> {
                if (!lt.isInteger() || !rt.isInteger()) { report(Diag.at("U0202", b.pos(), "`" + b.op() + "` needs two `Int` or `Long`, found `" + lt.show() + "` and `" + rt.show() + "`")); return new Ir.Bin(b.op(), l, r, Ty.Prim.ERROR); }
                Ty t = lt == Ty.Prim.LONG || rt == Ty.Prim.LONG ? Ty.Prim.LONG : Ty.Prim.INT;       // an `Int` next to a `Long` is widened
                return new Ir.Bin(b.op(), widen(t, l), widen(t, r), t);
            }
            case "<", ">", "<=", ">=" -> {
                if (!lt.isInteger() || !rt.isInteger()) { report(Diag.at("U0202", b.pos(), "`" + b.op() + "` needs two `Int` or `Long`, found `" + lt.show() + "` and `" + rt.show() + "`")); return new Ir.Bin(b.op(), l, r, Ty.Prim.BOOL); }
                Ty t = lt == Ty.Prim.LONG || rt == Ty.Prim.LONG ? Ty.Prim.LONG : Ty.Prim.INT;
                return new Ir.Bin(b.op(), widen(t, l), widen(t, r), Ty.Prim.BOOL);
            }
            default -> {   // == and !=
                boolean ok = lt == rt && lt != Ty.Prim.UNIT
                        || lt instanceof Ty.Ref && rt == Ty.Prim.NULL || lt == Ty.Prim.NULL && rt instanceof Ty.Ref
                        || lt instanceof Ty.Ref a && rt instanceof Ty.Ref c && (a.cls().equals(c.cls()) || isSub(a.cls(), c.cls()) || isSub(c.cls(), a.cls()));
                if ((lt instanceof Ty.Ref la && !la.args().isEmpty() || rt instanceof Ty.Ref ra && !ra.args().isEmpty()) && lt != Ty.Prim.NULL && rt != Ty.Prim.NULL) {
                    report(Diag.at("U0901", b.pos(), "`==` on a collection is not supported yet", "compare the elements in a loop (ADR 0006 leaves collection equality open)"));
                    return new Ir.Bin(b.op(), l, r, Ty.Prim.ERROR);
                }
                if (lt instanceof Ty.Ref a && !a.nullable() && rt == Ty.Prim.NULL)
                    report(Diag.at("U0305", b.pos(), "`" + lt.show() + "` can never be null: comparing it with `null` is always " + (b.op().equals("==") ? "false" : "true")));
                else if (!ok) report(Diag.at("U0202", b.pos(), "cannot compare `" + lt.show() + "` with `" + rt.show() + "`"));
                else if (lt instanceof Ty.Ref a && rt instanceof Ty.Ref c && a.cls().equals(c.cls()) && (a.cls().equals("java/lang/String") || module.recordByClass(a.cls()) != null || module.enumByClass(a.cls()) != null)) {
                    // text and records are compared by content, never by identity
                    Ir.Expr eq = new Ir.Call("static", "java/util/Objects", "equals", "(Ljava/lang/Object;Ljava/lang/Object;)Z", null, List.of(l, r), Ty.Prim.BOOL, false);
                    return b.op().equals("==") ? eq : new Ir.Bin("==", eq, new Ir.Lit(false, Ty.Prim.BOOL), Ty.Prim.BOOL);
                }
                return new Ir.Bin(b.op(), l, r, Ty.Prim.BOOL);
            }
        }
    }

    private final List<Ir.ClassDef> synthetic = new ArrayList<>();                    // the classes of the lambdas of this file
    private final Set<Lambda> converted = Collections.newSetFromMap(new IdentityHashMap<>());
    private int lambdaSeq;
    private Env argEnv;                                                                // the scope of the call whose Java overload was just chosen

    /** A lambda is checked once the Java parameter it fills is known; a call that did not turn it into an object (not a Java method) refuses it. */
    private Ir.Expr call(Call c, Env env) {
        int before = diags.size();
        Ir.Expr r = call0(c, env);
        for (Expr a : c.args())
            if (a instanceof Lambda l && !converted.contains(l)) {
                converted.add(l);
                if (diags.size() != before) return r;                    // the call already failed: that is the error
                report(Diag.at("U0202", l.pos(), "a lambda can only be passed to a Java method whose parameter is a functional interface"));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
        return r;
    }

    /**
     * `{ x -> body }` for a parameter of the functional interface `want` (a Java interface with one abstract method): a class of its own that implements
     * it, built here. It holds the immutable variables in scope as fields, so the body reads them; the body is checked like a method of that class, its
     * parameters typed by the Java method (`?T` where Java may pass null), the last expression its value.
     */
    private Ir.Expr lambdaTo(Ty want, Lambda l, Env env) {
        converted.add(l);
        Ir.Expr bad = new Ir.Lit(0, Ty.Prim.ERROR);
        if (!(want instanceof Ty.Ref w) || w.isList() || w.isArray() || !java.isInterface(w.cls())) {
            if (want != Ty.Prim.ERROR) report(Diag.at("U0202", l.pos(), "a lambda needs a functional interface here, not `" + want.show() + "`"));
            return bad;
        }
        String iname = w.cls().substring(w.cls().lastIndexOf('/') + 1);
        if (!java.isPublic(w.cls())) { report(Diag.at("U0203", l.pos(), "`" + iname + "` is not public: a class of another package cannot implement it")); return bad; }
        int tcount = java.typeParamCount(w.cls());
        if (tcount > 0 && w.args().size() != tcount) { report(Diag.at("U0901", l.pos(), "a lambda for `" + iname + "` is not supported yet: its type arguments are not all exact class types (a wildcard, `? super T`, or a type variable)", "write the call with a Java parameter of exact type arguments, or implement the interface in a class")); return bad; }
        Map<String, List<JavaIndex.IfaceMethod>> groups = new LinkedHashMap<>();       // one group per name and descriptor, over the whole interface hierarchy
        for (JavaIndex.IfaceMethod im : javaDecls(w.cls())) groups.computeIfAbsent(im.name() + im.desc(), k -> new ArrayList<>()).add(im);
        List<List<JavaIndex.IfaceMethod>> needed = groups.values().stream().filter(this::mustImplement).toList();
        if (needed.size() != 1) { report(Diag.at("U0202", l.pos(), "`" + iname + "` is not a functional interface: it has " + needed.size() + " methods to implement, a lambda needs exactly one")); return bad; }
        List<JavaIndex.IfaceMethod> group = needed.get(0);
        JavaIndex.IfaceMethod sam = group.get(0);
        // A method that mentions the interface's type variables is read with the type arguments of the parameter, when it is declared by that very interface
        // and uses a type variable only as a whole type (`T`), never inside another type (`List<T>`) and never with type parameters of its own.
        boolean varsOk = group.size() == 1 && sam.declaring().equals(w.cls()) && tcount > 0 && !sam.ownTypeParams() && !sam.nestedVars();
        if (group.stream().anyMatch(d -> d.method() == null || d.method().varargs() || d.methodGeneric() && !varsOk)) {
            report(Diag.at("U0901", l.pos(), "a lambda for `" + iname + "` is not supported yet: `" + sam.name() + "` has type parameters of its own, varargs, is inherited from a generic interface, or uses a type the compiler cannot express"));
            return bad;
        }
        JavaIndex.Method jm = sam.method();
        boolean viaVars = varsOk && sam.methodGeneric();
        // The contracts of every declaration of the method together (as for a class, ADR 0016): a parameter is `?T` if any says so, the result is `?T` only if all do.
        // A parameter or result that is a type variable has the type argument's type (and its nullness) instead.
        List<Ty> samParams = new ArrayList<>();
        for (int k = 0; k < jm.params().size(); k++) {
            int kk = k;
            int var = viaVars ? jm.paramVars().get(k) : -1;
            samParams.add(var >= 0 ? w.args().get(var) : jm.params().get(k).withNullable(group.stream().anyMatch(d -> d.method().params().get(kk).isNullableRef())));
        }
        Ty samRet = viaVars && jm.retVar() >= 0 ? w.args().get(jm.retVar()) : jm.ret().withNullable(group.stream().allMatch(d -> d.method().ret().isNullableRef()));
        if (jm.params().size() != l.params().size()) {
            report(Diag.at("U0216", l.pos(), "`" + iname + "." + sam.name() + "` takes " + jm.params().size() + " parameter" + (jm.params().size() == 1 ? "" : "s") + ", the lambda has " + l.params().size()));
            return bad;
        }
        String cls = fileClass + "$Lambda" + (++lambdaSeq);
        Ty self = new Ty.Ref(cls, false);
        Ir.Expr thisRef = new Ir.Local("this", 0, self);
        // What the lambda holds: every immutable variable that is set.
        List<String> caps = new ArrayList<>();
        for (String n : new TreeSet<>(env.types.keySet()))
            if (!n.equals("this") && !n.contains(".") && !env.mutable.contains(n) && !env.uninit.contains(n) && env.types.get(n) != Ty.Prim.ERROR) caps.add(n);
        for (int k = 0; k < l.params().size(); k++)
            if (env.types.containsKey(l.params().get(k))) report(Diag.at("U0206", l.paramPos().get(k), "`" + l.params().get(k) + "` is already defined here"));
        Env be = new Env();
        be.next = 1;
        List<Ir.Param> mparams = new ArrayList<>(List.of(new Ir.Param("this", self)));
        for (int k = 0; k < l.params().size(); k++) {
            Ty t = samParams.get(k);
            String n = l.params().get(k);
            be.types.put(n, t); be.declared.put(n, t); be.slots.put(n, be.next); be.next += t.width();
            mparams.add(new Ir.Param(n, t));
        }
        List<Ir.Stmt> body = new ArrayList<>();
        List<Ir.FieldDef> fields = new ArrayList<>();
        List<Ir.Param> cparams = new ArrayList<>(List.of(new Ir.Param("this", self)));
        List<Ir.Stmt> cbody = new ArrayList<>(List.of(new Ir.SuperInit("java/lang/Object", "()V", List.of())));
        List<Ir.Expr> cargs = new ArrayList<>();
        StringBuilder cdesc = new StringBuilder("(");
        int cslot = 1;
        for (String n : caps) {
            Ty t = env.types.get(n);
            fields.add(new Ir.FieldDef("c$" + n, t, false, false));
            cparams.add(new Ir.Param("c$" + n, t));
            cbody.add(new Ir.SetField(thisRef, cls, "c$" + n, t, new Ir.Local("c$" + n, cslot, t)));
            cslot += t.width();
            cargs.add(new Ir.Local(n, env.slots.get(n), t));
            cdesc.append(descriptor(t));
            if (!be.types.containsKey(n)) {
                be.types.put(n, t); be.declared.put(n, env.declared.getOrDefault(n, t)); be.slots.put(n, be.next);
                body.add(new Ir.Let(n, be.next, t, new Ir.GetField(thisRef, cls, "c$" + n, t)));
                be.next += t.width();
            }
        }
        Ty ret = samRet;
        List<Stmt> stmts = ret == Ty.Prim.UNIT ? l.body() : tailValue(l.body());
        Module.ClassSym savedClass = curClass; boolean savedInit = inInit, savedBefore = beforeSuper; Set<String> savedMaybe = maybeSet;
        List<boolean[]> savedLoops = new ArrayList<>(loops);
        loops.clear();                                                       // a `break` in the lambda cannot reach a loop outside it
        curClass = null; inInit = false; beforeSuper = false; maybeSet = new HashSet<>();
        Ty savedRet = curRet;
        curRet = ret;
        boolean terminates = block(stmts, be, ret, body);
        curRet = savedRet;
        loops.clear();
        for (int k = savedLoops.size() - 1; k >= 0; k--) loops.push(savedLoops.get(k));
        curClass = savedClass; inInit = savedInit; beforeSuper = savedBefore; maybeSet = savedMaybe;
        if (!terminates && ret != Ty.Prim.UNIT && ret != Ty.Prim.ERROR) report(Diag.at("U0210", l.pos(), "the lambda can end without a value: its last statement must be an expression of type `" + ret.show() + "`"));
        List<Ir.Fn> methods = new ArrayList<>();
        if (!viaVars) methods.add(new Ir.Fn("pub", jm.name(), mparams, ret, body));
        else {
            // Java calls the erased method (`Object apply(Object)`): it checks and converts what came in, calls the typed body, and boxes the result.
            Set<String> taken = new HashSet<>();                         // a Java interface may have a method of any name, even this one
            for (JavaIndex.IfaceMethod im : javaDecls(w.cls())) taken.add(im.name());
            String bodyName = "lambda$body";
            while (taken.contains(bodyName)) bodyName += "$";
            methods.add(new Ir.Fn("private", bodyName, mparams, ret, body));
            List<Ir.Param> bparams = new ArrayList<>(List.of(new Ir.Param("this", self)));
            List<Ir.Expr> bargs = new ArrayList<>();
            StringBuilder bdesc = new StringBuilder("(");
            int bslot = 1;
            for (int k = 0; k < jm.params().size(); k++) {
                Ty erased = jm.params().get(k).withNullable(true), t = samParams.get(k);
                Ir.Expr raw = new Ir.Local("p" + k, bslot, erased);
                bparams.add(new Ir.Param("p" + k, erased));
                bslot += erased.width();
                if (jm.paramVars().get(k) < 0) { bargs.add(raw); bdesc.append(descriptor(t)); continue; }
                if (t.isNullableRef()) bargs.add(new Ir.Cast(raw, t));
                else {
                    Ir.Expr checked = new Ir.Call("static", "uira/rt/Boundary", "nonNull", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;", null,
                            List.of(raw, new Ir.Lit(iname + "." + sam.name() + "(" + l.params().get(k) + ")", Ty.STRING)), OBJECT_NONNULL, false);
                    bargs.add(fromList(checked, t));
                }
                bdesc.append(descriptor(t));
            }
            Ir.Expr call = new Ir.Call("virtual", cls, bodyName, bdesc + ")" + descriptor(ret), thisRef, bargs, ret, false);
            List<Ir.Stmt> bbody = new ArrayList<>();
            if (ret == Ty.Prim.UNIT) bbody.add(new Ir.Do(call));
            else bbody.add(new Ir.Return(jm.retVar() >= 0 ? boxed(call) : call));
            methods.add(new Ir.Fn("pub", jm.name(), bparams, jm.ret(), bbody));
        }
        synthetic.add(new Ir.ClassDef(cls, "java/lang/Object", false, fields, List.of(new Ir.Fn("", "<init>", cparams, Ty.Prim.UNIT, cbody)),
                methods, List.of(w.cls()), false));
        module.lambdas.put(cls, w.cls());
        return new Ir.Cast(new Ir.New(cls, cdesc + ")V", cargs, self), w.withNullable(false));       // typed as the interface, with its type arguments
    }

    /** The last expression of a lambda body is its value, also at the end of each branch of a last `if` that has an `else`. */
    private static List<Stmt> tailValue(List<Stmt> stmts) {
        if (stmts.isEmpty()) return stmts;
        Stmt last = stmts.get(stmts.size() - 1);
        Stmt repl = switch (last) {
            case Do d -> new Return(d.pos(), d.expr());
            case If i when !i.otherwise().isEmpty() -> new If(i.pos(), i.cond(), tailValue(i.then()), tailValue(i.otherwise()));
            default -> last;
        };
        if (repl == last) return stmts;
        List<Stmt> out = new ArrayList<>(stmts);
        out.set(out.size() - 1, repl);
        return out;
    }

    private Ir.Expr call0(Call c, Env env) {
        if (c.recv() == null && (c.name().equals("Ok") || c.name().equals("Err")) && !isDeclared(c.name()) && !isRecordName(c.name()) && classes.get(c.name()) == null) return resultCtor(c, env);
        List<Ir.Expr> args = new ArrayList<>();
        for (Expr a : c.args()) args.add(a instanceof Lambda ? new Ir.Lit(null, Ty.Prim.NULL) : expr(a, env));
        boolean bad = args.stream().anyMatch(a -> a.ty() == Ty.Prim.ERROR);

        if (c.recv() == null && (c.name().equals("println") || c.name().equals("print")) && !isDeclared(c.name()) && !isRecordName(c.name())) {   // the prelude: user functions win
            if (args.size() != 1) { report(Diag.at("U0204", c.pos(), "`" + c.name() + "` takes 1 argument, not " + args.size())); return new Ir.Lit(0, Ty.Prim.ERROR); }
            Ty t = args.get(0).ty();
            if (t == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR);
            if (!(t.isInteger() || t == Ty.Prim.BOOL || t instanceof Ty.Ref)) {
                report(Diag.at("U0202", c.args().get(0).pos(), "`" + c.name() + "` prints an Int, a Long, a Bool, a String or an object (through its `toString`), not `" + t.show() + "`"));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            return new Ir.Print(args.get(0), c.name().equals("println"));
        }
        if (c.recv() == null && curClass != null && env.types.containsKey("this") && (curClass.method(c.name(), args.size()) != null || inheritsJavaMethod(curClass, c.name(), args.size())))
            return callMethod(c, curClass, thisLocal(env), args, bad, env, true);
        if (c.recv() == null && !isDeclared(c.name()) && classes.get(c.name()) != null && module.classByClass(classes.get(c.name())) != null) {
            Module.ClassSym cs = module.classByClass(classes.get(c.name()));
            if (cs.iface) { report(Diag.at("U0233", c.pos(), "`" + cs.ast.name() + "` is an interface and cannot be built", "build a class that implements it")); return new Ir.Lit(0, Ty.Prim.ERROR); }
            Module.CtorSym k = cs.ctors.isEmpty() && args.isEmpty() ? null : cs.ctor(args.size());
            if (cs.ctors.isEmpty() ? !args.isEmpty() : k == null) {
                String have = cs.ctors.isEmpty() ? "no parameters" : String.join(" or ", cs.ctors.stream().map(x -> x.params.size() + "").toList()) + " parameters";
                report(Diag.at("U0216", c.pos(), "`" + cs.ast.name() + "` has an `init` with " + have + ", not " + args.size()));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            StringBuilder d = new StringBuilder("(");
            if (k != null) for (int j = 0; j < args.size(); j++) { assign(k.params.get(j).ty(), args.get(j).ty(), c.args().get(j).pos()); args.set(j, widen(k.params.get(j).ty(), args.get(j))); d.append(descriptor(k.params.get(j).ty())); }
            if (bad) return new Ir.Lit(0, Ty.Prim.ERROR);
            return new Ir.New(cs.cls, d + ")V", args, new Ty.Ref(cs.cls, false));
        }
        if (c.recv() == null && !isDeclared(c.name()) && classes.get(c.name()) != null && module.recordByClass(classes.get(c.name())) != null) {
            Module.RecordSym rs = module.recordByClass(classes.get(c.name()));
            if (rs.comps.size() != args.size()) {
                report(Diag.at("U0216", c.pos(), "`" + rs.ast.name() + "` has " + rs.comps.size() + " component" + (rs.comps.size() == 1 ? "" : "s") + " (" + String.join(", ", rs.comps.stream().map(p -> p.name() + " " + p.ty().show()).toList()) + "), not " + args.size()));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            StringBuilder d = new StringBuilder("(");
            for (int k = 0; k < args.size(); k++) { assign(rs.comps.get(k).ty(), args.get(k).ty(), c.args().get(k).pos()); args.set(k, widen(rs.comps.get(k).ty(), args.get(k))); d.append(descriptor(rs.comps.get(k).ty())); }
            if (bad) return new Ir.Lit(0, Ty.Prim.ERROR);
            return new Ir.New(rs.cls, d + ")V", args, new Ty.Ref(rs.cls, false));
        }
        if (c.recv() instanceof Name en && !env.types.containsKey(en.name()) && enumNamed(en.name()) != null) {
            Module.EnumSym es = enumNamed(en.name());
            Module.VariantSym v = es.variant(c.name());
            if (v == null) { report(Diag.at("U0203", c.pos(), "enum `" + es.ast.name() + "` has no variant `" + c.name() + "`", "its variants are " + String.join(", ", es.variants.stream().map(x -> x.name).toList()))); return new Ir.Lit(0, Ty.Prim.ERROR); }
            if (v.comps.size() != args.size() || v.comps.isEmpty()) {
                report(Diag.at("U0216", c.pos(), v.comps.isEmpty() ? "`" + es.ast.name() + "." + v.name + "` has no components: write it without parentheses"
                        : "`" + es.ast.name() + "." + v.name + "` has " + v.comps.size() + " component" + (v.comps.size() == 1 ? "" : "s") + " (" + String.join(", ", v.comps.stream().map(p -> p.name() + " " + p.ty().show()).toList()) + "), not " + args.size()));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            StringBuilder d = new StringBuilder("(");
            for (int k = 0; k < args.size(); k++) { assign(v.comps.get(k).ty(), args.get(k).ty(), c.args().get(k).pos()); args.set(k, widen(v.comps.get(k).ty(), args.get(k))); d.append(descriptor(v.comps.get(k).ty())); }
            if (bad) return new Ir.Lit(0, Ty.Prim.ERROR);
            return new Ir.New(v.cls, d + ")V", args, new Ty.Ref(es.cls, false));
        }
        if (c.recv() == null && c.name().equals("main")) {
            report(Diag.at("U0219", c.pos(), "`main` is the entry point and cannot be called"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (c.recv() == null && !isDeclared(c.name()) && Character.isUpperCase(c.name().charAt(0)) && isJavaClass(classNamed(c.name())))
            return javaConstructPlain(c.pos(), classNamed(c.name()), c.args(), args, env);          // `StringBuilder()`: a Java class is built like a function call
        if (c.recv() == null) {                       // a function of the program: this file, this package, or an import
            Module.FnSym sym = lookupFn(c.name(), c.pos());
            if (sym == null) return new Ir.Lit(0, Ty.Prim.ERROR);
            Ir.Fn sig = sym.sig;
            if (sig.params().size() != args.size()) { report(Diag.at("U0204", c.pos(), "`" + c.name() + "` takes " + sig.params().size() + " arguments, not " + args.size())); return new Ir.Lit(0, Ty.Prim.ERROR); }
            for (int k = 0; k < args.size(); k++) { assign(sig.params().get(k).ty(), args.get(k).ty(), c.args().get(k).pos()); args.set(k, widen(sig.params().get(k).ty(), args.get(k))); }
            StringBuilder d = new StringBuilder("(");
            for (Ir.Param p : sig.params()) d.append(descriptor(p.ty()));
            return new Ir.Call("static", sym.unit.internalName(), c.name(), d + ")" + descriptor(sig.ret()), null, args, sig.ret(), false);
        }

        // `Class.method(...)`: a static call, when the name is a class and not a variable.
        if (c.recv() instanceof Name n && !env.types.containsKey(n.name()) && classes.containsKey(n.name())) {
            String owner = classes.get(n.name());
            String nested = owner + "$" + c.name();
            if (Character.isUpperCase(c.name().charAt(0)) && java.methods(owner, c.name()).isEmpty() && isJavaClass(nested))
                return javaConstructPlain(c.pos(), nested, c.args(), args, env);                  // `Outer.Inner(...)`
            argEnv = env;
            return member(c, owner, null, args, bad, true);
        }
        boolean thisRecv = c.recv() instanceof Name tn && tn.name().equals("this") && env.types.containsKey("this");
        Ir.Expr recv = thisRecv ? thisLocal(env) : expr(c.recv(), env);
        if (recv.ty() == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR);
        if (!(recv.ty() instanceof Ty.Ref r)) { report(Diag.at("U0202", c.pos(), "`" + recv.ty().show() + "` has no methods")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (r.nullable() && c.name().equals("expect")) {          // `x.expect("message")`: the value, or a panic with the message
            if (args.size() != 1) { report(Diag.at("U0204", c.pos(), "`expect` takes 1 argument (the panic message), not " + args.size())); return new Ir.Lit(0, Ty.Prim.ERROR); }
            if (bad) return new Ir.Lit(0, Ty.Prim.ERROR);
            int before = diags.size();
            assign(Ty.STRING, args.get(0).ty(), c.args().get(0).pos());
            if (diags.size() != before) return new Ir.Lit(0, Ty.Prim.ERROR);
            Ir.Expr raw = new Ir.Call("static", "uira/rt/Options", "expect", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;", null, List.of(recv, args.get(0)), OBJECT_NONNULL, false);
            return new Ir.Cast(raw, r.withNullable(false));
        }
        if (r.nullable()) {
            report(Diag.at("U0304", c.pos(), "`." + c.name() + "` on `" + recv.ty().show() + "`, which can be null",
                    "check it first: `if x == null { return ... }`"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (module.classByClass(r.cls()) != null) return callMethod(c, module.classByClass(r.cls()), recv, args, bad, env, thisRecv);
        if (module.recordByClass(r.cls()) != null) {
            report(Diag.at("U0203", c.pos(), "`" + r.cls().substring(r.cls().lastIndexOf('/') + 1) + "` is a record: read a component as `x." + c.name() + "`, not `x." + c.name() + "()`"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (r.isList()) return listMethod(c, r, recv, args, bad);
        if (r.isArray()) return arrayMethod(c, r, recv, args, bad);
        argEnv = env;
        return member(c, r.cls(), recv, args, bad, false);
    }

    /**
     * Resolves a bare function name: this file first, then the other files of this package (not their `private` ones), then imports.
     * Reports and returns null when there is none.
     */
    private Module.EnumSym enumNamed(String simple) { return classes.get(simple) == null ? null : module.enumByClass(classes.get(simple)); }

    private boolean isRecordName(String name) { return classes.get(name) != null && module.recordByClass(classes.get(name)) != null; }

    private boolean isDeclared(String name) {
        for (Fn fn : unit.ast().fns()) if (fn.name().equals(name)) return true;
        return module.lookup(pkg, name) != null || imported.containsKey(name);
    }

    private Module.FnSym lookupFn(String name, Syntax.Pos at) {
        for (Fn fn : unit.ast().fns()) if (fn.name().equals(name)) return module.symOf(fn);   // includes private ones of this file
        Module.FnSym samePkg = module.lookup(pkg, name);
        if (samePkg != null) return samePkg;
        Module.FnSym imp = imported.get(name);
        if (imp != null) return imp;
        Module.FnSym hidden = module.privateOf(pkg, name);
        if (hidden != null) { report(Diag.at("U0502", at, "`" + name + "` is private to `" + hidden.unit.fileName() + "`")); return null; }
        if (failedImports.contains(name)) return null;                 // its import was already reported
        report(Diag.at("U0201", at, "unknown function `" + name + "`", "a function of another package needs `import package." + name + "`"));
        return null;
    }

    /** Does any candidate take an interface at parameter `k`? Then a lambda there only goes to an interface (`Thread(String)` is no candidate for `Thread({ -> ... })`); otherwise the lambda is reported as it always was. */
    private boolean ifaceAt(List<JavaIndex.Method> candidates, int k) {
        return candidates.stream().anyMatch(m -> k < m.params().size() && m.params().get(k) instanceof Ty.Ref r && java.isInterface(r.cls()));
    }

    private Ir.Expr member(Call c, String owner, Ir.Expr recv, List<Ir.Expr> args, boolean badArgs, boolean wantStatic) {
        if (java.find(owner).isEmpty()) { report(Diag.at("U0404", c.pos(), "class `" + owner.replace('/', '.') + "` is not on the classpath")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (!java.isPublic(owner)) { report(Diag.at("U0404", c.pos(), "class `" + owner.replace('/', '.') + "` is not public (the prototype reads public API only)")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        List<JavaIndex.Method> candidates = new ArrayList<>();
        boolean ctor = ctorTy != null && c.name().equals("<init>");
        for (JavaIndex.Method m : java.methods(owner, c.name(), ctor && superMode))
            if (m.isStatic() == wantStatic && m.params().size() == args.size() && (!ctor || m.owner().equals(owner))) candidates.add(m);
        List<JavaIndex.Method> varargs = new ArrayList<>();                 // `String...`: the arguments from the last parameter on are packed into an array
        for (JavaIndex.Method m : java.methods(owner, c.name(), ctor && superMode))
            if (m.isStatic() == wantStatic && m.varargs() && args.size() >= m.params().size() - 1 && m.params().get(m.params().size() - 1) instanceof Ty.Ref lp && lp.isArray() && (!ctor || m.owner().equals(owner))) varargs.add(m);
        if (candidates.isEmpty() && varargs.isEmpty()) {
            if (ctor) report(Diag.at("U0203", c.pos(), "`" + owner.substring(owner.lastIndexOf('/') + 1) + "` has no constructor with " + args.size() + " parameters the prototype can call"));
            else report(Diag.at("U0203", c.pos(), "`" + owner.substring(owner.lastIndexOf('/') + 1) + "` has no " + (wantStatic ? "static " : "") + "method `" + c.name() + "` with " + args.size() + " parameters the prototype can call"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (badArgs) return new Ir.Lit(0, Ty.Prim.ERROR);
        // Java's phases: subtyping and `Int` to `Long` first, then boxing; within a phase the most specific overload wins; the null checks come after, so the message is about nullness.
        Ty.Ref recvTy = recv != null && recv.ty() instanceof Ty.Ref rr && !rr.args().isEmpty() ? rr : null;      // `MutMap[K, V]`: a type parameter parameter is the argument
        Map<List<Ty>, JavaIndex.Method> byShape = new IdentityHashMap<>();
        List<List<Ty>> shapes = new ArrayList<>();
        List<JavaIndex.Method> fit = List.of();
        for (boolean boxing : new boolean[] {false, true}) {
            shapes.clear(); byShape.clear();
            for (JavaIndex.Method m : candidates) {
                List<Ty> ps = new ArrayList<>();
                boolean ok = true;
                for (int k = 0; k < args.size() && ok; k++) {
                    Ty p = paramType(m, k, recvTy, owner); ps.add(p);
                    ok = fits(m, k, p, args.get(k).ty(), boxing);
                    if (ok && k < c.args().size() && c.args().get(k) instanceof Lambda && ifaceAt(candidates, k) && !(p instanceof Ty.Ref pr && java.isInterface(pr.cls()))) ok = false;      // a lambda only goes to an interface parameter: `Thread(String)` is not a candidate for `Thread({ -> ... })`
                }
                if (ok) { shapes.add(ps); byShape.put(ps, m); }
            }
            if (!shapes.isEmpty()) { fit = mostSpecific(shapes).stream().map(byShape::get).toList(); break; }
        }
        boolean packed = false;
        if (fit.isEmpty() && !varargs.isEmpty()) {                       // only when no overload takes the arguments as they are: the tail becomes the array
            for (boolean boxing : new boolean[] {false, true}) {
                if (!fit.isEmpty()) break;
                shapes.clear(); byShape.clear();
                int width = args.size();                                  // specificity compares the same number of parameters for every candidate, even with no argument for the tail
                for (JavaIndex.Method m : varargs) width = Math.max(width, m.params().size());
                for (JavaIndex.Method m : varargs) {
                    int n = m.params().size();
                    List<Ty> ps = new ArrayList<>();
                    boolean ok = true;
                    for (int k = 0; k < n - 1 && ok; k++) { Ty p = paramType(m, k, recvTy, owner); ps.add(p); ok = fits(m, k, p, args.get(k).ty(), boxing); }
                    Ty elem = ((Ty.Ref) m.params().get(n - 1)).args().get(0);
                    for (int k = n - 1; k < width && ok; k++) { ps.add(elem); ok = k >= args.size() || sameShape(elem, args.get(k).ty(), boxing); }      // fixed parameters, then the element type up to a common width
                    if (ok) { shapes.add(ps); byShape.put(ps, m); }
                }
                if (!shapes.isEmpty()) fit = mostSpecific(shapes).stream().map(byShape::get).toList();
            }
            packed = !fit.isEmpty();
        }
        if (fit.size() != 1) {
            report(Diag.at(fit.isEmpty() ? "U0203" : "U0204", c.pos(), (fit.isEmpty() ? "no " + (ctor ? "constructor of `" + owner.substring(owner.lastIndexOf('/') + 1) + "`" : "overload of `" + c.name() + "`") + " takes (" : "`" + (ctor ? owner.substring(owner.lastIndexOf('/') + 1) : c.name()) + "` is ambiguous for (")
                    + String.join(", ", args.stream().map(a -> a.ty().show()).toList()) + ")"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        JavaIndex.Method m = fit.get(0);
        Env here = argEnv;
        for (int k = 0; k < (packed ? m.params().size() - 1 : args.size()); k++)
            if (k < c.args().size() && c.args().get(k) instanceof Lambda lam) args.set(k, lambdaTo(m.params().get(k), lam, here));
        if (packed) {                                                    // `f(a, b, c)` for `f(A, B...)`: the last arguments become one array, never null
            int n = m.params().size();
            Ty.Ref arrTy = (Ty.Ref) m.params().get(n - 1).withNullable(false);
            Ty elem = arrTy.args().get(0);
            List<Ir.Expr> items = new ArrayList<>();
            for (int k = n - 1; k < args.size(); k++) {
                Ir.Expr item = args.get(k);
                if (elem instanceof Ty.Ref eo && eo.cls().equals("java/lang/Object") && (item.ty() == Ty.Prim.INT || item.ty() == Ty.Prim.BOOL || item.ty() == Ty.Prim.LONG)) item = boxed(item);
                else {
                    assign(elem, item.ty(), c.args().get(k).pos());
                    item = widen(elem, item);
                    if (arrTy.boxedElems()) item = boxed(item);
                }
                items.add(item);
            }
            while (args.size() > n - 1) args.remove(args.size() - 1);
            args.add(new Ir.NewArray(arrTy, items));
        }
        if (m.conflict() != null) report(Diag.at("U0401", c.pos(), "conflicting nullness contracts for " + m.conflict(), "remove one of them, or settle it with a stub"));
        // A receiver with type arguments (`MutMap[K, V]`): the parameters and the result that are the class's type parameters take them.
        Ty.Ref generic = recv != null && recv.ty() instanceof Ty.Ref rr && !rr.args().isEmpty() && m.generic() ? rr : null;
        if (generic != null && m.owner().equals(owner) && m.hasNestedParam()) {         // `putAll(Map<? extends K, ? extends V>`: Java's constraint cannot be checked yet, so the call is refused rather than unchecked
            report(Diag.at("U0901", c.pos(), "`" + c.name() + "` takes a type built from the type parameters of `" + owner.substring(owner.lastIndexOf('/') + 1) + "`: not supported yet"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (generic != null && !m.owner().equals(owner)) {
            report(Diag.at("U0901", c.pos(), "`" + c.name() + "` is declared by `" + m.owner().substring(m.owner().lastIndexOf('/') + 1) + "`, a generic supertype of `" + owner.substring(owner.lastIndexOf('/') + 1) + "`: not supported yet"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        for (int k = 0; k < args.size(); k++) {
            int var = generic == null ? -1 : m.paramVars().get(k);
            Ty want = var >= 0 ? generic.args().get(var) : m.params().get(k);
            if (var < 0 && want instanceof Ty.Ref wo && wo.cls().equals("java/lang/Object") && (args.get(k).ty() == Ty.Prim.INT || args.get(k).ty() == Ty.Prim.BOOL || args.get(k).ty() == Ty.Prim.LONG)) {
                args.set(k, boxed(args.get(k)));                  // an `Object` parameter takes the boxed value
                continue;
            }
            assign(want, args.get(k).ty(), k < c.args().size() ? c.args().get(k).pos() : c.pos());
            args.set(k, var >= 0 ? boxed(widen(want, args.get(k))) : widen(want, args.get(k)));
        }
        // The symbolic owner is the class the program names (Java's qualifying type), not the class that declares the method:
        // the declaring class can be package-private while the public subclass is not.
        boolean ownerIface = java.isInterface(owner);
        String kind = wantStatic ? (ownerIface ? "static-interface" : "static") : ownerIface ? "interface" : "virtual";
        if (ctor) return new Ir.New(owner, m.desc(), args, ctorTy);
        Ir.Expr call = new Ir.Call(kind, owner, m.name(), m.desc(), recv, args, m.ret(), m.retChecked());
        if (generic != null && m.retVar() >= 0) {                        // `V get(Object)`: the result is a `?V` (an unannotated Java return), or a `V` when a stub says non-null
            Ty elem = generic.args().get(m.retVar());
            if (elem.isInteger() || elem == Ty.Prim.BOOL) {
                if (!m.retChecked()) return unsupportedExpr(c.pos(), "a `?" + elem.show() + "` result (`" + c.name() + "` on a collection of `" + elem.show() + "`)");
                return fromList(call, elem);
            }
            if (elem.isNullableRef() && m.retChecked())                 // the elements may be null: the stub's promise is about a collection of `T`
                call = new Ir.Call(kind, owner, m.name(), m.desc(), recv, args, m.ret().withNullable(true), false);
            return new Ir.Cast(call, ((Ty.Ref) elem).withNullable(elem.isNullableRef() || !m.retChecked()));
        }
        return call;
    }

    /** The type parameter `k` of `m` has for this receiver: the type argument when it is the class's own type parameter, otherwise what Java says. */
    private static Ty paramType(JavaIndex.Method m, int k, Ty.Ref recv, String owner) {
        int var = recv == null || !m.owner().equals(owner) ? -1 : m.paramVars().get(k);
        return var >= 0 && var < recv.args().size() ? recv.args().get(var) : m.params().get(k);
    }

    /**
     * The supertypes a read-only `[T]` may be passed as: they have no method that adds or sets an element. They do not make it immutable:
     * Java can still call `iterator().remove()`, or cast. A `[T]` literal is an unmodifiable `List.copyOf` (that throws); a `MutList`
     * seen as `[T]` is not. ADR 0006 treats the view as nominal.
     */
    private static boolean listMayFlowTo(String cls) { return cls.equals("java/lang/Object") || cls.equals("java/lang/Iterable"); }

    /** Is class `a` the same as `b`, a subclass or an implementation of it (program classes and Java ones), or is `b` `Object`? */
    private boolean isSub(String a, String b) {
        if (module.isSubclass(a, b) || java.subtype(a, b)) return true;
        for (Module.ClassSym c = module.classByClass(a); c != null; c = c.superSym) if (c.javaSuper != null && java.subtype(c.javaSuper, b)) return true;      // a class that extends a Java class is that class
        return false;
    }

    /**
     * Can an argument of type `arg` go to a parameter of type `param`, in the phase being tried? Java's phases: (1) subtyping and primitive widening
     * (`Int` to `Long`), (2) also boxing (`Int` for an `Object`). Nullness is checked later, by `assign`, with its own message.
     */
    private boolean sameShape(Ty param, Ty arg, boolean boxing) {
        if (param == Ty.Prim.LONG && arg == Ty.Prim.INT) return true;
        if (boxing && param instanceof Ty.Ref po && po.cls().equals("java/lang/Object") && (arg == Ty.Prim.INT || arg == Ty.Prim.BOOL || arg == Ty.Prim.LONG)) return true;      // boxed: `list.contains(5)`
        // A read-only `[T]` goes to `Object` or `Iterable` (raw or typed: `assign` compares the type arguments); a typed `List<T>` is
        // matched too, so `assign` can say why a view is not a `MutList[T]`.
        if (param instanceof Ty.Ref p && arg instanceof Ty.Ref al && al.isList()) return listMayFlowTo(p.cls()) || !p.args().isEmpty() && p.cls().equals(Ty.LIST);
        if (param instanceof Ty.Ref p) return arg == Ty.Prim.NULL || arg instanceof Ty.Ref a && (a.cls().equals(p.cls()) || isSub(a.cls(), p.cls()));
        return param == arg;
    }

    /**
     * Does the argument fit parameter `k` of `m`, whose type after substituting the receiver's type arguments is `p`? A parameter declared as a reference
     * (`T`) that became a primitive (`Box<Long>`, `Long` is `Long`) is still a boxed value for Java: it needs the boxing phase, so `set(long)` wins over `set(T)`.
     */
    private boolean fits(JavaIndex.Method m, int k, Ty p, Ty arg, boolean boxing) {
        if (p instanceof Ty.Prim && m.params().get(k) instanceof Ty.Ref) return boxing && (p == arg || p == Ty.Prim.LONG && arg == Ty.Prim.INT);      // an `Int` still goes to a `Long` element, as before
        return sameShape(p, arg, boxing);
    }

    /** Is a parameter of type `x` at least as specific as one of type `y` (a subtype, or `Int` for `Long`)? */
    private boolean atLeastAsSpecific(Ty x, Ty y) {
        if (x == y) return true;
        if (x == Ty.Prim.INT && y == Ty.Prim.LONG) return true;
        return x instanceof Ty.Ref a && y instanceof Ty.Ref b && (a.cls().equals(b.cls()) || isSub(a.cls(), b.cls()));
    }

    /**
     * Java's most specific method (JLS 15.12.2.5): the applicable one whose parameters are all at least as specific as every other's.
     * With no such method the overloads are ambiguous and every candidate is returned, so the caller reports it. Several equally specific
     * methods (the same parameters, seen through different owners) are one: the first.
     */
    private List<List<Ty>> mostSpecific(List<List<Ty>> shapes) {
        if (shapes.size() <= 1) return shapes;
        for (List<Ty> m : shapes) {
            boolean best = true;
            for (List<Ty> o : shapes) {
                if (o == m) continue;
                for (int k = 0; k < m.size() && best; k++) best = atLeastAsSpecific(m.get(k), o.get(k));
                if (!best) break;
            }
            if (best) return List.of(m);
        }
        return shapes;
    }

    static String descriptor(Ty t) {
        return switch (t) {
            case Ty.Prim p -> switch (p) { case INT -> "I"; case LONG -> "J"; case BOOL -> "Z"; case UNIT -> "V"; default -> "V"; };
            case Ty.Ref r -> r.isArray() ? r.cls() : "L" + r.cls() + ";";
        };
    }
}
