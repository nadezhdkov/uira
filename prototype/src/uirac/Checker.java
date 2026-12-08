package uirac;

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
        final Set<String> uninit = new HashSet<>();         // `var x: T` not yet assigned on every path to here
        int next;
        Env copy() {
            Env e = new Env();
            e.types.putAll(types); e.slots.putAll(slots); e.declared.putAll(declared); e.mutable.addAll(mutable); e.uninit.addAll(uninit); e.next = next;
            return e;
        }
    }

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

    private void report(Diag d) { diags.add(d.withFile(unit.fileName())); }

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
        for (Import imp : f.imports()) {
            String name = imp.name(), simple = name.substring(name.lastIndexOf('.') + 1);
            String owner = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : "";
            Module.FnSym sym = module.lookup(owner, simple);
            Module.FnSym hidden = sym == null ? module.privateOf(owner, simple) : null;
            Module.RecordSym rec = module.recordOf(owner, simple);
            Module.EnumSym en = module.enumOf(owner, simple);
            if (rec != null && sym == null) {                            // a record of the program being compiled
                classes.put(simple, rec.cls);
            } else if (en != null && sym == null) {                      // an enum of the program being compiled
                classes.put(simple, en.cls);
            } else if (sym != null) {                                           // a function of the program being compiled
                imported.put(simple, sym);
            } else if (hidden != null) {
                report(Diag.at("U0502", imp.pos(), "`" + simple + "` is private to `" + hidden.unit.fileName() + "`", "make it `pub` or move the code into that file"));
            } else if (java.find(name.replace('.', '/')).isPresent()) {  // a Java class
                classes.put(simple, name.replace('.', '/'));
            } else {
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
            for (Ir.Param p : sig.params()) { env.types.put(p.name(), p.ty()); env.declared.put(p.name(), p.ty()); env.slots.put(p.name(), env.next++); }
            List<Ir.Stmt> body = new ArrayList<>();
            List<Stmt> stmts = fn.body();
            // a `match` at the end of a function body is its value
            if (sig.ret() != Ty.Prim.UNIT && !stmts.isEmpty() && stmts.get(stmts.size() - 1) instanceof Do d && d.expr() instanceof Match) {
                stmts = new ArrayList<>(stmts);
                stmts.set(stmts.size() - 1, new Return(d.pos(), d.expr()));
            }
            boolean terminates = block(stmts, env, sig.ret(), body);
            if (!terminates && sig.ret() != Ty.Prim.UNIT) report(Diag.at("U0210", fn.pos(), "function `" + fn.name() + "` can end without returning a `" + sig.ret().show() + "`"));
            out.add(new Ir.Fn(fn.vis(), fn.name(), sig.params(), sig.ret(), body));
        }
        List<Ir.RecordDef> records = new ArrayList<>();
        for (Syntax.RecordDecl r : unit.ast().records()) {
            Module.RecordSym rs = module.recordSymOf(r);
            if (module.recordByClass(rs.cls) == rs) records.add(new Ir.RecordDef(rs.cls, rs.comps));      // a duplicate is reported, not emitted
        }
        List<Ir.EnumDef> enums = new ArrayList<>();
        for (Syntax.EnumDecl e : unit.ast().enums()) {
            Module.EnumSym es = module.enumSymOf(e);
            if (module.enumByClass(es.cls) != es) continue;
            enums.add(new Ir.EnumDef(es.cls, es.variants.stream().map(v -> new Ir.VariantDef(v.name, v.cls, v.comps)).toList()));
        }
        return new Ir.File(pkg, fileClass, out, records, enums);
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
            cs.add(new Ir.Param(p.name(), t));
        }
        return cs;
    }

    /** Names Java does not allow for a record component (JLS 8.10.1). */
    private static final Set<String> FORBIDDEN_COMPONENTS = Set.of("clone", "finalize", "getClass", "hashCode", "notify", "notifyAll", "toString", "wait");

    static boolean isMain(Fn fn) { return fn.name().equals("main") && fn.params().isEmpty() && fn.ret() == null; }

    private Ty type(TypeRef t) {
        return switch (t.name()) {
            case "Int" -> t.nullable() ? unsupported(t.pos(), "`?Int` (a boxed integer)") : Ty.Prim.INT;
            case "Bool" -> t.nullable() ? unsupported(t.pos(), "`?Bool`") : Ty.Prim.BOOL;
            case "Unit" -> Ty.Prim.UNIT;
            default -> {
                String c = classes.get(t.name());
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
                    Ir.Expr init = l.init() == null ? null : expr(l.init(), env);
                    Ty declared = l.type() == null ? null : type(l.type());
                    Ty ty = declared != null ? declared : (init.ty() == Ty.Prim.NULL ? nullUntyped(l) : init.ty());
                    if (declared != null && init != null) assign(declared, init.ty(), l.init().pos());
                    if (ty == Ty.Prim.UNIT) { report(Diag.at("U0202", l.pos(), "a `Unit` value cannot be stored in `" + l.name() + "`")); ty = Ty.Prim.ERROR; }
                    if (env.types.containsKey(l.name())) report(Diag.at("U0206", l.pos(), "`" + l.name() + "` is already defined here"));
                    int slot = env.next++;
                    env.types.put(l.name(), ty);
                    env.declared.put(l.name(), ty);
                    env.slots.put(l.name(), slot);
                    if (l.mutable()) env.mutable.add(l.name());
                    if (init == null) env.uninit.add(l.name());
                    out.add(new Ir.Let(l.name(), slot, ty, init));
                }
                case Assign a -> {
                    Ty t = env.declared.get(a.name());
                    Ir.Expr v = expr(a.value(), env);
                    if (t == null) report(Diag.at("U0201", a.pos(), "unknown name `" + a.name() + "`"));
                    else {
                        if (!env.mutable.contains(a.name())) report(Diag.at("U0214", a.pos(), "`" + a.name() + "` cannot be assigned: it is not a `var`", "declare it with `var " + a.name() + " = ...`"));
                        else assign(t, v.ty(), a.value().pos());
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
                    report(Diag.at("U0901", f.pos(), "`for x in collection` is not supported yet (it needs arrays and generics)", "a range works: `for i in 0..n { ... }`"));
                    expr(f.collection(), env);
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
                    if (r.value() == null) {
                        if (ret != Ty.Prim.UNIT) report(Diag.at("U0202", r.pos(), "`return` needs a `" + ret.show() + "`"));
                        out.add(new Ir.Return(null));
                    } else {
                        Ir.Expr v = expr(r.value(), env);
                        if (ret == Ty.Prim.UNIT) report(Diag.at("U0202", r.pos(), "this function returns nothing, but `return` has a value"));
                        else assign(ret, v.ty(), r.value().pos());
                        out.add(new Ir.Return(v));
                    }
                    terminates = true;
                }
                case Do d -> out.add(new Ir.Do(expr(d.expr(), env)));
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
        boolean thenEnds = block(i.then(), thenEnv, ret, thenOut);
        boolean elseEnds = block(i.otherwise(), elseEnv, ret, elseOut);
        out.add(new Ir.If(cond, thenOut, elseOut));
        // A `var x: T` is assigned after the `if` only if every branch that continues assigned it.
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
    private void assign(Ty to, Ty from, Syntax.Pos at) {
        if (to == Ty.Prim.ERROR || from == Ty.Prim.ERROR) return;
        if (to instanceof Ty.Ref t && from == Ty.Prim.NULL) {
            if (!t.nullable()) report(Diag.at("U0301", at, "`null` is not a `" + to.show() + "`", "make the type `?" + to.show() + "`"));
            return;
        }
        if (to instanceof Ty.Ref t && from instanceof Ty.Ref f) {
            if (!t.cls().equals(f.cls()) && !t.cls().equals("java/lang/Object")) { report(Diag.at("U0202", at, "expected `" + to.show() + "`, found `" + from.show() + "`")); return; }
            if (!t.nullable() && f.nullable()) report(Diag.at("U0301", at, "`" + from.show() + "` where `" + to.show() + "` is required",
                    "check it first: `if x == null { return ... }`, or have a stub say that Java never returns null"));
            return;
        }
        if (to != from) report(Diag.at("U0202", at, "expected `" + to.show() + "`, found `" + from.show() + "`"));
    }

    private Ir.Expr expr(Expr e, Env env) {
        switch (e) {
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
                    if (!(t == Ty.Prim.INT || t == Ty.Prim.BOOL || t instanceof Ty.Ref)) {
                        report(Diag.at("U0202", x.pos(), "`{...}` in a string takes an Int, a Bool, a String or an object, not `" + t.show() + "`"));
                        bad = true;
                    } else parts.add(p);
                }
                return bad ? new Ir.Lit(0, Ty.Prim.ERROR) : new Ir.Concat(parts);
            }
            case Unary u -> {
                Ir.Expr x = expr(u.operand(), env);
                Ty want = u.op().equals("-") ? Ty.Prim.INT : Ty.Prim.BOOL;
                if (x.ty() == Ty.Prim.ERROR) return x;
                if (x.ty() != want) { report(Diag.at("U0202", u.pos(), "`" + u.op() + "` needs a `" + want.show() + "`, found `" + x.ty().show() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                return u.op().equals("-") ? new Ir.Bin("-", new Ir.Lit(0, Ty.Prim.INT), x, Ty.Prim.INT)       // 0 - x: the checked subtraction panics on MIN
                                          : new Ir.Bin("==", x, new Ir.Lit(false, Ty.Prim.BOOL), Ty.Prim.BOOL);
            }
            case BoolLit l -> { return new Ir.Lit(l.value(), Ty.Prim.BOOL); }
            case NullLit l -> { return new Ir.Lit(null, Ty.Prim.NULL); }
            case Name n -> {
                if (env.uninit.contains(n.name())) report(Diag.at("U0215", n.pos(), "`" + n.name() + "` can be read before it is assigned", "assign it on every path first, or give it a value where it is declared"));
                Ty t = env.types.get(n.name());
                if (t == null) {
                    report(Diag.at("U0201", n.pos(), "unknown name `" + n.name() + "`"));
                    return new Ir.Lit(0, Ty.Prim.ERROR);
                }
                return new Ir.Local(n.name(), env.slots.get(n.name()), t);
            }
            case Match m -> { return matchExpr(m, env); }
            case Member m -> {
                if (m.recv() instanceof Name en && !env.types.containsKey(en.name()) && enumNamed(en.name()) != null) {
                    Module.EnumSym es = enumNamed(en.name());
                    Module.VariantSym v = es.variant(m.name());
                    if (v == null) { report(Diag.at("U0203", m.pos(), "enum `" + es.ast.name() + "` has no variant `" + m.name() + "`", "its variants are " + String.join(", ", es.variants.stream().map(x -> x.name).toList()))); return new Ir.Lit(0, Ty.Prim.ERROR); }
                    if (!v.comps.isEmpty()) { report(Diag.at("U0216", m.pos(), "`" + es.ast.name() + "." + v.name + "` has " + v.comps.size() + " component" + (v.comps.size() == 1 ? "" : "s") + ": write `" + es.ast.name() + "." + v.name + "(...)`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                    return new Ir.Instance(v.cls, new Ty.Ref(es.cls, false));
                }
                Ir.Expr recv = expr(m.recv(), env);
                if (recv.ty() == Ty.Prim.ERROR) return recv;
                if (!(recv.ty() instanceof Ty.Ref r)) { report(Diag.at("U0202", m.pos(), "`" + recv.ty().show() + "` has no components")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                if (r.nullable()) { report(Diag.at("U0304", m.pos(), "`." + m.name() + "` on `" + recv.ty().show() + "`, which can be null", "check it first: `if x == null { return ... }`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                Module.RecordSym rs = module.recordByClass(r.cls());
                if (rs == null) { report(Diag.at("U0901", m.pos(), "reading a field of a Java class (`." + m.name() + "`) is not supported yet", "call its method instead: `x." + m.name() + "()`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
                for (Ir.Param p : rs.comps)
                    if (p.name().equals(m.name())) return p.ty() == Ty.Prim.ERROR ? new Ir.Lit(0, Ty.Prim.ERROR) : new Ir.Call("virtual", rs.cls, m.name(), "()" + descriptor(p.ty()), recv, List.of(), p.ty(), false);
                report(Diag.at("U0203", m.pos(), "record `" + rs.ast.name() + "` has no component `" + m.name() + "`", "its components are " + String.join(", ", rs.comps.stream().map(Ir.Param::name).toList())));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            case Bin b -> { return bin(b, env); }
            case Call c -> { return call(c, env); }
        }
    }

    /** `match`: the scrutinee is an enum value; every variant is covered or there is a `_` arm; the arms agree on a type. */
    private Ir.Expr matchExpr(Match m, Env env) {
        Ir.Expr scr = expr(m.scrutinee(), env);
        if (scr.ty() == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR);
        Module.EnumSym es = scr.ty() instanceof Ty.Ref r ? module.enumByClass(r.cls()) : null;
        if (es == null) { report(Diag.at("U0202", m.pos(), "`match` needs an enum value, found `" + scr.ty().show() + "`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (((Ty.Ref) scr.ty()).nullable()) { report(Diag.at("U0304", m.pos(), "`match` on `" + scr.ty().show() + "`, which can be null", "check it first: `if x == null { return ... }`")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        int tmp = env.next++;
        Set<String> covered = new HashSet<>();
        boolean wildcard = false;
        List<Ir.MatchArm> arms = new ArrayList<>();
        List<Syntax.Pos> bodyPos = new ArrayList<>();
        int maxNext = env.next;
        for (Arm arm : m.arms()) {
            Pattern p = arm.pattern();
            Env armEnv = env.copy();
            List<Ir.Binding> bindings = new ArrayList<>();
            String variantCls = null;
            if (wildcard) { report(Diag.at("U0211", arm.pos(), "unreachable arm: an earlier `_` covers everything")); continue; }
            if (p.variant() == null) wildcard = true;
            else {
                if (!es.cls.equals(classes.get(p.enumName()))) { report(Diag.at("U0202", p.pos(), "this pattern is for `" + p.enumName() + "`, but the value is a `" + es.ast.name() + "`")); continue; }
                Module.VariantSym v = es.variant(p.variant());
                if (v == null) { report(Diag.at("U0203", p.pos(), "enum `" + es.ast.name() + "` has no variant `" + p.variant() + "`", "its variants are " + String.join(", ", es.variants.stream().map(x -> x.name).toList()))); continue; }
                if (!covered.add(v.name)) { report(Diag.at("U0211", arm.pos(), "unreachable arm: `" + es.ast.name() + "." + v.name + "` is already covered")); continue; }
                variantCls = v.cls;
                int given = p.binders() == null ? 0 : p.binders().size();
                if (given != v.comps.size()) {
                    report(Diag.at("U0216", p.pos(), "`" + es.ast.name() + "." + v.name + "` has " + v.comps.size() + " component" + (v.comps.size() == 1 ? "" : "s") + (v.comps.isEmpty() ? "" : " (" + String.join(", ", v.comps.stream().map(x -> x.name() + ": " + x.ty().show()).toList()) + ")") + ", the pattern names " + given,
                            v.comps.isEmpty() ? null : "name each one, or `_` to ignore it"));
                    for (String name : p.binders() == null ? List.<String>of() : p.binders())         // the names exist (as errors) so the body does not cascade
                        if (!name.equals("_") && !armEnv.types.containsKey(name)) { armEnv.types.put(name, Ty.Prim.ERROR); armEnv.declared.put(name, Ty.Prim.ERROR); armEnv.slots.put(name, armEnv.next++); }
                } else for (int k = 0; k < given; k++) {
                    String name = p.binders().get(k);
                    if (name.equals("_")) continue;
                    if (armEnv.types.containsKey(name)) { report(Diag.at("U0206", p.binderPos().get(k), "`" + name + "` is already defined here")); continue; }
                    Ty ty = v.comps.get(k).ty();
                    int slot = armEnv.next++;
                    armEnv.types.put(name, ty); armEnv.declared.put(name, ty); armEnv.slots.put(name, slot);
                    bindings.add(new Ir.Binding(slot, name, ty, v.comps.get(k).name()));
                }
            }
            Ir.Expr body = expr(arm.body(), armEnv);
            maxNext = Math.max(maxNext, armEnv.next);
            arms.add(new Ir.MatchArm(variantCls, bindings, body));
            bodyPos.add(arm.body().pos());
        }
        env.next = maxNext;
        if (!wildcard) {
            List<String> missing = es.variants.stream().map(v -> v.name).filter(n -> !covered.contains(n)).toList();
            if (!missing.isEmpty()) report(Diag.at("U0212", m.pos(), "`match` does not cover " + String.join(", ", missing.stream().map(n -> es.ast.name() + "." + n).toList()), "add the missing arms, or a `_ => ...` arm"));
        }
        // The arms agree on one type; `null` or a `?T` arm makes it `?T`.
        Ty join = null; boolean sawNull = false, error = false;
        for (int k = 0; k < arms.size(); k++) {
            Ty t = arms.get(k).body().ty();
            if (t == Ty.Prim.ERROR) { error = true; continue; }
            if (t == Ty.Prim.NULL) { sawNull = true; continue; }
            if (join == null) join = t;
            else if (join instanceof Ty.Ref a && t instanceof Ty.Ref b && a.cls().equals(b.cls())) join = a.withNullable(a.nullable() || b.nullable());
            else if (!join.equals(t)) { report(Diag.at("U0202", bodyPos.get(k), "the arms of a `match` must have one type: `" + join.show() + "` and `" + t.show() + "`")); error = true; }
        }
        if (sawNull) {
            if (join instanceof Ty.Ref r) join = r.withNullable(true);
            else if (join == null && !error) { report(Diag.at("U0202", m.pos(), "every arm is `null`: the `match` has no type")); error = true; }
            else if (join != null) { report(Diag.at("U0301", m.pos(), "an arm is `null` but the others are `" + join.show() + "`")); error = true; }
        }
        if (error || join == null) return new Ir.Lit(0, Ty.Prim.ERROR);
        return new Ir.Match(scr, tmp, arms, join);
    }

    private Ir.Expr bin(Bin b, Env env) {
        Ir.Expr l = expr(b.left(), env), r = expr(b.right(), env);
        Ty lt = l.ty(), rt = r.ty();
        if (lt == Ty.Prim.ERROR || rt == Ty.Prim.ERROR) return new Ir.Bin(b.op(), l, r, Ty.Prim.ERROR);
        switch (b.op()) {
            case "&&", "||" -> {
                if (lt != Ty.Prim.BOOL || rt != Ty.Prim.BOOL) { report(Diag.at("U0202", b.pos(), "`" + b.op() + "` needs two `Bool`, found `" + lt.show() + "` and `" + rt.show() + "`")); return new Ir.Bin(b.op(), l, r, Ty.Prim.ERROR); }
                return new Ir.Bin(b.op(), l, r, Ty.Prim.BOOL);
            }
            case "+", "-", "*", "/", "%", "+%", "-%", "*%" -> {
                if (lt != Ty.Prim.INT || rt != Ty.Prim.INT) { report(Diag.at("U0202", b.pos(), "`" + b.op() + "` needs two `Int`, found `" + lt.show() + "` and `" + rt.show() + "`")); return new Ir.Bin(b.op(), l, r, Ty.Prim.ERROR); }
                return new Ir.Bin(b.op(), l, r, Ty.Prim.INT);
            }
            case "<", ">", "<=", ">=" -> {
                if (lt != Ty.Prim.INT || rt != Ty.Prim.INT) report(Diag.at("U0202", b.pos(), "`" + b.op() + "` needs two `Int`, found `" + lt.show() + "` and `" + rt.show() + "`"));
                return new Ir.Bin(b.op(), l, r, Ty.Prim.BOOL);
            }
            default -> {   // == and !=
                boolean ok = lt == rt && lt != Ty.Prim.UNIT
                        || lt instanceof Ty.Ref && rt == Ty.Prim.NULL || lt == Ty.Prim.NULL && rt instanceof Ty.Ref
                        || lt instanceof Ty.Ref a && rt instanceof Ty.Ref c && a.cls().equals(c.cls());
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

    private Ir.Expr call(Call c, Env env) {
        List<Ir.Expr> args = new ArrayList<>();
        for (Expr a : c.args()) args.add(expr(a, env));
        boolean bad = args.stream().anyMatch(a -> a.ty() == Ty.Prim.ERROR);

        if (c.recv() == null && (c.name().equals("println") || c.name().equals("print")) && !isDeclared(c.name()) && !isRecordName(c.name())) {   // the prelude: user functions win
            if (args.size() != 1) { report(Diag.at("U0204", c.pos(), "`" + c.name() + "` takes 1 argument, not " + args.size())); return new Ir.Lit(0, Ty.Prim.ERROR); }
            Ty t = args.get(0).ty();
            if (t == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR);
            if (!(t == Ty.Prim.INT || t == Ty.Prim.BOOL || t instanceof Ty.Ref)) {
                report(Diag.at("U0202", c.args().get(0).pos(), "`" + c.name() + "` prints an Int, a Bool, a String or an object (through its `toString`), not `" + t.show() + "`"));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            return new Ir.Print(args.get(0), c.name().equals("println"));
        }
        if (c.recv() == null && !isDeclared(c.name()) && classes.get(c.name()) != null && module.recordByClass(classes.get(c.name())) != null) {
            Module.RecordSym rs = module.recordByClass(classes.get(c.name()));
            if (rs.comps.size() != args.size()) {
                report(Diag.at("U0216", c.pos(), "`" + rs.ast.name() + "` has " + rs.comps.size() + " component" + (rs.comps.size() == 1 ? "" : "s") + " (" + String.join(", ", rs.comps.stream().map(p -> p.name() + ": " + p.ty().show()).toList()) + "), not " + args.size()));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            StringBuilder d = new StringBuilder("(");
            for (int k = 0; k < args.size(); k++) { assign(rs.comps.get(k).ty(), args.get(k).ty(), c.args().get(k).pos()); d.append(descriptor(rs.comps.get(k).ty())); }
            if (bad) return new Ir.Lit(0, Ty.Prim.ERROR);
            return new Ir.New(rs.cls, d + ")V", args, new Ty.Ref(rs.cls, false));
        }
        if (c.recv() instanceof Name en && !env.types.containsKey(en.name()) && enumNamed(en.name()) != null) {
            Module.EnumSym es = enumNamed(en.name());
            Module.VariantSym v = es.variant(c.name());
            if (v == null) { report(Diag.at("U0203", c.pos(), "enum `" + es.ast.name() + "` has no variant `" + c.name() + "`", "its variants are " + String.join(", ", es.variants.stream().map(x -> x.name).toList()))); return new Ir.Lit(0, Ty.Prim.ERROR); }
            if (v.comps.size() != args.size() || v.comps.isEmpty()) {
                report(Diag.at("U0216", c.pos(), v.comps.isEmpty() ? "`" + es.ast.name() + "." + v.name + "` has no components: write it without parentheses"
                        : "`" + es.ast.name() + "." + v.name + "` has " + v.comps.size() + " component" + (v.comps.size() == 1 ? "" : "s") + " (" + String.join(", ", v.comps.stream().map(p -> p.name() + ": " + p.ty().show()).toList()) + "), not " + args.size()));
                return new Ir.Lit(0, Ty.Prim.ERROR);
            }
            StringBuilder d = new StringBuilder("(");
            for (int k = 0; k < args.size(); k++) { assign(v.comps.get(k).ty(), args.get(k).ty(), c.args().get(k).pos()); d.append(descriptor(v.comps.get(k).ty())); }
            if (bad) return new Ir.Lit(0, Ty.Prim.ERROR);
            return new Ir.New(v.cls, d + ")V", args, new Ty.Ref(es.cls, false));
        }
        if (c.recv() == null && c.name().equals("main")) {
            report(Diag.at("U0219", c.pos(), "`main` is the entry point and cannot be called"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (c.recv() == null) {                       // a function of the program: this file, this package, or an import
            Module.FnSym sym = lookupFn(c.name(), c.pos());
            if (sym == null) return new Ir.Lit(0, Ty.Prim.ERROR);
            Ir.Fn sig = sym.sig;
            if (sig.params().size() != args.size()) { report(Diag.at("U0204", c.pos(), "`" + c.name() + "` takes " + sig.params().size() + " arguments, not " + args.size())); return new Ir.Lit(0, Ty.Prim.ERROR); }
            for (int k = 0; k < args.size(); k++) assign(sig.params().get(k).ty(), args.get(k).ty(), c.args().get(k).pos());
            StringBuilder d = new StringBuilder("(");
            for (Ir.Param p : sig.params()) d.append(descriptor(p.ty()));
            return new Ir.Call("static", sym.unit.internalName(), c.name(), d + ")" + descriptor(sig.ret()), null, args, sig.ret(), false);
        }

        // `Class.method(...)`: a static call, when the name is a class and not a variable.
        if (c.recv() instanceof Name n && !env.types.containsKey(n.name()) && classes.containsKey(n.name())) {
            String owner = classes.get(n.name());
            return member(c, owner, null, args, bad, true);
        }
        Ir.Expr recv = expr(c.recv(), env);
        if (recv.ty() == Ty.Prim.ERROR) return new Ir.Lit(0, Ty.Prim.ERROR);
        if (!(recv.ty() instanceof Ty.Ref r)) { report(Diag.at("U0202", c.pos(), "`" + recv.ty().show() + "` has no methods")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (r.nullable()) {
            report(Diag.at("U0304", c.pos(), "`." + c.name() + "` on `" + recv.ty().show() + "`, which can be null",
                    "check it first: `if x == null { return ... }`"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (module.recordByClass(r.cls()) != null) {
            report(Diag.at("U0203", c.pos(), "`" + r.cls().substring(r.cls().lastIndexOf('/') + 1) + "` is a record: read a component as `x." + c.name() + "`, not `x." + c.name() + "()`"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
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
        report(Diag.at("U0201", at, "unknown function `" + name + "`", "a function of another package needs `import package." + name + "`"));
        return null;
    }

    private Ir.Expr member(Call c, String owner, Ir.Expr recv, List<Ir.Expr> args, boolean badArgs, boolean wantStatic) {
        if (java.find(owner).isEmpty()) { report(Diag.at("U0404", c.pos(), "class `" + owner.replace('/', '.') + "` is not on the classpath")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        if (!java.isPublic(owner)) { report(Diag.at("U0404", c.pos(), "class `" + owner.replace('/', '.') + "` is not public (the prototype reads public API only)")); return new Ir.Lit(0, Ty.Prim.ERROR); }
        List<JavaIndex.Method> candidates = new ArrayList<>();
        for (JavaIndex.Method m : java.methods(owner, c.name()))
            if (m.isStatic() == wantStatic && m.params().size() == args.size()) candidates.add(m);
        if (candidates.isEmpty()) {
            report(Diag.at("U0203", c.pos(), "`" + owner.substring(owner.lastIndexOf('/') + 1) + "` has no " + (wantStatic ? "static " : "") + "method `" + c.name() + "` with " + args.size() + " parameters the prototype can call"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        if (badArgs) return new Ir.Lit(0, Ty.Prim.ERROR);
        // Exact match on the type of each argument; the null checks come after, so the message is about nullness and not about overloads.
        List<JavaIndex.Method> fit = candidates.stream().filter(m -> {
            for (int k = 0; k < args.size(); k++) if (!sameShape(m.params().get(k), args.get(k).ty())) return false;
            return true;
        }).toList();
        if (fit.size() != 1) {
            report(Diag.at(fit.isEmpty() ? "U0203" : "U0204", c.pos(), (fit.isEmpty() ? "no overload of `" + c.name() + "` takes (" : "`" + c.name() + "` is ambiguous for (")
                    + String.join(", ", args.stream().map(a -> a.ty().show()).toList()) + ")"));
            return new Ir.Lit(0, Ty.Prim.ERROR);
        }
        JavaIndex.Method m = fit.get(0);
        for (int k = 0; k < args.size(); k++) assign(m.params().get(k), args.get(k).ty(), c.args().get(k).pos());
        // The symbolic owner is the class the program names (Java's qualifying type), not the class that declares the method:
        // the declaring class can be package-private while the public subclass is not.
        boolean ownerIface = java.isInterface(owner);
        String kind = wantStatic ? (ownerIface ? "static-interface" : "static") : ownerIface ? "interface" : "virtual";
        return new Ir.Call(kind, owner, m.name(), m.desc(), recv, args, m.ret(), m.retChecked());
    }

    /** Same Java shape, ignoring nullness (that is checked by `assign`, with its own message). */
    private static boolean sameShape(Ty param, Ty arg) {
        if (param instanceof Ty.Ref p) return arg == Ty.Prim.NULL || arg instanceof Ty.Ref a && (a.cls().equals(p.cls()) || p.cls().equals("java/lang/Object"));
        return param == arg;
    }

    static String descriptor(Ty t) {
        return switch (t) {
            case Ty.Prim p -> switch (p) { case INT -> "I"; case BOOL -> "Z"; case UNIT -> "V"; default -> "V"; };
            case Ty.Ref r -> "L" + r.cls() + ";";
        };
    }
}
