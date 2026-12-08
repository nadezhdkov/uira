package uirac;

import java.util.*;

/**
 * Checks the invariants the emitter relies on ("the emitter may assume the IR is valid"). A violation is a compiler bug, never a user
 * mistake: the checker should have reported one first. The compiler reports it as U0999 instead of emitting bytes that fail to verify.
 */
public final class IrVerifier {
    private final List<String> problems = new ArrayList<>();
    private Set<Integer> proven = new HashSet<>();
    private String where = "";

    private IrVerifier() {}

    public static List<String> verify(Ir.File f) {
        IrVerifier v = new IrVerifier();
        for (Ir.Fn fn : f.fns()) v.function(f, fn);
        return v.problems;
    }

    private void bad(String what) { problems.add(where + ": " + what); }

    private void function(Ir.File f, Ir.Fn fn) {
        where = f.pkg() + "." + f.className() + "." + fn.name();
        Map<Integer, Ty> slots = new HashMap<>();
        for (int k = 0; k < fn.params().size(); k++) slots.put(k, fn.params().get(k).ty());
        for (Ir.Param p : fn.params()) if (p.ty() == Ty.Prim.UNIT || p.ty() == Ty.Prim.NULL || p.ty() == Ty.Prim.ERROR) bad("parameter `" + p.name() + "` has type " + p.ty().show());
        if (fn.ret() == Ty.Prim.NULL || fn.ret() == Ty.Prim.ERROR) bad("return type " + fn.ret().show());
        boolean isMain = fn.name().equals("main") && fn.params().isEmpty() && fn.ret() == Ty.Prim.UNIT;
        // slot 0 of the emitted `main(String[] args)` is the arguments: locals start at 1
        boolean ends = block(fn.body(), slots, new HashSet<>(), fn.ret(), isMain ? 1 : fn.params().size());
        if (!ends && fn.ret() != Ty.Prim.UNIT) bad("a function returning " + fn.ret().show() + " can end without a return");
    }

    /** Returns true when the block always returns. `slots` is the scope: slot to declared type. */
    private boolean block(List<Ir.Stmt> body, Map<Integer, Ty> scope, Set<Integer> narrowedIn, Ty ret, int firstLet) {
        Map<Integer, Ty> slots = new HashMap<>(scope);
        Set<Integer> narrowed = new HashSet<>(narrowedIn);      // slots proven non-null here, by a null check that dominates this point
        this.proven = narrowed;
        boolean ends = false;
        for (Ir.Stmt s : body) {
            if (ends) bad("a statement after a `return`");
            switch (s) {
                case Ir.Let l -> {
                    this.proven = narrowed;
                    Ty init = expr(l.init(), slots);
                    if (l.slot() < firstLet) bad("`let " + l.name() + "` uses slot " + l.slot() + ", which belongs to a parameter");
                    if (slots.containsKey(l.slot())) bad("`let " + l.name() + "` reuses the live slot " + l.slot());
                    if (l.ty() == Ty.Prim.UNIT || l.ty() == Ty.Prim.NULL || l.ty() == Ty.Prim.ERROR) bad("`let " + l.name() + "` has type " + l.ty().show());
                    if (!accepts(l.ty(), init)) bad("`let " + l.name() + "` of type " + l.ty().show() + " initialised with " + init.show());
                    slots.put(l.slot(), l.ty());
                }
                case Ir.Do d -> { this.proven = narrowed; expr(d.expr(), slots); }
                case Ir.Return r -> {
                    if (r.value() == null) { if (ret != Ty.Prim.UNIT) bad("`return` without a value in a function returning " + ret.show()); }
                    else {
                        this.proven = narrowed;
                        Ty t = expr(r.value(), slots);
                        if (ret == Ty.Prim.UNIT) bad("`return` with a value in a function returning Unit");
                        else if (!accepts(ret, t)) bad("returns " + t.show() + " from a function returning " + ret.show());
                    }
                    ends = true;
                }
                case Ir.If i -> {
                    this.proven = narrowed;
                    if (expr(i.cond(), slots) != Ty.Prim.BOOL) bad("the condition of an `if` is not Bool");
                    // `x == null` / `x != null` on a nullable local proves it non-null in one branch, and after the `if` when the other ends.
                    int nullTest = -1; boolean nonNullWhenTrue = false;
                    if (i.cond() instanceof Ir.Bin b0 && (b0.op().equals("==") || b0.op().equals("!=")) && b0.left() instanceof Ir.Local lc
                            && b0.right() instanceof Ir.Lit lit && lit.value() == null && slots.get(lc.slot()) instanceof Ty.Ref dr && dr.nullable()) {
                        nullTest = lc.slot(); nonNullWhenTrue = b0.op().equals("!=");
                    }
                    Set<Integer> thenSet = new HashSet<>(narrowed), elseSet = new HashSet<>(narrowed);
                    if (nullTest >= 0) (nonNullWhenTrue ? thenSet : elseSet).add(nullTest);
                    boolean a = block(i.then(), slots, thenSet, ret, firstLet), b = block(i.otherwise(), slots, elseSet, ret, firstLet);
                    this.proven = narrowed;
                    if (nullTest >= 0 && (nonNullWhenTrue ? b : a)) narrowed.add(nullTest);
                    ends |= !i.otherwise().isEmpty() && a && b;
                }
            }
        }
        return ends;
    }

