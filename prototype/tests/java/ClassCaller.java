import java.lang.reflect.*;

/** Java 21 using Uira classes: inheritance both ways, accessors, nullness markers, the null guards (ADR 0002). */
public final class ClassCaller {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    static final class Cat extends zoo.Animal {
        Cat() { super("tom", 3); }
        @Override public String sound() { return "meow"; }
    }

    public static void main(String[] a) throws Exception {
        zoo.Dog d = app.MainFile.dog();
        that(Modifier.isFinal(zoo.Dog.class.getModifiers()) && !Modifier.isFinal(zoo.Animal.class.getModifiers()), "final by default, `open` is not final");
        that(zoo.Dog.class.getSuperclass() == zoo.Animal.class, "Dog extends Animal");
        that(app.MainFile.describe(d).equals("rex says woof"), "an override reached through a Uira function");
        that(app.MainFile.describe(new Cat()).equals("tom says meow"), "a Java subclass overrides a Uira method, and Uira code dispatches to it");
        that(d.getName().equals("rex") && d.getEnergy() == 10, "getters of `pub` fields");
        d.setEnergy(42);
        that(d.getEnergy() == 42, "a setter of a `pub var`");
        that(d.getNick() == null, "a nullable field");
        d.setNick("r");
        that(d.getNick().equals("r"), "its setter");
        that(!Modifier.isPublic(zoo.Animal.class.getDeclaredField("energy").getModifiers()) && Modifier.isPrivate(zoo.Animal.class.getDeclaredField("energy").getModifiers()), "fields are private");
        boolean noSetter = true;
        for (Method m : zoo.Animal.class.getMethods()) if (m.getName().equals("setName")) noSetter = false;
        that(noSetter, "a `let` field has no setter");
        that(Modifier.isFinal(zoo.Animal.class.getDeclaredField("name").getModifiers()), "a `let` field is final");
        that(zoo.Animal.class.getDeclaredField("name").getAnnotatedType().getAnnotations()[0].annotationType().getName().equals("uira.rt.NonNull"), "@NonNull on a field");
        that(zoo.Animal.class.getDeclaredField("nick").getAnnotatedType().getAnnotations()[0].annotationType().getName().equals("uira.rt.Nullable"), "@Nullable on a nullable field");
        that(zoo.Animal.class.getMethod("getNick").getAnnotatedReturnType().getAnnotations().length == 1, "the marker on the getter's return");
        that(zoo.Animal.class.getMethod("setNick", String.class).getAnnotatedParameterTypes()[0].getAnnotations().length == 1, "the marker on the setter's parameter");
        try { new zoo.Dog(null); that(false, "null into a constructor"); }
        catch (uira.rt.BoundaryViolation e) { that(e.getMessage().contains("<init>(name)"), "the constructor rejects null: " + e.getMessage()); }
        try { d.setNick(null); that(true, "a nullable setter takes null"); } catch (RuntimeException e) { that(false, "nullable setter threw " + e); }
        try { zoo.Animal.class.getMethod("describe").invoke(null); } catch (NullPointerException e) { that(true, "an instance method is not static"); }
        that(zoo.Named.class.isInterface() && java.lang.reflect.Modifier.isAbstract(zoo.Named.class.getModifiers()), "an interface is a Java interface");
        that(zoo.Pet.class.getInterfaces().length == 1 && zoo.Pet.class.getInterfaces()[0] == zoo.Named.class, "a class lists its interfaces");
        that(app.MainFile.titleOf(app.MainFile.pet()).equals("Pet"), "a Uira function calls an interface method");
        zoo.Named javaNamed = new zoo.Named() {
            public String title() { return "from Java"; }
            public String rename(String to) { return to; }
        };
        that(app.MainFile.titleOf(javaNamed).equals("from Java"), "a Java class implements a Uira interface and Uira calls it");
        try { zoo.Named.class.getMethod("title").invoke(javaNamed); that(true, "reflection reaches an interface method"); } catch (ReflectiveOperationException e) { that(false, "invoke " + e); }
        that(zoo.Named.class.getMethod("title").getAnnotatedReturnType().getAnnotations()[0].annotationType().getName().equals("uira.rt.NonNull"), "@NonNull on an interface method result");
        that(zoo.Named.class.getMethod("rename", String.class).getAnnotatedReturnType().getAnnotations()[0].annotationType().getName().equals("uira.rt.Nullable"), "@Nullable on a nullable result");
        that(zoo.Named.class.getMethod("rename", String.class).getAnnotatedParameterTypes()[0].getAnnotations()[0].annotationType().getName().equals("uira.rt.NonNull"), "@NonNull on an interface parameter");
        zoo.Named bad = new zoo.Named() {
            public String title() { return null; }
            public String rename(String to) { return null; }
        };
        try { app.MainFile.titleOf(bad); that(false, "null from a Java implementation"); }
        catch (uira.rt.BoundaryViolation e) { that(true, "a Java implementation returning null is caught at the interface call"); }
        System.out.println("ClassCaller: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
