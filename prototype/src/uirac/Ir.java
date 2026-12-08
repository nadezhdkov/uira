package uirac;

import java.util.*;

/** The typed IR: every expression has a type, names are resolved to slots and to exact Java members, nullness is explicit. */
public final class Ir {
    private Ir() {}

    public sealed interface Expr { Ty ty(); }
    public record Lit(Object value, Ty ty) implements Expr {}
    public record Local(String name, int slot, Ty ty) implements Expr {}
    /** `if c { a } else { b }` as a value: `ty` is the type both branches fit. */
    public record IfExpr(Expr cond, Expr then, Expr otherwise, Ty ty) implements Expr {}
    /** Stores `init` in `slot`, then is `body` (which may read it): the value of `match` on a `?T`, and `??`. */
    public record LetIn(String name, int slot, Ty slotTy, Expr init, Expr body) implements Expr { public Ty ty() { return body.ty(); } }
    /** `checkcast`: the value is a `to` (a generic element read back as its type). Nullness is kept from `to`. */
    public record Cast(Expr operand, Ty to) implements Expr { public Ty ty() { return to; } }
    /** `Int` to `Long` (`i2l`): the implicit widening of ADR 0005. */
    public record Widen(Expr operand) implements Expr { public Ty ty() { return Ty.Prim.LONG; } }
    /** A string with `{expr}` parts: every part is an Int, a Bool or a String (a null String prints `null`). Its type is String. */
    public record Concat(List<Expr> parts) implements Expr { public Ty ty() { return Ty.STRING; } }
    public record Bin(String op, Expr left, Expr right, Ty ty) implements Expr {}
    /**
     * A call. `kind` is static, virtual, interface or self. `checked` means a stub promised a non-null result: the emitted
     * code checks it (Boundary.nonNull) because Java does not enforce it.
     */
    public record Call(String kind, String owner, String name, String desc, Expr recv, List<Expr> args, Ty ty, boolean checked) implements Expr {}

    /**
     * Reads a field of `recv` (an instance of `owner` or a subclass). `checked` for a non-null reference field of a class that extends a Java class: that
     * class's constructor can call an override before this class's constructor has set the field, and the read must never give the null (ADR 0020).
     */
    public record GetField(Expr recv, String owner, String name, Ty ty, boolean checked) implements Expr {
        public GetField(Expr recv, String owner, String name, Ty ty) { this(recv, owner, name, ty, false); }
    }
    /**
     * Reads a public field of a Java class: `recv` is null for a static field. `owner` is the class the program names, `desc` the field's
     * descriptor. `checked` means a contract promised non-null: the emitted code checks it (Boundary.nonNull), as for a `checked` call.
     */
    public record JavaField(Expr recv, String owner, String name, String desc, Ty ty, boolean checked) implements Expr {}
    /** `arr.size()` of a Java array: `arr.length`. */
    public record ArrayLen(Expr arr) implements Expr { public Ty ty() { return Ty.Prim.INT; } }
    /**
     * Reads element `index` of a Java array (an out-of-range index is Java's `ArrayIndexOutOfBoundsException`, a panic). `ty` is what the JVM stores:
     * `Int`, `Long` or `Bool` for `int[]`, `long[]` and `boolean[]`, otherwise the component class (`Integer` for an `Integer[]`). A non-null reference is
     * always `checked` (`Boundary.nonNull`): Java can store null in any array, so a `T` read out of one is never trusted.
     */
    public record ArrayGet(Expr arr, Expr index, Ty ty, boolean checked) implements Expr {}
    /** `arr.set(index, value)` on a Java array; `value` is already boxed for an `Integer[]`. Its type is Unit, like a `void` call. */
    public record ArraySet(Expr arr, Expr index, Expr value) implements Expr { public Ty ty() { return Ty.Prim.UNIT; } }
    /** A new array holding `items` (the packed arguments of a Java varargs call); `ty` is the array type. */
    public record NewArray(Ty ty, List<Expr> items) implements Expr {}
    /** The single instance of a variant without components (`Shape.Empty`); `ty` is the enum type. */
    public record Instance(String cls, Ty ty) implements Expr {}
    /** One component of a variant read into a new variable `slot`: `accessor` is called on the variant. */
    public record Binding(int slot, String name, Ty ty, String accessor) {}
    /** An arm: `variantCls` null is the `_` arm. */
    public record MatchArm(String variantCls, List<Binding> bindings, Expr body) {}
    /** `match`: the scrutinee is kept in `slot`; the first arm that fits runs; no arm fitting is a Panic (cannot happen for a closed enum). */
    public record Match(Expr scrutinee, int slot, List<MatchArm> arms, Ty ty) implements Expr {}
    /**
     * `e?`: evaluates `operand` (a `Result`) into `slot`; on an `Err` the function returns that same object, otherwise the value is `okValue` (null for a `Unit`
     * result), an expression that reads the `Ok` payload out of `slot`. `ty` is the type of the value; `errCls` the error class of the function's own `Result` (Java may hand over an `Err` that breaks its type).
     */
    public record Propagate(Expr operand, int slot, Ty ty, Expr okValue, String errCls) implements Expr {}
    /** `try[E] body`: `body` (already boxed, or Unit) inside a handler for `exc`; the result is `Result.ok(value)`, or `Result.err(caught)`. `ty` is the Result type. */
    public record TryCatch(Expr body, String exc, Ty ty) implements Expr {}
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
    public record SetField(Expr recv, String owner, String name, Ty ty, Expr value) implements Stmt {}
    /** Writes a public, non-final field of a Java class: `recv` is null for a static field; `desc` is the field's descriptor, `ty` how Uira types it. */
    public record SetJavaField(Expr recv, String owner, String name, String desc, Ty ty, Expr value) implements Stmt {}

