package uirac;

import java.util.List;

/** The typed IR: every expression has a type, names are resolved to slots and to exact Java members, nullness is explicit. */
public final class Ir {
    private Ir() {}

    public sealed interface Expr { Ty ty(); }
    public record Lit(Object value, Ty ty) implements Expr {}
    public record Local(String name, int slot, Ty ty) implements Expr {}
    /** A string with `{expr}` parts: every part is an Int, a Bool or a String (a null String prints `null`). Its type is String. */
    public record Concat(List<Expr> parts) implements Expr { public Ty ty() { return Ty.STRING; } }
    public record Bin(String op, Expr left, Expr right, Ty ty) implements Expr {}
    /**
     * A call. `kind` is static, virtual, interface or self. `checked` means a stub promised a non-null result: the emitted
     * code checks it (Boundary.nonNull) because Java does not enforce it.
     */
    public record Call(String kind, String owner, String name, String desc, Expr recv, List<Expr> args, Ty ty, boolean checked) implements Expr {}

    /** `Point(1, 2)`: the canonical constructor of a record class. `desc` is the constructor descriptor. */
    public record New(String cls, String desc, List<Expr> args, Ty ty) implements Expr {}
    /** The built-in `print` / `println` (the one prelude of M1): writes an Int, a Bool, a String or an object to standard output. Its type is Unit. */
    public record Print(Expr arg, boolean newline) implements Expr { public Ty ty() { return Ty.Prim.UNIT; } }

    public sealed interface Stmt {}
    /** `init` is null for `var x: T` without a value: the slot exists, and may not be read before an Assign on every path. */
    public record Let(String name, int slot, Ty ty, Expr init) implements Stmt {}
    public record Assign(String name, int slot, Ty ty, Expr value) implements Stmt {}
    /** `step` runs after the body and on `continue` (the increment of a `for`). */
    public record While(Expr cond, List<Stmt> body, List<Stmt> step) implements Stmt {}
    public record Break() implements Stmt {}
    public record Continue() implements Stmt {}
    public record If(Expr cond, List<Stmt> then, List<Stmt> otherwise) implements Stmt {}
    public record Return(Expr value) implements Stmt {}
    public record Do(Expr expr) implements Stmt {}

    public record Param(String name, Ty ty) {}
    public record Fn(String vis, String name, List<Param> params, Ty ret, List<Stmt> body) {}
    /** A Uira record: becomes a real Java record class `pkg/Name` (ADR 0002). */
    public record RecordDef(String cls, List<Param> comps) {}
    public record File(String pkg, String className, List<Fn> fns, List<RecordDef> records) {
        public File(String pkg, String className, List<Fn> fns) { this(pkg, className, fns, List.of()); }
    }

    // --- printing: the form `--ir` shows, and tests compare ----------------------------------------------------------

    public static String print(File f) {
        StringBuilder b = new StringBuilder("file " + f.pkg + "." + f.className + "\n");
        for (RecordDef r : f.records) b.append("record ").append(r.cls).append("(").append(String.join(", ", r.comps.stream().map(c -> c.name + ": " + c.ty.show()).toList())).append(")\n");
        for (Fn fn : f.fns) {
            b.append(fn.vis.equals("private") ? "private fn " : "fn ").append(fn.name).append("(");
            for (int k = 0; k < fn.params.size(); k++) b.append(k > 0 ? ", " : "").append(fn.params.get(k).name).append(": ").append(fn.params.get(k).ty.show());
            b.append(") -> ").append(fn.ret.show()).append("\n");
            stmts(b, fn.body, 1);
        }
        return b.toString();
    }

    private static void stmts(StringBuilder b, List<Stmt> ss, int depth) {
        String pad = "  ".repeat(depth);
        for (Stmt s : ss) {
            switch (s) {
                case Let l -> b.append(pad).append("let ").append(l.name).append("#").append(l.slot).append(" : ").append(l.ty.show()).append(l.init == null ? "" : " = " + show(l.init)).append("\n");
                case Assign a -> b.append(pad).append(a.name).append("#").append(a.slot).append(" = ").append(show(a.value)).append("\n");
                case Break x -> b.append(pad).append("break\n");
                case Continue x -> b.append(pad).append("continue\n");
                case While w -> {
                    b.append(pad).append("while ").append(show(w.cond)).append("\n");
                    stmts(b, w.body, depth + 1);
                    if (!w.step.isEmpty()) { b.append(pad).append("step\n"); stmts(b, w.step, depth + 1); }
                }
                case Return r -> b.append(pad).append("return").append(r.value == null ? "" : " " + show(r.value)).append("\n");
                case Do d -> b.append(pad).append(show(d.expr)).append("\n");
                case If i -> {
                    b.append(pad).append("if ").append(show(i.cond)).append("\n");
                    stmts(b, i.then, depth + 1);
                    if (!i.otherwise.isEmpty()) { b.append(pad).append("else\n"); stmts(b, i.otherwise, depth + 1); }
                }
            }
        }
    }

    public static String show(Expr e) {
        return switch (e) {
            case Lit l -> l.value == null ? "null" : l.value instanceof String s ? "\"" + s + "\"" : String.valueOf(l.value);
            case Local l -> l.name + "#" + l.slot + ":" + l.ty.show();
            case New n -> "(new " + n.cls + n.desc + n.args.stream().map(x -> " " + show(x)).collect(java.util.stream.Collectors.joining()) + ")";
            case Print p -> "(" + (p.newline ? "println" : "print") + " " + show(p.arg) + ")";
            case Concat c -> "(concat" + c.parts.stream().map(x -> " " + show(x)).collect(java.util.stream.Collectors.joining()) + ")";
            case Bin b -> "(" + b.op + " " + show(b.left) + " " + show(b.right) + ")";
            case Call c -> {
                StringBuilder s = new StringBuilder("(" + c.kind + " " + c.owner + "." + c.name + c.desc + (c.checked ? " [checked non-null]" : "") + " : " + c.ty.show());
                if (c.recv != null) s.append(" recv=").append(show(c.recv));
                for (Expr a : c.args) s.append(" ").append(show(a));
                yield s.append(")").toString();
            }
        };
    }
}
