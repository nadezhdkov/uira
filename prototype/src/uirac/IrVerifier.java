package uirac;

import java.util.*;

/**
 * Checks the invariants the emitter relies on ("the emitter may assume the IR is valid"). A violation is a compiler bug, never a user
 * mistake: the checker should have reported one first. The compiler reports it as U0999 instead of emitting bytes that fail to verify.
 */
public final class IrVerifier {
    private final List<String> problems = new ArrayList<>();
    private Set<Integer> proven = new HashSet<>();
    private int firstLetOfFn;
    private Set<Integer> uninit = new HashSet<>();
    private String where = "";

    private final Map<String, String> superOf;        // the direct superclass of every class of the program
    private final Map<String, List<String>> ifaceOf;  // the interfaces each class names

    private java.util.function.BiPredicate<String, String> javaSub = (a, b) -> false;     // does the classpath say `a` is a `b`? Set by the compiler
    private IrVerifier(Map<String, String> superOf, Map<String, List<String>> ifaceOf) { this.superOf = superOf; this.ifaceOf = ifaceOf; }

    public static List<String> verify(Ir.File f) { return verify(f, Map.of()); }

    /** `superOf` is the class hierarchy of the whole program (the file may use classes of other files). */
    public static List<String> verify(Ir.File f, Map<String, String> superOf) { return verify(f, superOf, Map.of()); }

    public static List<String> verify(Ir.File f, Map<String, String> superOf, Map<String, List<String>> ifaceOf) { return verify(f, superOf, ifaceOf, (a, b) -> false); }

    public static List<String> verify(Ir.File f, Map<String, String> superOf, Map<String, List<String>> ifaceOf, java.util.function.BiPredicate<String, String> javaSub) {
        IrVerifier v = new IrVerifier(superOf, ifaceOf);
        v.javaSub = javaSub;
        v.notes(f.notes());
        for (Ir.Fn fn : f.fns()) v.function(f, fn);
        for (Ir.ClassDef c : f.classes()) {
            if (c.iface()) {
                v.where = c.cls();
                if (!c.fields().isEmpty() || !c.ctors().isEmpty()) v.bad("an interface has fields or constructors");
                for (Ir.Fn m : c.methods()) v.interfaceMethod(c, m);
                continue;
            }
            for (Ir.Fn k : c.ctors()) {
                v.function(f, k);
                if (k.body().isEmpty() || !(k.body().get(0) instanceof Ir.SuperInit si) || !si.cls().equals(c.superCls())) v.problems.add(c.cls() + ".<init>: the first statement is not `super(...)` of " + c.superCls());
            }
            for (Ir.Fn m : c.methods()) v.function(f, m);
        }
        return v.problems;
    }

    private void interfaceMethod(Ir.ClassDef c, Ir.Fn m) {
        where = c.cls() + "." + m.name();
        if (!m.body().isEmpty()) bad("an interface method has a body");
        if (m.params().isEmpty() || !m.params().get(0).name().equals("this") || !m.params().get(0).ty().equals(new Ty.Ref(c.cls(), false))) bad("an interface method has no receiver of the interface type");
        for (Ir.Param p : m.params()) if (p.ty() == Ty.Prim.UNIT || p.ty() == Ty.Prim.NULL || p.ty() == Ty.Prim.ERROR) bad("parameter `" + p.name() + "` has type " + p.ty().show());
        if (m.ret() == Ty.Prim.NULL || m.ret() == Ty.Prim.ERROR) bad("return type " + m.ret().show());
    }

    /** The JDK supertypes the checker relies on without reading the JDK: a `[T]` (a `java.util.List`) may be passed as an `Iterable`. */
    private static final Map<String, Set<String>> JDK_SUPERS = Map.of("java/util/List", Set.of("java/util/Collection", "java/lang/Iterable"), "java/util/Collection", Set.of("java/lang/Iterable"));

    /** Is `a` the class `b`, a subclass of it, or is `b` Object? */
    private boolean sub(String a, String b) {
        if (b.equals("java/lang/Object") || JDK_SUPERS.getOrDefault(a, Set.of()).contains(b)) return true;
        String last = a;
        for (String c = a; c != null; c = superOf.get(c)) { if (c.equals(b) || ifaceOf.getOrDefault(c, List.of()).contains(b)) return true; last = c; }
        return javaSub.test(a, b) || javaSub.test(last, b);        // `last` is the Java class a program class extends, when it extends one
    }

    private static final java.util.regex.Pattern DESCRIPTOR = java.util.regex.Pattern.compile("L[A-Za-z0-9_$]+(/[A-Za-z0-9_$]+)*;");

    /** An annotation to write must be well formed: the emitter writes it as given. */
    private void notes(Ir.Annotations notes) {
        where = "annotations";
        for (Map<String, List<Ir.Annot>> slots : notes.all())
            for (List<Ir.Annot> as : slots.values())
                for (Ir.Annot a : as) {
                    if (!DESCRIPTOR.matcher(a.desc()).matches()) bad("annotation type `" + a.desc() + "` is not a class descriptor");
                    Set<String> names = new HashSet<>();
                    for (Ir.AnnotElem e : a.elems()) {
                        if (!names.add(e.name())) bad("annotation `" + a.desc() + "` gives `" + e.name() + "` twice");
                        annotValue(a.desc() + "." + e.name(), e.value());
                    }
                }
    }

