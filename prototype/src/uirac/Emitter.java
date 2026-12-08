package uirac;

import java.lang.classfile.*;
import java.lang.classfile.TypeAnnotation.*;
import java.lang.classfile.attribute.RecordAttribute;
import java.lang.classfile.attribute.RecordComponentInfo;
import java.lang.classfile.attribute.RuntimeVisibleTypeAnnotationsAttribute;
import java.lang.constant.*;
import java.lang.reflect.AccessFlag;
import java.util.*;

/** Writes the class file of ADR 0002: Java 21 (version 65), one static method per function, frames computed by the library. */
public final class Emitter {
    static final ClassDesc NULLABLE = ClassDesc.of("uira.rt.Nullable"), NONNULL = ClassDesc.of("uira.rt.NonNull"), BOUNDARY = ClassDesc.of("uira.rt.Boundary");
    static final ClassDesc OBJECT = ConstantDescs.CD_Object, STRING = ConstantDescs.CD_String, INTS = ClassDesc.of("uira.rt.Ints"), PANIC = ClassDesc.of("uira.rt.Panic");
    static final ClassDesc SYSTEM = ClassDesc.of("java.lang.System"), PRINT_STREAM = ClassDesc.of("java.io.PrintStream");

    private Emitter() {}

    /** Every class of a file: its file class and one class per record, by internal name. */
    public static Map<String, byte[]> emitAll(Ir.File f) {
        Map<String, byte[]> out = new LinkedHashMap<>();
        out.put((f.pkg().isEmpty() ? "" : f.pkg().replace('.', '/') + "/") + f.className(), emit(f));
        for (Ir.RecordDef r : f.records()) out.put(r.cls(), emitRecord(r));
        return out;
    }

