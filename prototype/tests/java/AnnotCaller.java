import demo.ann.*;
import java.lang.reflect.*;

/** Java reading the annotations the Uira compiler wrote (ADR 0012). */
public final class AnnotCaller {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    public static void main(String[] a) throws Exception {
        Tag svc = notes.Service.class.getAnnotation(Tag.class);
        that(svc != null && svc.value().equals("class") && svc.priority() == 5 && svc.on(), "a class annotation with defaults");
        that(java.util.Arrays.equals(svc.names(), new String[] {"a", "b"}), "a String array");
        that(java.util.Arrays.equals(svc.nums(), new int[] {1, -2, 3}), "an int array with a negative number");
        that(svc.level() == Level.HIGH && java.util.Arrays.equals(svc.levels(), new Level[] {Level.LOW, Level.HIGH}), "enum constants");
        that(notes.Service.class.getAnnotation(OnlyType.class) != null, "a TYPE-only annotation on a class");
        that(notes.Service.class.getAnnotation(Invisible.class) == null, "a CLASS-retention annotation is not visible to reflection");
        that(notes.Service.class.getAnnotations().length == 2, "only the RUNTIME annotations are visible");

        Field count = notes.Service.class.getDeclaredField("count");
        that(count.getAnnotation(Tag.class).value().equals("field") && count.getAnnotation(OnlyField.class) != null, "annotations on a field");

        Constructor<?> ctor = notes.Service.class.getConstructor(String.class);
        that(ctor.getAnnotation(Tag.class).value().equals("init"), "an annotation on an init");
        that(ctor.getParameters()[0].getAnnotation(Tag.class).value().equals("p") && ctor.getParameters()[0].getAnnotation(OnlyParam.class) != null, "annotations on an init parameter");

        Method run = notes.Service.class.getMethod("run", int.class, int.class);
        that(run.getAnnotation(Tag.class).value().equals("method") && !run.getAnnotation(Tag.class).on(), "a method annotation with `on = false`");
        that(run.getAnnotation(Deprecated.class) != null, "@Deprecated from java.lang by simple name");
        that(run.getAnnotation(Gone.class) == null && run.getAnnotations().length == 2, "a SOURCE annotation is not written");
        that(run.getParameters()[0].getAnnotation(Tag.class).value().equals("arg"), "a method parameter annotation");
        that(run.getParameters()[1].getAnnotations().length == 0, "a CLASS-retention parameter annotation is not visible");

        Tag iface = notes.Job.class.getAnnotation(Tag.class);
        that(iface != null && iface.value().equals("iface"), "an annotation on an interface");
        that(notes.Job.class.getAnnotation(Outer.Inner.class).value().equals("nested"), "a nested annotation type written with dots");
        Method go = notes.Job.class.getMethod("go", int.class);
        that(go.getAnnotation(Tag.class).value().equals("abstract") && go.getParameters()[0].getAnnotation(Tag.class).value().equals("job-arg"), "an interface method and its parameter");

        Method helper = notes.NotesFile.class.getMethod("helper", int.class);
        that(helper.getAnnotation(Tag.class).value().equals("function"), "a top-level function annotation");
        Deprecated dep = helper.getAnnotation(Deprecated.class);
        that(dep != null && dep.since().equals("1") && dep.forRemoval(), "a fully qualified annotation with named elements");
        that(helper.getParameters()[0].getAnnotation(Tag.class).value().equals("fn-arg"), "a function parameter annotation");

        byte[] svcBytes = notes.Service.class.getResourceAsStream("Service.class").readAllBytes();
        String svcText = new String(svcBytes, java.nio.charset.StandardCharsets.ISO_8859_1);
        that(svcText.contains("Ldemo/ann/Invisible;"), "a CLASS-retention annotation is in the class file");
        byte[] runBytes = notes.NotesFile.class.getResourceAsStream("NotesFile.class").readAllBytes();
        that(!new String(runBytes, java.nio.charset.StandardCharsets.ISO_8859_1).contains("demo/ann/Gone") && !svcText.contains("demo/ann/Gone"), "a SOURCE-retention annotation is not in the class file");

        // records: the annotation goes where its targets allow (component, field, accessor, constructor parameter)
        Class<?> point = notes.Point.class;
        that(point.getAnnotation(Tag.class).priority() == 9, "an annotation on a record");
        RecordComponent[] rc = point.getRecordComponents();
        that(rc[0].getAnnotation(Tag.class) != null && rc[0].getAnnotation(Tag.class).value().equals("x"), "on the record component");
        that(point.getDeclaredField("x").getAnnotation(Tag.class) != null, "on the field");
        that(point.getMethod("x").getAnnotation(Tag.class) != null, "on the accessor");
        that(point.getDeclaredConstructors()[0].getParameters()[0].getAnnotation(Tag.class) != null, "on the constructor parameter");
        that(rc[1].getAnnotation(OnlyField.class) == null && point.getDeclaredField("y").getAnnotation(OnlyField.class) != null, "a FIELD-only annotation reaches the field only");
        that(point.getMethod("y").getAnnotation(OnlyField.class) == null, "and not the accessor");
        that(point.getDeclaredConstructors()[0].getParameters()[2].getAnnotation(OnlyParam.class) != null && point.getDeclaredField("z").getAnnotation(OnlyParam.class) == null, "a PARAMETER-only annotation reaches the constructor parameter only");

        // the objects still work
        that(notes.NotesFile.make().run(1, 2) == 5, "the annotated class runs");
        System.out.println("AnnotCaller: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
