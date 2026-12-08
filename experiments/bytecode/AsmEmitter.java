import org.objectweb.asm.*;
import java.nio.file.*;
import static org.objectweb.asm.Opcodes.*;

/** Emits the probe classes with ASM. Frames are computed by ASM (COMPUTE_FRAMES). */
public final class AsmEmitter {
    static final String NULLABLE = "Luira/rt/Nullable;", NONNULL = "Luira/rt/NonNull;", RUNE = "Luira/rt/Rune;";

    public static void main(String[] a) throws Exception {
        Path out = Path.of(a[0]);
        Files.createDirectories(out.resolve("probe"));
        Files.write(out.resolve("probe/Probe.class"), probe());
        Files.write(out.resolve("probe/Pair.class"), pair());
        Files.write(out.resolve("probe/Shape.class"), shape());
        Files.write(out.resolve("probe/Circle.class"), circle());
    }

    static byte[] probe() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(V21, ACC_PUBLIC | ACC_FINAL | ACC_SUPER, "probe/Probe", null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(ACC_PUBLIC | ACC_STATIC, "find", "(Ljava/util/List;I)Ljava/lang/String;",
                "(Ljava/util/List<Ljava/lang/Integer;>;I)Ljava/lang/String;", null);
        m.visitTypeAnnotation(TypeReference.newTypeReference(TypeReference.METHOD_RETURN).getValue(), null, NULLABLE, true).visitEnd();
        m.visitTypeAnnotation(TypeReference.newFormalParameterReference(0).getValue(), null, NONNULL, true).visitEnd();
        m.visitTypeAnnotation(TypeReference.newFormalParameterReference(0).getValue(), TypePath.fromString("0;"), RUNE, true).visitEnd();
        m.visitCode();
        Label none = new Label();
        m.visitVarInsn(ILOAD, 1);
        m.visitJumpInsn(IFLT, none);
        m.visitVarInsn(ILOAD, 1);
        m.visitVarInsn(ALOAD, 0);
        m.visitMethodInsn(INVOKEINTERFACE, "java/util/List", "size", "()I", true);
        m.visitJumpInsn(IF_ICMPGE, none);
        m.visitVarInsn(ALOAD, 0);
        m.visitVarInsn(ILOAD, 1);
        m.visitMethodInsn(INVOKEINTERFACE, "java/util/List", "get", "(I)Ljava/lang/Object;", true);
        m.visitTypeInsn(CHECKCAST, "java/lang/Integer");
        m.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Integer", "intValue", "()I", false);
        m.visitMethodInsn(INVOKESTATIC, "java/lang/Character", "toChars", "(I)[C", false);
        m.visitMethodInsn(INVOKESTATIC, "java/lang/String", "valueOf", "([C)Ljava/lang/String;", false);
        m.visitInsn(ARETURN);
        m.visitLabel(none);
        m.visitInsn(ACONST_NULL);
        m.visitInsn(ARETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** `record Pair(int a, @Nullable String b)`: Record attribute, fields, accessors, canonical constructor. */
    static byte[] pair() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(V21, ACC_PUBLIC | ACC_FINAL | ACC_SUPER, "probe/Pair", null, "java/lang/Record", null);
        RecordComponentVisitor ra = cw.visitRecordComponent("a", "I", null);
        ra.visitEnd();
        RecordComponentVisitor rb = cw.visitRecordComponent("b", "Ljava/lang/String;", null);
        rb.visitTypeAnnotation(TypeReference.newTypeReference(TypeReference.FIELD).getValue(), null, NULLABLE, true).visitEnd();
        rb.visitEnd();
        cw.visitField(ACC_PRIVATE | ACC_FINAL, "a", "I", null, null).visitEnd();
        FieldVisitor fb = cw.visitField(ACC_PRIVATE | ACC_FINAL, "b", "Ljava/lang/String;", null, null);
        fb.visitTypeAnnotation(TypeReference.newTypeReference(TypeReference.FIELD).getValue(), null, NULLABLE, true).visitEnd();
        fb.visitEnd();
        MethodVisitor c = cw.visitMethod(ACC_PUBLIC, "<init>", "(ILjava/lang/String;)V", null, null);
        c.visitCode();
        c.visitVarInsn(ALOAD, 0);
        c.visitMethodInsn(INVOKESPECIAL, "java/lang/Record", "<init>", "()V", false);
        c.visitVarInsn(ALOAD, 0); c.visitVarInsn(ILOAD, 1); c.visitFieldInsn(PUTFIELD, "probe/Pair", "a", "I");
        c.visitVarInsn(ALOAD, 0); c.visitVarInsn(ALOAD, 2); c.visitFieldInsn(PUTFIELD, "probe/Pair", "b", "Ljava/lang/String;");
        c.visitInsn(RETURN);
        c.visitMaxs(0, 0); c.visitEnd();
        MethodVisitor ga = cw.visitMethod(ACC_PUBLIC, "a", "()I", null, null);
        ga.visitCode(); ga.visitVarInsn(ALOAD, 0); ga.visitFieldInsn(GETFIELD, "probe/Pair", "a", "I"); ga.visitInsn(IRETURN); ga.visitMaxs(0, 0); ga.visitEnd();
        MethodVisitor gb = cw.visitMethod(ACC_PUBLIC, "b", "()Ljava/lang/String;", null, null);
        gb.visitTypeAnnotation(TypeReference.newTypeReference(TypeReference.METHOD_RETURN).getValue(), null, NULLABLE, true).visitEnd();
        gb.visitCode(); gb.visitVarInsn(ALOAD, 0); gb.visitFieldInsn(GETFIELD, "probe/Pair", "b", "Ljava/lang/String;"); gb.visitInsn(ARETURN); gb.visitMaxs(0, 0); gb.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** `sealed abstract class Shape permits Circle`. */
    static byte[] shape() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(V21, ACC_PUBLIC | ACC_ABSTRACT | ACC_SUPER, "probe/Shape", null, "java/lang/Object", null);
        cw.visitPermittedSubclass("probe/Circle");
        MethodVisitor c = cw.visitMethod(0, "<init>", "()V", null, null);
        c.visitCode(); c.visitVarInsn(ALOAD, 0); c.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false); c.visitInsn(RETURN); c.visitMaxs(0, 0); c.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    static byte[] circle() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(V21, ACC_PUBLIC | ACC_FINAL | ACC_SUPER, "probe/Circle", null, "probe/Shape", null);
        MethodVisitor c = cw.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        c.visitCode(); c.visitVarInsn(ALOAD, 0); c.visitMethodInsn(INVOKESPECIAL, "probe/Shape", "<init>", "()V", false); c.visitInsn(RETURN); c.visitMaxs(0, 0); c.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}