    private void annotValue(String at, Ir.AnnotValue v) {
        switch (v.kind()) {
            case 'I' -> { if (!(v.v() instanceof Integer)) bad(at + ": an Int value that is not an Integer"); }
            case 'Z' -> { if (!(v.v() instanceof Boolean)) bad(at + ": a Bool value that is not a Boolean"); }
            case 's' -> { if (!(v.v() instanceof String)) bad(at + ": a String value that is not a String"); }
            case 'e' -> { if (!(v.v() instanceof String) || v.enumDesc() == null || !DESCRIPTOR.matcher(v.enumDesc()).matches()) bad(at + ": a malformed enum constant"); }
            case '[' -> { if (v.items() == null) bad(at + ": an array without items"); else for (Ir.AnnotValue x : v.items()) annotValue(at, x); }
            default -> bad(at + ": unknown value kind `" + v.kind() + "`");
        }
    }

    private void bad(String what) { problems.add(where + ": " + what); }

    private void function(Ir.File f, Ir.Fn fn) {
        where = f.pkg() + "." + f.className() + "." + fn.name();
        loops.clear();
        Map<Integer, Ty> slots = new HashMap<>();
        { int at = 0; for (Ir.Param p : fn.params()) { slots.put(at, p.ty()); at += p.ty().width(); } }
        for (Ir.Param p : fn.params()) if (p.ty() == Ty.Prim.UNIT || p.ty() == Ty.Prim.NULL || p.ty() == Ty.Prim.ERROR) bad("parameter `" + p.name() + "` has type " + p.ty().show());
        if (fn.ret() == Ty.Prim.NULL || fn.ret() == Ty.Prim.ERROR) bad("return type " + fn.ret().show());
        boolean isMain = fn.name().equals("main") && fn.params().isEmpty() && fn.ret() == Ty.Prim.UNIT;
        // slot 0 of the emitted `main(String[] args)` is the arguments: locals start at 1
        firstLetOfFn = isMain ? 1 : fn.params().stream().mapToInt(p -> p.ty().width()).sum();
        curRet = fn.ret();
        boolean ends = block(fn.body(), slots, new HashSet<>(), new HashSet<>(), fn.ret(), firstLetOfFn);
        if (!ends && fn.ret() != Ty.Prim.UNIT) bad("a function returning " + fn.ret().show() + " can end without a return");
    }

    /** The slots a list of statements assigns, anywhere inside it. */
    private static Set<Integer> assignedSlots(List<Ir.Stmt> ss) {
        Set<Integer> out = new HashSet<>();
        for (Ir.Stmt s : ss) switch (s) {
            case Ir.Assign a -> out.add(a.slot());
            case Ir.If i -> { out.addAll(assignedSlots(i.then())); out.addAll(assignedSlots(i.otherwise())); }
            case Ir.While w -> { out.addAll(assignedSlots(w.body())); out.addAll(assignedSlots(w.step())); }
            default -> { }
        }
        return out;
    }

    /** Set by `block` for its caller: the `var`s still unassigned where the block ends. */
    private Set<Integer> outUninit = new HashSet<>();
    private final Deque<boolean[]> loops = new ArrayDeque<>();      // per enclosing loop: did a `break` target it

    /** Returns true when control cannot reach the end of the block (`return`, `break`, `continue`, a loop that never ends). `slots` is the scope: slot to declared type. */
    private Ty curRet = Ty.Prim.UNIT;          // the return type of the function being verified: `?` needs a `Result`