    /** `super(...)`: the superclass constructor, the first statement of every `<init>`. */
    public record SuperInit(String cls, String desc, List<Expr> args) implements Stmt {}
    public record Break() implements Stmt {}
    public record Continue() implements Stmt {}
    public record If(Expr cond, List<Stmt> then, List<Stmt> otherwise) implements Stmt {}
    public record Return(Expr value) implements Stmt {}
    public record Do(Expr expr) implements Stmt {}

    public record Param(String name, Ty ty) {}
    public record Fn(String vis, String name, List<Param> params, Ty ret, List<Stmt> body) {}
    /** A Uira record: becomes a real Java record class `pkg/Name` (ADR 0002). */
    public record RecordDef(String cls, List<Param> comps) {}
    /** An enum: a sealed abstract class `cls` and one final nested class per variant, named `cls$Variant` (ADR 0002). */
    public record EnumDef(String cls, List<VariantDef> variants) {}
    public record VariantDef(String name, String cls, List<Param> comps) {}
    /** A class: `ctors` are functions named `<init>` and `methods` are instance methods; slot 0 of each is `this`, its first parameter. */
    public record ClassDef(String cls, String superCls, boolean open, List<FieldDef> fields, List<Fn> ctors, List<Fn> methods, List<String> ifaces, boolean iface) {
        public ClassDef(String cls, String superCls, boolean open, List<FieldDef> fields, List<Fn> ctors, List<Fn> methods) { this(cls, superCls, open, fields, ctors, methods, List.of(), false); }
    }
    /** A private field; `pub` makes the compiler write a public getter (and a setter for a `var`). */
    /** `lateRead`: the generated getter of a non-null reference field checks the value (the class extends a Java class or is `Serializable`: ADR 0020). */
    public record FieldDef(String name, Ty ty, boolean pub, boolean mutable, boolean lateRead) {
        public FieldDef(String name, Ty ty, boolean pub, boolean mutable) { this(name, ty, pub, mutable, false); }
    }
    /** A constant in an annotation: `kind` is `I` (Int), `Z` (Bool), `s` (String), `e` (enum constant: `v` is its name, `enumDesc` the enum's descriptor) or `[` (`items`). */
    public record AnnotValue(char kind, Object v, String enumDesc, List<AnnotValue> items) {}
    public record AnnotElem(String name, AnnotValue value) {}
    /** An annotation to write: `desc` is the descriptor of its type; `visible` is RUNTIME retention (CLASS retention is written invisible, SOURCE is not written). */
    public record Annot(String desc, boolean visible, List<AnnotElem> elems) {}

    /**
     * What the declarations of a file carry, by identity: a `Fn`, `ClassDef`, `RecordDef`, `FieldDef` or `Param` and a slot. The slot is "" for
     * most; a record component has "component", "field", "accessor" and "ctor" (the places Java copies an annotation on a component to).
     */
    public static final class Annotations {
        private final java.util.IdentityHashMap<Object, Map<String, List<Annot>>> m = new java.util.IdentityHashMap<>();
        public void put(Object node, String slot, List<Annot> as) { if (!as.isEmpty()) m.computeIfAbsent(node, k -> new HashMap<>()).put(slot, as); }
        public List<Annot> get(Object node, String slot) { Map<String, List<Annot>> s = m.get(node); return s == null ? List.of() : s.getOrDefault(slot, List.of()); }
        public boolean isEmpty() { return m.isEmpty(); }
        public java.util.Collection<Map<String, List<Annot>>> all() { return m.values(); }
    }

    public record File(String pkg, String className, List<Fn> fns, List<RecordDef> records, List<EnumDef> enums, List<ClassDef> classes, Annotations notes) {
        public File(String pkg, String className, List<Fn> fns, List<RecordDef> records, List<EnumDef> enums, List<ClassDef> classes) { this(pkg, className, fns, records, enums, classes, new Annotations()); }
        public File(String pkg, String className, List<Fn> fns) { this(pkg, className, fns, List.of(), List.of(), List.of()); }
        public File(String pkg, String className, List<Fn> fns, List<RecordDef> records) { this(pkg, className, fns, records, List.of(), List.of()); }
        public File(String pkg, String className, List<Fn> fns, List<RecordDef> records, List<EnumDef> enums) { this(pkg, className, fns, records, enums, List.of()); }
    }

