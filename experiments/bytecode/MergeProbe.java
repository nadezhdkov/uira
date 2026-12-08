import java.lang.classfile.*;
import java.lang.constant.*;
import org.objectweb.asm.*;
import static org.objectweb.asm.Opcodes.*;

/**
 * The hazard of frame computation for a compiler: a branch that merges two classes of the program being compiled
 * (`if (c) new Circle() else new Square()` typed as Shape). Neither class is on the compiler's classpath.
 */
public final class MergeProbe {
    public static void main(String[] a) {
        // ASM: COMPUTE_FRAMES asks getCommonSuperClass, which loads the classes by name.
        try {
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
            cw.visit(V21, ACC_PUBLIC | ACC_SUPER, "probe/M", null, "java/lang/Object", null);
            MethodVisitor m = cw.visitMethod(ACC_PUBLIC | ACC_STATIC, "pick", "(Z)Lprobe/Shape;", null, null);
            m.visitCode();
            org.objectweb.asm.Label other = new org.objectweb.asm.Label(), end = new org.objectweb.asm.Label();
            m.visitVarInsn(ILOAD, 0);
            m.visitJumpInsn(IFEQ, other);
            m.visitTypeInsn(NEW, "probe/Circle"); m.visitInsn(DUP); m.visitMethodInsn(INVOKESPECIAL, "probe/Circle", "<init>", "()V", false);
            m.visitJumpInsn(GOTO, end);
            m.visitLabel(other);
            m.visitTypeInsn(NEW, "probe/Square"); m.visitInsn(DUP); m.visitMethodInsn(INVOKESPECIAL, "probe/Square", "<init>", "()V", false);
            m.visitLabel(end);
            m.visitInsn(ARETURN);
            m.visitMaxs(0, 0); m.visitEnd(); cw.visitEnd();
            cw.toByteArray();
            System.out.println("ASM default: ok");
        } catch (Throwable t) { System.out.println("ASM default: " + t.getClass().getSimpleName() + ": " + t.getMessage()); }

        // CFA: frames come from a ClassHierarchyResolver; by default it knows the JDK only.
        for (boolean custom : new boolean[] {false, true}) {
            try {
                ClassDesc shape = ClassDesc.of("probe.Shape"), circle = ClassDesc.of("probe.Circle"), square = ClassDesc.of("probe.Square");
                ClassFile cf = ClassFile.of(custom
                        ? ClassFile.ClassHierarchyResolverOption.of(ClassHierarchyResolver.defaultResolver().orElse(
                                ClassHierarchyResolver.of(java.util.List.of(circle, square), java.util.Map.of(circle, shape, square, shape))))
                        : ClassFile.ClassHierarchyResolverOption.of(ClassHierarchyResolver.defaultResolver()));
                cf.build(ClassDesc.of("probe.M"), cb -> cb.withMethodBody("pick", MethodTypeDesc.of(shape, ConstantDescs.CD_boolean), ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, c -> {
                    java.lang.classfile.Label other = c.newLabel(), end = c.newLabel();
                    c.iload(0).ifeq(other);
                    c.new_(circle).dup().invokespecial(circle, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void)).goto_(end);
                    c.labelBinding(other);
                    c.new_(square).dup().invokespecial(square, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
                    c.labelBinding(end);
                    c.areturn();
                }));
                System.out.println("CFA " + (custom ? "with a resolver for our classes" : "default") + ": ok");
            } catch (Throwable t) { System.out.println("CFA " + (custom ? "with a resolver for our classes" : "default") + ": " + t.getClass().getSimpleName() + ": " + t.getMessage()); }
        }
    }
}