    private boolean block(List<Ir.Stmt> body, Map<Integer, Ty> scope, Set<Integer> narrowedIn, Set<Integer> uninitIn, Ty ret, int firstLet) {
        Map<Integer, Ty> slots = new HashMap<>(scope);
        Set<Integer> narrowed = new HashSet<>(narrowedIn);      // slots proven non-null here, by a null check or an assignment that dominates this point
        Set<Integer> uninit = new HashSet<>(uninitIn);          // `var`s not yet assigned on every path to here
        this.proven = narrowed;
        this.uninit = uninit;
        boolean ends = false;
        for (Ir.Stmt s : body) {
            if (ends) bad("a statement after a `return`, `break` or `continue`");
            this.proven = narrowed;
            this.uninit = uninit;
            switch (s) {
                case Ir.Let l -> {
                    Ty init = l.init() == null ? null : expr(l.init(), slots);
                    if (l.slot() < firstLet) bad("`let " + l.name() + "` uses slot " + l.slot() + ", which belongs to a parameter");
                    for (var live : slots.entrySet())      // a `Long` holds two slots: neither half may be reused while it is live
                        if (live.getKey() < l.slot() + l.ty().width() && l.slot() < live.getKey() + live.getValue().width()) { bad("`let " + l.name() + "` reuses the live slot " + live.getKey() + (live.getKey() == l.slot() ? "" : " (it overlaps a `Long`)")); break; }
                    if (l.ty() == Ty.Prim.UNIT || l.ty() == Ty.Prim.NULL || l.ty() == Ty.Prim.ERROR) bad("`let " + l.name() + "` has type " + l.ty().show());
                    if (init != null && !accepts(l.ty(), init)) bad("`let " + l.name() + "` of type " + l.ty().show() + " initialised with " + init.show());
                    slots.put(l.slot(), l.ty());
                    if (init == null) uninit.add(l.slot());
                }
                case Ir.Assign a -> {
                    Ty v = expr(a.value(), slots);
                    Ty declared = slots.get(a.slot());
                    if (declared == null) bad("`" + a.name() + "` is assigned in slot " + a.slot() + ", which is not in scope");
                    else {
                        if (!declared.equals(a.ty())) bad("`" + a.name() + "` is " + declared.show() + " but is assigned as " + a.ty().show());
                        if (!accepts(declared, v)) bad("`" + a.name() + "` of type " + declared.show() + " assigned " + v.show());
                        if (declared instanceof Ty.Ref d && d.nullable() && v instanceof Ty.Ref vr && !vr.nullable()) narrowed.add(a.slot()); else narrowed.remove(a.slot());
                    }
                    uninit.remove(a.slot());
                }
                case Ir.Do d -> expr(d.expr(), slots);
                case Ir.SetJavaField sf -> {
                    if (sf.recv() != null) {
                        Ty rt = expr(sf.recv(), slots);
                        if (!(rt instanceof Ty.Ref rr) || rr.nullable() || !sub(rr.cls(), sf.owner())) bad("Java field `" + sf.name() + "` of " + sf.owner() + " assigned on " + rt.show());
                    }
                    Ty vt = expr(sf.value(), slots);
                    if (!accepts(sf.ty(), vt)) bad("Java field `" + sf.name() + "` of type " + sf.ty().show() + " assigned " + vt.show());
                    boolean ok = switch (sf.desc().charAt(0)) { case 'I' -> sf.ty() == Ty.Prim.INT; case 'J' -> sf.ty() == Ty.Prim.LONG; case 'Z' -> sf.ty() == Ty.Prim.BOOL; default -> sf.ty() instanceof Ty.Ref; };
                    if (!ok) bad("Java field `" + sf.name() + "` is " + sf.desc() + " but is assigned as " + sf.ty().show());
                }
                case Ir.SetField sf -> {
                    Ty rt = expr(sf.recv(), slots);
                    if (!(rt instanceof Ty.Ref rr) || rr.nullable() || !sub(rr.cls(), sf.owner())) bad("field `" + sf.name() + "` of " + sf.owner() + " assigned on " + rt.show());
                    Ty vt = expr(sf.value(), slots);
                    if (!accepts(sf.ty(), vt)) bad("field `" + sf.name() + "` of type " + sf.ty().show() + " assigned " + vt.show());
                }
                case Ir.SuperInit si -> {
                    List<String> params = descriptorParams(si.desc());
                    if (!si.desc().endsWith(")V")) bad("a constructor descriptor `" + si.desc() + "` does not return void");
                    if (params.size() != si.args().size()) bad("`super` takes " + params.size() + " arguments, the call has " + si.args().size());
                    for (int k = 0; k < Math.min(params.size(), si.args().size()); k++) {
                        Ty a = expr(si.args().get(k), slots);
                        String p = params.get(k);
                        boolean ok = switch (p.charAt(0)) {
                            case 'I' -> a == Ty.Prim.INT;
                            case 'J' -> a == Ty.Prim.LONG;
                            case 'Z' -> a == Ty.Prim.BOOL;
                            case 'L' -> a == Ty.Prim.NULL || a instanceof Ty.Ref ar && (p.equals("Ljava/lang/Object;") || sub(ar.cls(), p.substring(1, p.length() - 1)));
                        case '[' -> a == Ty.Prim.NULL || a instanceof Ty.Ref ar && ar.cls().equals(p);
                            default -> false;
                        };
                        if (!ok) bad("argument " + k + " of `super` is " + a.show() + " for " + p);
                    }
                }
                case Ir.Return r -> {
                    if (r.value() == null) { if (ret != Ty.Prim.UNIT) bad("`return` without a value in a function returning " + ret.show()); }
                    else {
                        Ty t = expr(r.value(), slots);
                        if (ret == Ty.Prim.UNIT) bad("`return` with a value in a function returning Unit");
                        else if (!accepts(ret, t)) bad("returns " + t.show() + " from a function returning " + ret.show());
                    }
                    ends = true;
                }
                case Ir.Break b -> { if (loops.isEmpty()) bad("`break` outside a loop"); else loops.peek()[0] = true; ends = true; }
                case Ir.Continue k -> { if (loops.isEmpty()) bad("`continue` outside a loop"); ends = true; }
                case Ir.While w -> {
                    Set<Integer> assigned = assignedSlots(w.body()); assigned.addAll(assignedSlots(w.step()));
                    narrowed.removeAll(assigned);                  // the body may run before the condition is evaluated again
                    if (expr(w.cond(), slots) != Ty.Prim.BOOL) bad("the condition of a `while` is not Bool");
                    loops.push(new boolean[1]);
                    block(w.body(), slots, narrowed, uninit, ret, firstLet);
                    boolean broke = loops.pop()[0];
                    // the step runs in the scope of the loop, not of the body; a `break` or `continue` there would have nothing to target
                    block(w.step(), slots, narrowed, uninit, ret, firstLet);
                    ends |= w.cond() instanceof Ir.Lit lit && Boolean.TRUE.equals(lit.value()) && !broke;
                    this.proven = narrowed; this.uninit = uninit;
                }
                case Ir.If i -> {
                    if (expr(i.cond(), slots) != Ty.Prim.BOOL) bad("the condition of an `if` is not Bool");
                    // `x == null` / `x != null` on a nullable local proves it non-null in one branch, and after the `if` when the other ends.
                    int nullTest = -1; boolean nonNullWhenTrue = false;
                    if (i.cond() instanceof Ir.Bin b0 && (b0.op().equals("==") || b0.op().equals("!=")) && b0.left() instanceof Ir.Local lc
                            && b0.right() instanceof Ir.Lit lit && lit.value() == null && slots.get(lc.slot()) instanceof Ty.Ref dr && dr.nullable()) {
                        nullTest = lc.slot(); nonNullWhenTrue = b0.op().equals("!=");
                    }
                    Set<Integer> thenSet = new HashSet<>(narrowed), elseSet = new HashSet<>(narrowed);
                    if (nullTest >= 0) (nonNullWhenTrue ? thenSet : elseSet).add(nullTest);
                    boolean a = block(i.then(), slots, thenSet, uninit, ret, firstLet);
                    Set<Integer> thenUninit = outUninit;
                    boolean b = block(i.otherwise(), slots, elseSet, uninit, ret, firstLet);
                    Set<Integer> elseUninit = outUninit;
                    this.proven = narrowed; this.uninit = uninit;
                    if (!(a && b)) {                                // a `var` is assigned after the `if` only if every branch that continues assigned it
                        Set<Integer> still = new HashSet<>();
                        if (!a) still.addAll(thenUninit);
                        if (!b) still.addAll(elseUninit);
                        still.retainAll(slots.keySet());
                        uninit.clear(); uninit.addAll(still);
                    }
                    Set<Integer> assignedThen = assignedSlots(i.then()), assignedElse = assignedSlots(i.otherwise());
                    narrowed.removeAll(assignedThen); narrowed.removeAll(assignedElse);
                    boolean nullBranchEnds = nonNullWhenTrue ? b : a;
                    boolean survivorAssigns = (nonNullWhenTrue ? assignedThen : assignedElse).contains(nullTest);
                    if (nullTest >= 0 && nullBranchEnds && !survivorAssigns) narrowed.add(nullTest);
                    ends |= a && b;
                }
            }
        }
        this.outUninit = uninit;
        return ends;
    }