    /** `to` accepts a value of type `from`: same shape, and a `?T` never flows into a `T`. */
    static boolean accepts(Ty to, Ty from) {
        if (to instanceof Ty.Ref t && from == Ty.Prim.NULL) return t.nullable();
        if (to instanceof Ty.Ref t && from instanceof Ty.Ref f) return (t.cls().equals(f.cls()) || t.cls().equals("java/lang/Object")) && (t.nullable() || !f.nullable());
        return to == from && to != Ty.Prim.ERROR;
    }

    private Ty expr(Ir.Expr e, Map<Integer, Ty> slots) {
        switch (e) {
            case Ir.Lit l -> {
                Ty want = l.value() == null ? Ty.Prim.NULL : l.value() instanceof Integer ? Ty.Prim.INT : l.value() instanceof Boolean ? Ty.Prim.BOOL : l.value() instanceof String ? Ty.STRING : null;
                if (want == null || !want.equals(l.ty())) bad("literal " + l.value() + " has type " + l.ty().show());
                return l.ty();
            }
            case Ir.Local l -> {
                Ty declared = slots.get(l.slot());
                if (declared == null) { bad("`" + l.name() + "` reads slot " + l.slot() + ", which is not in scope"); return l.ty(); }
                // A narrowing may make a `?T` into a `T`, never the reverse and never another class.
                if (!(declared.equals(l.ty()) || declared instanceof Ty.Ref d && l.ty() instanceof Ty.Ref t && d.cls().equals(t.cls()) && d.nullable() && !t.nullable()))
                    bad("`" + l.name() + "` is " + declared.show() + " in slot " + l.slot() + " but is read as " + l.ty().show());
                else if (declared instanceof Ty.Ref d && d.nullable() && l.ty() instanceof Ty.Ref t && !t.nullable() && !proven.contains(l.slot()))
                    bad("`" + l.name() + "` is read as " + l.ty().show() + " but nothing proves it is not null here");
                return l.ty();
            }
            case Ir.Print p -> {
                Ty t = expr(p.arg(), slots);
                if (!(t == Ty.Prim.INT || t == Ty.Prim.BOOL || t instanceof Ty.Ref r && r.cls().equals("java/lang/String"))) bad("print of " + t.show());
                return Ty.Prim.UNIT;
            }
            case Ir.Concat cc -> {
                if (cc.parts().isEmpty()) bad("an empty concatenation");
                for (Ir.Expr part : cc.parts()) {
                    Ty t = expr(part, slots);
                    if (!(t == Ty.Prim.INT || t == Ty.Prim.BOOL || t instanceof Ty.Ref r && r.cls().equals("java/lang/String"))) bad("a `{...}` part of type " + t.show());
                }
                return Ty.STRING;
            }
            case Ir.Bin b -> {
                Ty l = expr(b.left(), slots), r = expr(b.right(), slots);
                switch (b.op()) {
                    case "&&", "||" -> { if (l != Ty.Prim.BOOL || r != Ty.Prim.BOOL || b.ty() != Ty.Prim.BOOL) bad("`" + b.op() + "` is not Bool, Bool -> Bool"); }
                    case "+", "-", "*", "/", "%", "+%", "-%", "*%" -> { if (l != Ty.Prim.INT || r != Ty.Prim.INT || b.ty() != Ty.Prim.INT) bad("`" + b.op() + "` is not Int, Int -> Int"); }
                    case "<", ">", "<=", ">=" -> { if (l != Ty.Prim.INT || r != Ty.Prim.INT || b.ty() != Ty.Prim.BOOL) bad("`" + b.op() + "` is not Int, Int -> Bool"); }
                    case "==", "!=" -> {
                        boolean ok = l == r && l != Ty.Prim.UNIT || l instanceof Ty.Ref && r == Ty.Prim.NULL || l == Ty.Prim.NULL && r instanceof Ty.Ref || l instanceof Ty.Ref a && r instanceof Ty.Ref c && a.cls().equals(c.cls());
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
                    else if (!rr.cls().equals(c.owner())) bad("`" + c.name() + "` belongs to " + c.owner() + " but the receiver is " + rr.cls());
                }
                List<String> params = descriptorParams(c.desc());
                if (params.size() != c.args().size()) bad("`" + c.name() + "` takes " + params.size() + " arguments, the call has " + c.args().size());
                for (int k = 0; k < Math.min(params.size(), c.args().size()); k++) {
                    Ty a = expr(c.args().get(k), slots);
                    String p = params.get(k);
                    boolean ok = switch (p.charAt(0)) {
                        case 'I' -> a == Ty.Prim.INT;
                        case 'Z' -> a == Ty.Prim.BOOL;
                        case 'L' -> a == Ty.Prim.NULL || a instanceof Ty.Ref ar && (p.equals("Ljava/lang/Object;") || p.equals("L" + ar.cls() + ";"));
                        default -> false;
                    };
                    if (!ok) bad("argument " + k + " of `" + c.name() + "` is " + a.show() + " for " + p);
                }
                String r = c.desc().substring(c.desc().indexOf(')') + 1);
                boolean ok = switch (r.charAt(0)) { case 'I' -> c.ty() == Ty.Prim.INT; case 'Z' -> c.ty() == Ty.Prim.BOOL; case 'V' -> c.ty() == Ty.Prim.UNIT; case 'L' -> c.ty() instanceof Ty.Ref rt2 && r.equals("L" + rt2.cls() + ";"); default -> false; };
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