    // --- printing: the form `--ir` shows, and tests compare ----------------------------------------------------------

    public static String print(File f) {
        StringBuilder b = new StringBuilder("file " + f.pkg + "." + f.className + "\n");
        for (EnumDef e : f.enums) for (VariantDef v : e.variants) b.append("variant ").append(v.cls).append("(").append(String.join(", ", v.comps.stream().map(c -> c.name + ": " + c.ty.show()).toList())).append(")\n");
        for (ClassDef c : f.classes) {
            b.append(c.iface ? "interface " : c.open ? "open class " : "class ").append(c.cls).append(" : ").append(c.superCls).append(c.ifaces.isEmpty() ? "" : " implements " + String.join(", ", c.ifaces)).append("\n");
            for (FieldDef fd : c.fields) b.append("  ").append(fd.pub ? "pub " : "").append(fd.mutable ? "var " : "let ").append(fd.name).append(": ").append(fd.ty.show()).append("\n");
            for (Fn m : c.ctors) { b.append("  init(").append(String.join(", ", m.params.stream().map(x -> x.name + ": " + x.ty.show()).toList())).append(")\n"); stmts(b, m.body, 2); }
            for (Fn m : c.methods) { b.append("  fn ").append(m.name).append("(").append(String.join(", ", m.params.stream().map(x -> x.name + ": " + x.ty.show()).toList())).append(") -> ").append(m.ret.show()).append("\n"); stmts(b, m.body, 2); }
        }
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
                case SetJavaField f -> b.append(pad).append(f.recv == null ? f.owner : show(f.recv)).append(".").append(f.name).append(" = ").append(show(f.value)).append("  [java field]\n");
                case SetField f -> b.append(pad).append(show(f.recv)).append(".").append(f.name).append(" = ").append(show(f.value)).append("\n");
                case SuperInit si -> b.append(pad).append("super ").append(si.cls).append(si.desc).append(si.args.stream().map(x -> " " + show(x)).collect(java.util.stream.Collectors.joining())).append("\n");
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
            case Lit l -> l.value == null ? "null" : l.value instanceof String s ? "\"" + s + "\"" : l.value instanceof Long n ? n + "L" : String.valueOf(l.value);
            case Local l -> l.name + "#" + l.slot + ":" + l.ty.show();
            case Widen w -> "(widen " + show(w.operand) + ")";
            case IfExpr i -> "(if " + show(i.cond) + " " + show(i.then) + " " + show(i.otherwise) + " : " + i.ty.show() + ")";
            case LetIn l -> "(let " + l.name + "#" + l.slot + " = " + show(l.init) + " in " + show(l.body) + ")";
            case Cast k -> "(cast " + show(k.operand) + " : " + k.to.show() + ")";
            case GetField g -> "(field " + show(g.recv) + "." + g.name + " : " + g.ty.show() + ")";
            case JavaField f -> "(java-field " + (f.recv == null ? f.owner : show(f.recv)) + "." + f.name + ":" + f.desc + (f.checked ? " [checked non-null]" : "") + " : " + f.ty.show() + ")";
            case Instance n -> "(instance " + n.cls + ")";
            case ArrayLen a -> "(array-length " + show(a.arr) + ")";
            case ArraySet a -> "(array-set " + show(a.arr) + " " + show(a.index) + " " + show(a.value) + ")";
            case ArrayGet a -> "(array-get " + show(a.arr) + " " + show(a.index) + (a.checked ? " [checked non-null]" : "") + " : " + a.ty.show() + ")";
            case NewArray n -> "(new-array " + n.ty.show() + n.items.stream().map(x -> " " + show(x)).collect(java.util.stream.Collectors.joining()) + ")";
            case Match m -> {
                StringBuilder sb = new StringBuilder("(match#" + m.slot + " " + show(m.scrutinee) + " : " + m.ty.show());
                for (MatchArm a : m.arms) {
                    sb.append(" [").append(a.variantCls == null ? "_" : a.variantCls);
                    for (Binding b : a.bindings) sb.append(" ").append(b.name).append("#").append(b.slot).append("=").append(b.accessor).append(":").append(b.ty.show());
                    sb.append(" => ").append(show(a.body)).append("]");
                }
                yield sb.append(")").toString();
            }
            case Propagate p -> "(? " + show(p.operand) + " #" + p.slot + (p.okValue == null ? "" : " ok=" + show(p.okValue)) + " : " + p.ty.show() + ")";
            case TryCatch t -> "(try[" + t.exc + "] " + show(t.body) + " : " + t.ty.show() + ")";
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