    /** Do the descriptor of an array and its element type agree (`[I` holds `Int`; `[Ljava/lang/Integer;` holds `Int` boxed)? The emitter trusts it. */
    private boolean arrayConsistent(Ty.Ref ar) {
        String comp = ar.componentDesc();
        Ty elem = ar.args().get(0);
        return switch (comp.charAt(0)) {
            case 'I' -> elem == Ty.Prim.INT;
            case 'J' -> elem == Ty.Prim.LONG;
            case 'Z' -> elem == Ty.Prim.BOOL;
            case 'L' -> {
                String cc = comp.substring(1, comp.length() - 1);
                yield elem instanceof Ty.Ref e ? e.cls().equals(cc) : elem == Ty.Prim.INT && cc.equals("java/lang/Integer") || elem == Ty.Prim.LONG && cc.equals("java/lang/Long") || elem == Ty.Prim.BOOL && cc.equals("java/lang/Boolean");
            }
            case '[' -> elem instanceof Ty.Ref e && e.cls().equals(comp);
            default -> false;
        };
    }

    /** A value stored into an array: the element type of a primitive or class array, or the box of a boxed one. */
    private void elementAccepts(Ty.Ref arr, Ty value, String what) {
        Ty elem = arr.args().get(0);
        if (arr.boxedElems()) {
            String box = arr.componentDesc().substring(1, arr.componentDesc().length() - 1);
            if (!(value instanceof Ty.Ref v) || v.nullable() || !v.cls().equals(box)) bad(what + ": a " + value.show() + " stored in " + arr.show());
        } else if (!accepts(elem, value)) bad(what + ": a " + value.show() + " stored in " + arr.show());
    }

    /** `to` accepts a value of type `from`: same shape, and a `?T` never flows into a `T`. */
    boolean accepts(Ty to, Ty from) {
        if (to instanceof Ty.Ref t && from == Ty.Prim.NULL) return t.nullable();
        // A read-only `[T]` goes only where a view may go: a `[T]`, or an `Iterable[T]` (as the checker's `listMayFlowTo` allows), never a `MutList[T]`.
        if (to instanceof Ty.Ref t && from instanceof Ty.Ref f) return sub(f.cls(), t.cls()) && (t.nullable() || !f.nullable())
                && (t.args().isEmpty() || t.args().equals(f.args()) && (t.readOnly() || !f.readOnly() || t.cls().equals("java/lang/Iterable")));
        return to == from && to != Ty.Prim.ERROR;
    }

