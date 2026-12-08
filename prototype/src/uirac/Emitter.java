package uirac;

import java.lang.classfile.*;
import java.lang.classfile.TypeAnnotation.*;
import java.lang.classfile.attribute.RuntimeVisibleTypeAnnotationsAttribute;
import java.lang.constant.*;
import java.lang.reflect.AccessFlag;
import java.util.*;

/** Writes the class file of ADR 0002: Java 21 (version 65), one static method per function, frames computed by the library. */
public final class Emitter {
    static final ClassDesc NULLABLE = ClassDesc.of("uira.rt.Nullable"), NONNULL = ClassDesc.of("uira.rt.NonNull"), BOUNDARY = ClassDesc.of("uira.rt.Boundary");
    static final ClassDesc OBJECT = ConstantDescs.CD_Object, STRING = ConstantDescs.CD_String, MATH = ClassDesc.of("java.lang.Math");

    private Emitter() {}

    public static byte[] emit(Ir.File f) {
        ClassDesc self = ClassDesc.ofInternalName(f.pkg().replace('.', '/') + "/" + f.className());
        return ClassFile.of().build(self, cb -> {
            cb.withVersion(65, 0);
            cb.withFlags(AccessFlag.PUBLIC, AccessFlag.FINAL, AccessFlag.SUPER);
            cb.withSuperclass(OBJECT);
            for (Ir.Fn fn : f.fns()) function(cb, self, f, fn);
        });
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
        MethodTypeDesc mt = MethodTypeDesc.of(desc(fn.ret()), ps);
        // `private` is file-local (a private method of the file class); everything else is public, module rules being the compiler's (ADR 0004).
        cb.withMethod(fn.name(), mt, (fn.vis().equals("private") ? ClassFile.ACC_PRIVATE : ClassFile.ACC_PUBLIC) | ClassFile.ACC_STATIC, mb -> {
            List<TypeAnnotation> marks = new ArrayList<>();
            if (fn.ret() instanceof Ty.Ref) marks.add(mark(fn.ret(), TargetInfo.ofMethodReturn()));
            for (int k = 0; k < fn.params().size(); k++) if (fn.params().get(k).ty() instanceof Ty.Ref) marks.add(mark(fn.params().get(k).ty(), TargetInfo.ofMethodFormalParameter(k)));
            if (!marks.isEmpty()) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(marks));
            mb.withCode(c -> {
                // Java can pass null to a `T` parameter: a public function checks before it uses it.
                for (int k = 0; k < fn.params().size(); k++) {
                    if (fn.params().get(k).ty() instanceof Ty.Ref r && !r.nullable()) {
                        c.aload(k).loadConstant(f.pkg() + "." + f.className() + "." + fn.name() + "(" + fn.params().get(k).name() + ")");
                        c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                    }
                }
                for (Ir.Stmt s : fn.body()) stmt(c, self, f, fn, s);
                if (fn.ret() == Ty.Prim.UNIT) c.return_();      // a function that returns a value was checked to end in `return`
            });
        });
    }

    private static void stmt(CodeBuilder c, ClassDesc self, Ir.File f, Ir.Fn fn, Ir.Stmt s) {
        switch (s) {
            case Ir.Let l -> { expr(c, self, l.init()); store(c, l.ty(), l.slot()); }
            case Ir.Do d -> { expr(c, self, d.expr()); if (d.expr().ty() != Ty.Prim.UNIT) c.pop(); }
            case Ir.Return r -> {
                if (r.value() == null) { c.return_(); return; }
                expr(c, self, r.value());
                if (r.value().ty() instanceof Ty.Ref || r.value().ty() == Ty.Prim.NULL) c.areturn(); else c.ireturn();
            }
            case Ir.If i -> {
                Label otherwise = c.newLabel(), end = c.newLabel();
                cond(c, self, i.cond(), otherwise);
                for (Ir.Stmt t : i.then()) stmt(c, self, f, fn, t);
                if (!i.otherwise().isEmpty()) {
                    if (!terminates(i.then())) c.goto_(end);
                    c.labelBinding(otherwise);
                    for (Ir.Stmt t : i.otherwise()) stmt(c, self, f, fn, t);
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
                    case "+", "-" -> {         // checked arithmetic (ADR 0005): overflow throws instead of wrapping
                        expr(c, self, b.left()); expr(c, self, b.right());
                        c.invokestatic(MATH, b.op().equals("+") ? "addExact" : "subtractExact", MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_int, ConstantDescs.CD_int));
                    }
                    default -> {               // a comparison used as a value: 1 or 0
                        Label no = c.newLabel(), end = c.newLabel();
                        cond(c, self, b, no);
                        c.iconst_1().goto_(end);
                        c.labelBinding(no);
                        c.iconst_0();
                        c.labelBinding(end);
                    }
                }
            }
            case Ir.Call call -> {
                if (call.recv() != null) expr(c, self, call.recv());
                for (Ir.Expr a : call.args()) expr(c, self, a);
                ClassDesc owner = ClassDesc.ofInternalName(call.owner());
                MethodTypeDesc mt = MethodTypeDesc.ofDescriptor(call.desc());
                switch (call.kind()) {
                    case "static" -> c.invokestatic(owner, call.name(), mt, false);
                    case "static-interface" -> c.invokestatic(owner, call.name(), mt, true);
                    case "self" -> c.invokestatic(self, call.name(), mt, false);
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
