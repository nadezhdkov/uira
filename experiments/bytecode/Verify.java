import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;

/** Loads the emitted classes with full verification and checks them through plain Java reflection, as a Java consumer would. */
public final class Verify {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    public static void main(String[] a) throws Exception {
        String label = a[1];
        try (URLClassLoader l = new URLClassLoader(new URL[] {Path.of(a[0]).toUri().toURL()}, Verify.class.getClassLoader())) {
            Class<?> probe = Class.forName("probe.Probe", true, l);
            Method find = probe.getMethod("find", List.class, int.class);
            that("A".equals(find.invoke(null, List.of(65, 66), 0)), "find returns the rune as a string");
            that(find.invoke(null, List.of(65), 5) == null && find.invoke(null, List.of(65), -1) == null, "find returns null out of range (both branches, so both frames work)");
            that("😀".equals(find.invoke(null, List.of(0x1F600), 0)), "a supplementary rune becomes a surrogate pair");
            that(find.getAnnotatedReturnType().isAnnotationPresent((Class<? extends java.lang.annotation.Annotation>) Class.forName("uira.rt.Nullable", true, l)), "return type carries @Nullable");
            AnnotatedType p0 = find.getAnnotatedParameterTypes()[0];
            that(p0.isAnnotationPresent((Class<? extends java.lang.annotation.Annotation>) Class.forName("uira.rt.NonNull", true, l)), "parameter 0 carries @NonNull");
            AnnotatedType arg = ((AnnotatedParameterizedType) p0).getAnnotatedActualTypeArguments()[0];
            that(arg.isAnnotationPresent((Class<? extends java.lang.annotation.Annotation>) Class.forName("uira.rt.Rune", true, l)), "type argument <0> carries @Rune (type path)");
            that(find.toGenericString().contains("List<java.lang.Integer>"), "the Signature attribute is read: " + find.toGenericString());

            Class<?> pair = Class.forName("probe.Pair", true, l);
            that(pair.isRecord(), "Pair is a record to reflection");
            RecordComponent[] rc = pair.getRecordComponents();
            that(rc.length == 2 && rc[0].getName().equals("a") && rc[1].getName().equals("b") && rc[1].getAccessor().getName().equals("b"), "record components and accessors");
            Object pr = pair.getConstructor(int.class, String.class).newInstance(1, null);
            that(rc[1].getAccessor().invoke(pr) == null, "accessor on a null component");
            that(rc[1].getAnnotatedType().isAnnotationPresent((Class<? extends java.lang.annotation.Annotation>) Class.forName("uira.rt.Nullable", true, l)), "record component type carries @Nullable");

            Class<?> shape = Class.forName("probe.Shape", true, l);
            that(shape.isSealed() && shape.getPermittedSubclasses().length == 1 && shape.getPermittedSubclasses()[0].getName().equals("probe.Circle"), "Shape is sealed and permits Circle");
            that(Class.forName("probe.Circle", true, l).getDeclaredConstructor().newInstance() != null, "Circle can be created (subclass of a sealed class passes the verifier)");
        }
        System.out.println(label + ": " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