    private Ty expr(Ir.Expr e, Map<Integer, Ty> slots) {
        switch (e) {
            case Ir.Lit l -> {
                Ty want = l.value() == null ? Ty.Prim.NULL : l.value() instanceof Integer ? Ty.Prim.INT : l.value() instanceof Long ? Ty.Prim.LONG : l.value() instanceof Boolean ? Ty.Prim.BOOL : l.value() instanceof String ? Ty.STRING : null;
                if (want == null || !want.equals(l.ty())) bad("literal " + l.value() + " has type " + l.ty().show());
                return l.ty();
            }
            case Ir.Local l -> {
                Ty declared = slots.get(l.slot());
                if (declared == null) { bad("`" + l.name() + "` reads slot " + l.slot() + ", which is not in scope"); return l.ty(); }
                // A narrowing may make a `?T` into a `T`, never the reverse and never another class.
                if (!(declared.equals(l.ty()) || declared instanceof Ty.Ref d && l.ty() instanceof Ty.Ref t && d.cls().equals(t.cls()) && d.nullable() && !t.nullable()))
                    bad("`" + l.name() + "` is " + declared.show() + " in slot " + l.slot() + " but is read as " + l.ty().show());
                else if (uninit.contains(l.slot())) bad("`" + l.name() + "` is read before it is assigned on every path");
                else if (declared instanceof Ty.Ref d && d.nullable() && l.ty() instanceof Ty.Ref t && !t.nullable() && !proven.contains(l.slot()))
                    bad("`" + l.name() + "` is read as " + l.ty().show() + " but nothing proves it is not null here");
                return l.ty();
            }
            case Ir.New n -> {
                List<String> params = descriptorParams(n.desc());
                if (!n.desc().endsWith(")V")) bad("a constructor descriptor `" + n.desc() + "` does not return void");
                if (params.size() != n.args().size()) bad("`new " + n.cls() + "` takes " + params.size() + " arguments, the call has " + n.args().size());
                for (int k = 0; k < Math.min(params.size(), n.args().size()); k++) {
                    Ty a = expr(n.args().get(k), slots);
                    String p = params.get(k);
                    boolean ok = switch (p.charAt(0)) {
                        case 'I' -> a == Ty.Prim.INT;
                            case 'J' -> a == Ty.Prim.LONG;
                        case 'Z' -> a == Ty.Prim.BOOL;
                        case 'L' -> a == Ty.Prim.NULL || a instanceof Ty.Ref ar && (p.equals("Ljava/lang/Object;") || sub(ar.cls(), p.substring(1, p.length() - 1)));
                        case '[' -> a == Ty.Prim.NULL || a instanceof Ty.Ref ar && ar.cls().equals(p);
                        default -> false;
                    };
                    if (!ok) bad("argument " + k + " of `new " + n.cls() + "` is " + a.show() + " for " + p);
                }
                if (!(n.ty() instanceof Ty.Ref nr) || nr.nullable() || !(nr.cls().equals(n.cls()) || n.cls().startsWith(nr.cls() + "$"))) bad("`new " + n.cls() + "` has type " + n.ty().show());
                return n.ty();
            }
            case Ir.GetField g -> {
                Ty rt = expr(g.recv(), slots);
                if (!(rt instanceof Ty.Ref rr) || rr.nullable() || !sub(rr.cls(), g.owner())) bad("field `" + g.name() + "` of " + g.owner() + " read from " + rt.show());
                if (g.ty() == Ty.Prim.UNIT || g.ty() == Ty.Prim.NULL || g.ty() == Ty.Prim.ERROR) bad("field `" + g.name() + "` has type " + g.ty().show());
                return g.ty();
            }
            case Ir.ArraySet as -> {
                Ty at = expr(as.arr(), slots);
                if (!(at instanceof Ty.Ref ar) || ar.nullable() || !ar.isArray()) bad("array-set on " + at.show());
                else if (!arrayConsistent(ar)) bad("the array type " + ar.show() + " does not match its descriptor " + ar.cls());
                else {
                    if (expr(as.index(), slots) != Ty.Prim.INT) bad("an array index that is not an Int");
                    elementAccepts(ar, expr(as.value(), slots), "array-set");
                }
                return Ty.Prim.UNIT;
            }
            case Ir.ArrayLen a -> {
                Ty at = expr(a.arr(), slots);
                if (!(at instanceof Ty.Ref ar) || ar.nullable() || !ar.isArray()) bad("array-length of " + at.show());
                return Ty.Prim.INT;
            }
            case Ir.ArrayGet a -> {
                Ty at = expr(a.arr(), slots);
                if (expr(a.index(), slots) != Ty.Prim.INT) bad("an array index that is not an Int");
                if (!(at instanceof Ty.Ref ar) || ar.nullable() || !ar.isArray()) { bad("array-get of " + at.show()); return a.ty(); }
                if (!arrayConsistent(ar)) { bad("the array type " + ar.show() + " does not match its descriptor " + ar.cls()); return a.ty(); }
                char comp = ar.componentDesc().charAt(0);
                if (comp == 'I' || comp == 'J' || comp == 'Z') {
                    if (a.ty() != ar.args().get(0)) bad("an element of " + ar.show() + " read as " + a.ty().show());
                    if (a.checked()) bad("a primitive array element is `checked`");
                } else {
                    String cc = comp == 'L' ? ar.componentDesc().substring(1, ar.componentDesc().length() - 1) : ar.componentDesc();
                    if (!(a.ty() instanceof Ty.Ref er) || !er.cls().equals(cc)) bad("an element of " + ar.show() + " read as " + a.ty().show());
                    else if (!er.nullable() && !a.checked()) bad("a non-null element of " + ar.show() + " is read without a check: Java can store null in any array");
                    else if (a.checked() && er.nullable()) bad("a nullable array element is `checked`");
                    else if (!er.nullable() && ar.args().get(0) instanceof Ty.Ref ae && ae.nullable() && !ar.boxedElems()) bad("an element of " + ar.show() + " is read as non-null");
                }
                return a.ty();
            }
            case Ir.NewArray n -> {
                if (!(n.ty() instanceof Ty.Ref ar) || ar.nullable() || !ar.isArray()) { bad("new-array of type " + n.ty().show()); return n.ty(); }
                if (!arrayConsistent(ar)) { bad("the array type " + ar.show() + " does not match its descriptor " + ar.cls()); return n.ty(); }
                for (Ir.Expr item : n.items()) elementAccepts(ar, expr(item, slots), "new-array");
                return n.ty();
            }
            case Ir.JavaField f -> {
                if (f.recv() != null) {
                    Ty rt = expr(f.recv(), slots);
                    if (!(rt instanceof Ty.Ref rr) || rr.nullable() || !sub(rr.cls(), f.owner())) bad("Java field `" + f.name() + "` of " + f.owner() + " read from " + rt.show());
                }
                boolean ok = switch (f.desc().charAt(0)) { case 'I' -> f.ty() == Ty.Prim.INT; case 'J' -> f.ty() == Ty.Prim.LONG; case 'Z' -> f.ty() == Ty.Prim.BOOL; case 'L' -> f.ty() instanceof Ty.Ref r && f.desc().equals("L" + r.cls() + ";"); case '[' -> f.ty() instanceof Ty.Ref r && f.desc().equals(r.cls()); default -> false; };
                if (!ok) bad("Java field `" + f.name() + "` is " + f.desc() + " but the read has type " + f.ty().show());
                if (f.checked() && !(f.ty() instanceof Ty.Ref r && !r.nullable())) bad("Java field `" + f.name() + "` is `checked` but its type is not a non-null reference");
                return f.ty();
            }
            case Ir.Instance n -> {
                if (!(n.ty() instanceof Ty.Ref nr) || nr.nullable() || !(nr.cls().equals(n.cls()) || n.cls().startsWith(nr.cls() + "$"))) bad("instance of " + n.cls() + " has type " + n.ty().show());
                return n.ty();
            }
            case Ir.Match m -> {
                Ty st = expr(m.scrutinee(), slots);
                if (!(st instanceof Ty.Ref sr) || sr.nullable()) { bad("`match` on " + st.show()); return m.ty(); }
                if (slots.containsKey(m.slot()) || m.slot() < firstLetOfFn) bad("the match temporary uses the live slot " + m.slot());
                if (m.arms().isEmpty()) bad("a `match` without arms");
                boolean wild = false;
                Set<String> seen = new HashSet<>();
                for (Ir.MatchArm arm : m.arms()) {
                    if (wild) bad("an arm after the `_` arm");
                    Map<Integer, Ty> armSlots = new HashMap<>(slots);
                    armSlots.put(m.slot(), st);
                    if (arm.variantCls() == null) wild = true;
                    else {
                        if (!arm.variantCls().startsWith(sr.cls() + "$")) bad("arm `" + arm.variantCls() + "` is not a variant of " + sr.cls());
                        if (!seen.add(arm.variantCls())) bad("two arms for " + arm.variantCls());
                    }
                    for (Ir.Binding b : arm.bindings()) {
                        if (arm.variantCls() == null) bad("a binding in the `_` arm");
                        if (armSlots.containsKey(b.slot()) || b.slot() < firstLetOfFn) bad("binding `" + b.name() + "` uses the live slot " + b.slot());
                        if (b.ty() == Ty.Prim.UNIT || b.ty() == Ty.Prim.NULL || b.ty() == Ty.Prim.ERROR) bad("binding `" + b.name() + "` has type " + b.ty().show());
                        armSlots.put(b.slot(), b.ty());
                    }
                    Ty bt = expr(arm.body(), armSlots);
                    if (m.ty() == Ty.Prim.UNIT ? bt != Ty.Prim.UNIT : !accepts(m.ty(), bt)) bad("an arm of type " + bt.show() + " in a `match` of type " + m.ty().show());
                }
                return m.ty();
            }
            case Ir.Print p -> {
                Ty t = expr(p.arg(), slots);
                if (!(t.isInteger() || t == Ty.Prim.BOOL || t instanceof Ty.Ref)) bad("print of " + t.show());
                return Ty.Prim.UNIT;
            }
            case Ir.Concat cc -> {
                if (cc.parts().isEmpty()) bad("an empty concatenation");
                for (Ir.Expr part : cc.parts()) {
                    Ty t = expr(part, slots);
                    if (!(t.isInteger() || t == Ty.Prim.BOOL || t instanceof Ty.Ref)) bad("a `{...}` part of type " + t.show());
                }
                return Ty.STRING;
            }
            case Ir.IfExpr i -> {
                if (expr(i.cond(), slots) != Ty.Prim.BOOL) bad("the condition of an `if` is not Bool");
                int nullTest = -1; boolean nonNullWhenTrue = false;
                if (i.cond() instanceof Ir.Bin b0 && (b0.op().equals("==") || b0.op().equals("!=")) && b0.left() instanceof Ir.Local lc
                        && b0.right() instanceof Ir.Lit lit && lit.value() == null && slots.get(lc.slot()) instanceof Ty.Ref dr && dr.nullable()) {
                    nullTest = lc.slot(); nonNullWhenTrue = b0.op().equals("!=");
                }
                Set<Integer> saved = proven, thenSet = new HashSet<>(saved), elseSet = new HashSet<>(saved);
                if (nullTest >= 0) (nonNullWhenTrue ? thenSet : elseSet).add(nullTest);
                proven = thenSet; Ty a = expr(i.then(), slots);
                proven = elseSet; Ty b = expr(i.otherwise(), slots);
                proven = saved;
                if (!accepts(i.ty(), a) && !(i.ty() == Ty.Prim.UNIT && a == Ty.Prim.UNIT)) bad("the `then` of an `if` is " + a.show() + " but the `if` is " + i.ty().show());
                if (!accepts(i.ty(), b) && !(i.ty() == Ty.Prim.UNIT && b == Ty.Prim.UNIT)) bad("the `else` of an `if` is " + b.show() + " but the `if` is " + i.ty().show());
                return i.ty();
            }
            case Ir.LetIn l -> {
                Ty init = expr(l.init(), slots);
                if (!accepts(l.slotTy(), init)) bad("`" + l.name() + "` of type " + l.slotTy().show() + " initialised with " + init.show());
                for (var live : slots.entrySet())
                    if (live.getKey() < l.slot() + l.slotTy().width() && l.slot() < live.getKey() + live.getValue().width()) { bad("`" + l.name() + "` reuses the live slot " + live.getKey()); break; }
                Map<Integer, Ty> inner = new HashMap<>(slots);
                inner.put(l.slot(), l.slotTy());
                Set<Integer> saved = proven;
                Ty t = expr(l.body(), inner);
                proven = saved;
                return t;
            }
            case Ir.Propagate p -> {
                Ty op = expr(p.operand(), slots);
                if (!(op instanceof Ty.Ref r) || !r.cls().equals(Ty.RESULT) || r.args().size() != 2 || r.nullable()) { bad("`?` on " + op.show()); return p.ty(); }
                if (!(curRet instanceof Ty.Ref cr) || !cr.cls().equals(Ty.RESULT)) bad("`?` in a function returning " + curRet.show());
                else if (!(cr.args().get(1) instanceof Ty.Ref er) || !er.cls().equals(p.errCls())) bad("`?` checks the error against " + p.errCls() + " in a function whose error is " + cr.args().get(1).show());
                for (var live : slots.entrySet()) if (live.getKey() == p.slot()) { bad("`?` uses the live slot " + p.slot()); break; }
                if (p.ty() == Ty.Prim.UNIT ? p.okValue() != null : p.okValue() == null) bad("`?` of " + p.ty().show() + (p.okValue() == null ? " without" : " with") + " a value");
                if (p.okValue() != null) {
                    Map<Integer, Ty> inner = new HashMap<>(slots);
                    inner.put(p.slot(), op);
                    Ty v = expr(p.okValue(), inner);
                    if (!accepts(p.ty(), v)) bad("`?` reads " + v.show() + " as " + p.ty().show());
                }
                return p.ty();
            }
            case Ir.TryCatch t -> {
                Ty b = expr(t.body(), slots);
                if (b == Ty.Prim.NULL || b == Ty.Prim.ERROR || b == Ty.Prim.INT || b == Ty.Prim.LONG || b == Ty.Prim.BOOL) bad("`try` of an unboxed " + b.show());
                if (!(t.ty() instanceof Ty.Ref r) || !r.cls().equals(Ty.RESULT)) bad("`try` has type " + t.ty().show());
                return t.ty();
            }
            case Ir.Cast k -> {
                Ty from = expr(k.operand(), slots);
                if (!(from instanceof Ty.Ref) || !(k.to() instanceof Ty.Ref)) bad("a cast between " + from.show() + " and " + k.to().show());
                else if (!((Ty.Ref) k.to()).nullable() && ((Ty.Ref) from).nullable()) bad("a cast of " + from.show() + " to the non-null " + k.to().show());
                return k.to();
            }
            case Ir.Widen w -> {
                if (expr(w.operand(), slots) != Ty.Prim.INT) bad("a widening of something that is not an Int");
                return Ty.Prim.LONG;
            }
            case Ir.Bin b -> {
                Ty l = expr(b.left(), slots), r = expr(b.right(), slots);
                switch (b.op()) {
                    case "&&", "||" -> { if (l != Ty.Prim.BOOL || r != Ty.Prim.BOOL || b.ty() != Ty.Prim.BOOL) bad("`" + b.op() + "` is not Bool, Bool -> Bool"); }
                    case "+", "-", "*", "/", "%", "+%", "-%", "*%" -> { if (!l.isInteger() || r != l || b.ty() != l) bad("`" + b.op() + "` is not T, T -> T for one of Int, Long"); }
                    case "<", ">", "<=", ">=" -> { if (!l.isInteger() || r != l || b.ty() != Ty.Prim.BOOL) bad("`" + b.op() + "` is not T, T -> Bool for one of Int, Long"); }
                    case "==", "!=" -> {
                        boolean ok = l == r && l != Ty.Prim.UNIT || l instanceof Ty.Ref && r == Ty.Prim.NULL || l == Ty.Prim.NULL && r instanceof Ty.Ref || l instanceof Ty.Ref a && r instanceof Ty.Ref c && (sub(a.cls(), c.cls()) || sub(c.cls(), a.cls()));
                        if (!ok || b.ty() != Ty.Prim.BOOL) bad("`" + b.op() + "` compares " + l.show() + " with " + r.show());
                    }
                    default -> bad("unknown operator `" + b.op() + "`");
                }
                return b.ty();
            }
            case Ir.Call c -> {
                boolean isStatic = c.kind().equals("static") || c.kind().equals("static-interface");
                if (!List.of("static", "static-interface", "virtual", "interface").contains(c.kind())) bad("unknown call kind `" + c.kind() + "`");
                if (isStatic == (c.recv() != null)) bad("`" + c.name() + "`: a " + c.kind() + " call " + (isStatic ? "has a receiver" : "has no receiver"));
                if (c.recv() != null) {
                    Ty r = expr(c.recv(), slots);
                    if (!(r instanceof Ty.Ref rr) || rr.nullable()) bad("`" + c.name() + "` is called on " + r.show() + ", which can be null");
                    else if (!sub(rr.cls(), c.owner())) bad("`" + c.name() + "` belongs to " + c.owner() + " but the receiver is " + rr.cls());
                }
                List<String> params = descriptorParams(c.desc());
                if (params.size() != c.args().size()) bad("`" + c.name() + "` takes " + params.size() + " arguments, the call has " + c.args().size());
                for (int k = 0; k < Math.min(params.size(), c.args().size()); k++) {
                    Ty a = expr(c.args().get(k), slots);
                    String p = params.get(k);
                    boolean ok = switch (p.charAt(0)) {
                        case 'I' -> a == Ty.Prim.INT;
                            case 'J' -> a == Ty.Prim.LONG;
                        case 'Z' -> a == Ty.Prim.BOOL;
                        case 'L' -> a == Ty.Prim.NULL || a instanceof Ty.Ref ar && (p.equals("Ljava/lang/Object;") || sub(ar.cls(), p.substring(1, p.length() - 1)));
                        case '[' -> a == Ty.Prim.NULL || a instanceof Ty.Ref ar && ar.cls().equals(p);
                        default -> false;
                    };
                    if (!ok) bad("argument " + k + " of `" + c.name() + "` is " + a.show() + " for " + p);
                }
                String r = c.desc().substring(c.desc().indexOf(')') + 1);
                boolean ok = switch (r.charAt(0)) { case 'I' -> c.ty() == Ty.Prim.INT; case 'J' -> c.ty() == Ty.Prim.LONG; case 'Z' -> c.ty() == Ty.Prim.BOOL; case 'V' -> c.ty() == Ty.Prim.UNIT; case 'L' -> c.ty() instanceof Ty.Ref rt2 && r.equals("L" + rt2.cls() + ";"); case '[' -> c.ty() instanceof Ty.Ref rt3 && r.equals(rt3.cls()); default -> false; };
                if (!ok) bad("`" + c.name() + "` returns " + r + " but the call has type " + c.ty().show());
                if (c.checked() && !(c.ty() instanceof Ty.Ref rt && !rt.nullable())) bad("`" + c.name() + "` is `checked` but its result is not a non-null reference");
                return c.ty();
            }
        }
    }

    private static List<String> descriptorParams(String d) {
        List<String> out = new ArrayList<>();
        int k = 1;
        while (k < d.length() && d.charAt(k) != ')') {
            int s = k;
            while (d.charAt(k) == '[') k++;
            k = d.charAt(k) == 'L' ? d.indexOf(';', k) + 1 : k + 1;
            out.add(d.substring(s, k));
        }
        return out;
    }
}