    /**
     * A record is a real Java record (ADR 0002): `final`, extends `java.lang.Record`, a `Record` attribute, private final fields, public accessors,
     * the canonical constructor (which stops a Java caller from passing null to a non-null component), and `toString`/`equals`/`hashCode`
     * from `ObjectMethods`, so `Point[x=1, y=2]` is what Java prints too. The nullness markers are copied to the component, the field,
     * the accessor's return and the constructor's parameter (the compiler writes them itself: javac's propagation does not apply).
     */
    private static byte[] emitRecord(Ir.RecordDef r) {
        ClassDesc self = ClassDesc.ofInternalName(r.cls());
        ClassDesc objectMethods = ClassDesc.of("java.lang.runtime.ObjectMethods");
        DirectMethodHandleDesc bootstrap = MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, objectMethods, "bootstrap",
                MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_MethodHandles_Lookup, ConstantDescs.CD_String, ClassDesc.of("java.lang.invoke.TypeDescriptor"),
                        ConstantDescs.CD_Class, ConstantDescs.CD_String, ConstantDescs.CD_MethodHandle.arrayType()));
        List<ConstantDesc> bsmArgs = new ArrayList<>();
        bsmArgs.add(self);
        bsmArgs.add(String.join(";", r.comps().stream().map(Ir.Param::name).toList()));
        for (Ir.Param p : r.comps()) bsmArgs.add(MethodHandleDesc.ofField(DirectMethodHandleDesc.Kind.GETTER, self, p.name(), desc(p.ty())));
        return ClassFile.of().build(self, cb -> {
            cb.withVersion(65, 0);
            cb.withFlags(AccessFlag.PUBLIC, AccessFlag.FINAL, AccessFlag.SUPER);
            cb.withSuperclass(ClassDesc.of("java.lang.Record"));
            List<RecordComponentInfo> infos = new ArrayList<>();
            ClassDesc[] ps = r.comps().stream().map(p -> desc(p.ty())).toArray(ClassDesc[]::new);
            for (Ir.Param p : r.comps()) {
                cb.withField(p.name(), desc(p.ty()), fb -> {
                    fb.withFlags(AccessFlag.PRIVATE, AccessFlag.FINAL);
                    if (p.ty() instanceof Ty.Ref) fb.with(RuntimeVisibleTypeAnnotationsAttribute.of(mark(p.ty(), TargetInfo.ofField())));
                });
                infos.add(p.ty() instanceof Ty.Ref ? RecordComponentInfo.of(p.name(), desc(p.ty()), RuntimeVisibleTypeAnnotationsAttribute.of(mark(p.ty(), TargetInfo.ofField())))
                                                   : RecordComponentInfo.of(p.name(), desc(p.ty())));
            }
            cb.withMethod("<init>", MethodTypeDesc.of(ConstantDescs.CD_void, ps), ClassFile.ACC_PUBLIC, mb -> {
                List<TypeAnnotation> marks = new ArrayList<>();
                for (int k = 0; k < r.comps().size(); k++) if (r.comps().get(k).ty() instanceof Ty.Ref) marks.add(mark(r.comps().get(k).ty(), TargetInfo.ofMethodFormalParameter(k)));
                if (!marks.isEmpty()) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(marks));
                mb.withCode(c -> {
                    c.aload(0).invokespecial(ClassDesc.of("java.lang.Record"), "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
                    for (int k = 0; k < r.comps().size(); k++) {
                        Ir.Param p = r.comps().get(k);
                        if (p.ty() instanceof Ty.Ref rr && !rr.nullable()) {      // Java can pass null: stop it here
                            c.aload(k + 1).loadConstant(r.cls().replace('/', '.') + "(" + p.name() + ")");
                            c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                        }
                        c.aload(0);
                        if (p.ty() instanceof Ty.Ref) c.aload(k + 1); else c.iload(k + 1);
                        c.putfield(self, p.name(), desc(p.ty()));
                    }
                    c.return_();
                });
            });
            for (Ir.Param p : r.comps()) {
                cb.withMethod(p.name(), MethodTypeDesc.of(desc(p.ty())), ClassFile.ACC_PUBLIC, mb -> {
                    if (p.ty() instanceof Ty.Ref) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(mark(p.ty(), TargetInfo.ofMethodReturn())));
                    mb.withCode(c -> {
                        c.aload(0).getfield(self, p.name(), desc(p.ty()));
                        if (p.ty() instanceof Ty.Ref) c.areturn(); else c.ireturn();
                    });
                });
            }
            cb.withMethodBody("toString", MethodTypeDesc.of(ConstantDescs.CD_String), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL,
                    c -> c.aload(0).invokedynamic(DynamicCallSiteDesc.of(bootstrap, "toString", MethodTypeDesc.of(ConstantDescs.CD_String, self), bsmArgs.toArray(new ConstantDesc[0]))).areturn());
            cb.withMethodBody("hashCode", MethodTypeDesc.of(ConstantDescs.CD_int), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL,
                    c -> c.aload(0).invokedynamic(DynamicCallSiteDesc.of(bootstrap, "hashCode", MethodTypeDesc.of(ConstantDescs.CD_int, self), bsmArgs.toArray(new ConstantDesc[0]))).ireturn());
            cb.withMethodBody("equals", MethodTypeDesc.of(ConstantDescs.CD_boolean, OBJECT), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL,
                    c -> c.aload(0).aload(1).invokedynamic(DynamicCallSiteDesc.of(bootstrap, "equals", MethodTypeDesc.of(ConstantDescs.CD_boolean, self, OBJECT), bsmArgs.toArray(new ConstantDesc[0]))).ireturn());
            cb.with(RecordAttribute.of(infos));
        });
    }

    public static byte[] emit(Ir.File f) {
        ClassDesc self = ClassDesc.ofInternalName(f.pkg().replace('.', '/') + "/" + f.className());
        return ClassFile.of().build(self, cb -> {
            cb.withVersion(65, 0);
            cb.withFlags(AccessFlag.PUBLIC, AccessFlag.FINAL, AccessFlag.SUPER);
            cb.withSuperclass(OBJECT);
            for (Ir.Fn fn : f.fns()) function(cb, self, f, fn);
        });
    }

    /** The overload of `print` / `StringBuilder.append` for a value: Int, Bool, String, or Object (its `toString`). */
    private static ClassDesc printed(Ty t) {
        return t == Ty.Prim.INT ? ConstantDescs.CD_int : t == Ty.Prim.BOOL ? ConstantDescs.CD_boolean : t.equals(Ty.STRING.withNullable(false)) || t instanceof Ty.Ref r && r.cls().equals("java/lang/String") ? STRING : OBJECT;
    }

    private static ClassDesc desc(Ty t) {
        return switch (t) {
            case Ty.Prim p -> switch (p) { case INT -> ConstantDescs.CD_int; case BOOL -> ConstantDescs.CD_boolean; default -> ConstantDescs.CD_void; };
            case Ty.Ref r -> ClassDesc.ofInternalName(r.cls());
        };
    }

    private static TypeAnnotation mark(Ty t, TargetInfo target) {
        return TypeAnnotation.of(target, List.of(), Annotation.of(((Ty.Ref) t).nullable() ? NULLABLE : NONNULL));
    }

    private static void function(ClassBuilder cb, ClassDesc self, Ir.File f, Ir.Fn fn) {
        ClassDesc[] ps = fn.params().stream().map(p -> desc(p.ty())).toArray(ClassDesc[]::new);
        // `fn main()` is `public static void main(String[] args)` (ADR 0002); whatever escapes it is a panic, reported and exit code 1.
        boolean isMain = fn.name().equals("main") && fn.params().isEmpty() && fn.ret() == Ty.Prim.UNIT;
        MethodTypeDesc mt = isMain ? MethodTypeDesc.of(ConstantDescs.CD_void, STRING.arrayType()) : MethodTypeDesc.of(desc(fn.ret()), ps);
        // `private` is file-local (a private method of the file class); everything else is public, module rules being the compiler's (ADR 0004).
        cb.withMethod(fn.name(), mt, (fn.vis().equals("private") ? ClassFile.ACC_PRIVATE : ClassFile.ACC_PUBLIC) | ClassFile.ACC_STATIC, mb -> {
            List<TypeAnnotation> marks = new ArrayList<>();
            if (fn.ret() instanceof Ty.Ref) marks.add(mark(fn.ret(), TargetInfo.ofMethodReturn()));
            for (int k = 0; k < fn.params().size(); k++) if (fn.params().get(k).ty() instanceof Ty.Ref) marks.add(mark(fn.params().get(k).ty(), TargetInfo.ofMethodFormalParameter(k)));
            if (!marks.isEmpty()) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(marks));
            mb.withCode(c -> {
                Deque<Label[]> loops = new ArrayDeque<>();      // {continue target, break target} of each enclosing loop
                // Java can pass null to a `T` parameter: a public function checks before it uses it.
                for (int k = 0; k < fn.params().size(); k++) {
                    if (fn.params().get(k).ty() instanceof Ty.Ref r && !r.nullable()) {
                        c.aload(k).loadConstant(f.pkg() + "." + f.className() + "." + fn.name() + "(" + fn.params().get(k).name() + ")");
                        c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                    }
                }
                if (isMain && fn.body().isEmpty()) { c.return_(); return; }       // the library refuses an empty try block
                if (isMain) {
                    c.trying(t -> { t.nop(); for (Ir.Stmt s : fn.body()) stmt(t, self, f, fn, s, loops); },   // nop: a body of only `var x: T` emits nothing, and the library refuses an empty try block
                            h -> h.catchingAll(k -> k.invokestatic(PANIC, "exit", MethodTypeDesc.of(ConstantDescs.CD_void, ClassDesc.of("java.lang.Throwable"))).return_()));
                    c.return_();
                    return;
                }
                for (Ir.Stmt s : fn.body()) stmt(c, self, f, fn, s, loops);
                if (fn.ret() == Ty.Prim.UNIT) c.return_();      // a function that returns a value was checked to end in `return`
            });
        });
    }

    private static void stmt(CodeBuilder c, ClassDesc self, Ir.File f, Ir.Fn fn, Ir.Stmt s, Deque<Label[]> loops) {
        switch (s) {
            case Ir.Let l -> { if (l.init() != null) { expr(c, self, l.init()); store(c, l.ty(), l.slot()); } }
            case Ir.Assign a -> { expr(c, self, a.value()); store(c, a.ty(), a.slot()); }
            case Ir.Break b -> c.goto_(loops.peek()[1]);
            case Ir.Continue k -> c.goto_(loops.peek()[0]);
            case Ir.While w -> {
                Label top = c.newLabel(), cont = c.newLabel(), end = c.newLabel();
                c.labelBinding(top);
                boolean forever = w.cond() instanceof Ir.Lit l && Boolean.TRUE.equals(l.value());
                if (!forever) cond(c, self, w.cond(), end);
                loops.push(new Label[] { cont, end });
                for (Ir.Stmt t : w.body()) stmt(c, self, f, fn, t, loops);
                loops.pop();
                c.labelBinding(cont);
                for (Ir.Stmt t : w.step()) stmt(c, self, f, fn, t, loops);
                c.goto_(top);
                c.labelBinding(end);
            }
            case Ir.Do d -> { expr(c, self, d.expr()); if (d.expr().ty() != Ty.Prim.UNIT) c.pop(); }
            case Ir.Return r -> {
                if (r.value() == null) { c.return_(); return; }
                expr(c, self, r.value());
                if (r.value().ty() instanceof Ty.Ref || r.value().ty() == Ty.Prim.NULL) c.areturn(); else c.ireturn();
            }
            case Ir.If i -> {
                Label otherwise = c.newLabel(), end = c.newLabel();
                cond(c, self, i.cond(), otherwise);
                for (Ir.Stmt t : i.then()) stmt(c, self, f, fn, t, loops);
                if (!i.otherwise().isEmpty()) {
                    if (!terminates(i.then())) c.goto_(end);
                    c.labelBinding(otherwise);
                    for (Ir.Stmt t : i.otherwise()) stmt(c, self, f, fn, t, loops);
                    c.labelBinding(end);
                } else c.labelBinding(otherwise);
            }
        }
    }

    /** True when control cannot reach the end of the block: it ends in `return`, or in an `if` whose two branches both terminate. */
    private static boolean terminates(List<Ir.Stmt> ss) {
        if (ss.isEmpty()) return false;
        return switch (ss.get(ss.size() - 1)) {
            case Ir.Return r -> true;
            case Ir.Break b -> true;
            case Ir.Continue k -> true;
            case Ir.If i -> !i.otherwise().isEmpty() && terminates(i.then()) && terminates(i.otherwise());
            default -> false;
        };
    }

    private static void store(CodeBuilder c, Ty t, int slot) { if (t instanceof Ty.Ref) c.astore(slot); else c.istore(slot); }

    private static void expr(CodeBuilder c, ClassDesc self, Ir.Expr e) {
        switch (e) {
            case Ir.Lit l -> {
                if (l.value() == null) c.aconst_null();
                else if (l.value() instanceof Boolean b) { if (b) c.iconst_1(); else c.iconst_0(); }
                else c.loadConstant((ConstantDesc) l.value());
            }
            case Ir.Local l -> { if (l.ty() instanceof Ty.Ref) c.aload(l.slot()); else c.iload(l.slot()); }
            case Ir.Bin b -> {
                switch (b.op()) {
                    case "+", "-", "*", "/", "%" -> {         // checked arithmetic (ADR 0005): overflow and division by zero panic
                        expr(c, self, b.left()); expr(c, self, b.right());
                        String fn = switch (b.op()) { case "+" -> "add"; case "-" -> "sub"; case "*" -> "mul"; case "/" -> "div"; default -> "rem"; };
                        c.invokestatic(INTS, fn, MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_int, ConstantDescs.CD_int));
                    }
                    case "+%", "-%", "*%" -> {                // the explicit wrapping operators
                        expr(c, self, b.left()); expr(c, self, b.right());
                        switch (b.op()) { case "+%" -> c.iadd(); case "-%" -> c.isub(); default -> c.imul(); }
                    }
                    default -> {               // a comparison or `&&`/`||` used as a value: 1 or 0
                        Label no = c.newLabel(), end = c.newLabel();
                        cond(c, self, b, no);
                        c.iconst_1().goto_(end);
                        c.labelBinding(no);
                        c.iconst_0();
                        c.labelBinding(end);
                    }
                }
            }
            case Ir.Concat cc -> {
                ClassDesc sb = ClassDesc.of("java.lang.StringBuilder");
                c.new_(sb).dup().invokespecial(sb, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
                for (Ir.Expr part : cc.parts()) {
                    expr(c, self, part);
                    ClassDesc a = printed(part.ty());
                    c.invokevirtual(sb, "append", MethodTypeDesc.of(sb, a));
                }
                c.invokevirtual(sb, "toString", MethodTypeDesc.of(STRING));
            }
            case Ir.New n -> {
                ClassDesc cd = ClassDesc.ofInternalName(n.cls());
                c.new_(cd).dup();
                for (Ir.Expr a : n.args()) expr(c, self, a);
                c.invokespecial(cd, "<init>", MethodTypeDesc.ofDescriptor(n.desc()));
            }
            case Ir.Print p -> {
                c.getstatic(SYSTEM, "out", PRINT_STREAM);
                expr(c, self, p.arg());
                ClassDesc arg = printed(p.arg().ty());
                c.invokevirtual(PRINT_STREAM, p.newline() ? "println" : "print", MethodTypeDesc.of(ConstantDescs.CD_void, arg));
            }
            case Ir.Call call -> {
                if (call.recv() != null) expr(c, self, call.recv());
                for (Ir.Expr a : call.args()) expr(c, self, a);
                ClassDesc owner = ClassDesc.ofInternalName(call.owner());
                MethodTypeDesc mt = MethodTypeDesc.ofDescriptor(call.desc());
                switch (call.kind()) {
                    case "static" -> c.invokestatic(owner, call.name(), mt, false);
                    case "static-interface" -> c.invokestatic(owner, call.name(), mt, true);
                    case "interface" -> c.invokeinterface(owner, call.name(), mt);
                    default -> c.invokevirtual(owner, call.name(), mt);
                }
                if (call.checked()) {          // a stub promised non-null; Java does not enforce it
                    c.dup().loadConstant(call.owner().replace('/', '.') + "." + call.name());
                    c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                }
            }
        }
    }

    /** Evaluates a Bool and jumps to `ifFalse` when it is false; falls through when true. */
    private static void cond(CodeBuilder c, ClassDesc self, Ir.Expr e, Label ifFalse) {
        if (e instanceof Ir.Bin b && b.op().equals("&&")) { cond(c, self, b.left(), ifFalse); cond(c, self, b.right(), ifFalse); return; }
        if (e instanceof Ir.Bin b && b.op().equals("||")) {
            Label right = c.newLabel(), done = c.newLabel();
            cond(c, self, b.left(), right);
            c.goto_(done);
            c.labelBinding(right);
            cond(c, self, b.right(), ifFalse);
            c.labelBinding(done);
            return;
        }
        if (e instanceof Ir.Bin b && List.of("<", ">", "<=", ">=", "==", "!=").contains(b.op())) {
            boolean nullOnRight = b.right() instanceof Ir.Lit l && l.value() == null && l.ty() == Ty.Prim.NULL;
            boolean nullOnLeft = b.left() instanceof Ir.Lit l && l.value() == null && l.ty() == Ty.Prim.NULL;
            if (nullOnRight || nullOnLeft) {          // `x == null` and `null == x` are the same test
                expr(c, self, nullOnRight ? b.left() : b.right());
                if (b.op().equals("==")) c.ifnonnull(ifFalse); else c.ifnull(ifFalse);
                return;
            }
            expr(c, self, b.left()); expr(c, self, b.right());
            boolean refs = b.left().ty() instanceof Ty.Ref || b.left().ty() == Ty.Prim.NULL;
            switch (b.op()) {
                case "<" -> c.if_icmpge(ifFalse);
                case ">" -> c.if_icmple(ifFalse);
                case "<=" -> c.if_icmpgt(ifFalse);
                case ">=" -> c.if_icmplt(ifFalse);
                case "==" -> { if (refs) c.if_acmpne(ifFalse); else c.if_icmpne(ifFalse); }
                default -> { if (refs) c.if_acmpeq(ifFalse); else c.if_icmpeq(ifFalse); }
            }
            return;
        }
        expr(c, self, e);
        c.ifeq(ifFalse);
    }
}
