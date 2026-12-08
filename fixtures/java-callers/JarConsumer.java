import java.io.File;
import java.lang.reflect.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;

/**
 * Loads the hand-written ABI from a jar only (no source, no shared class path) and reads the markers through reflection:
 * what another compiler, or a framework, can see of nullness and `Rune` without our compiler's help.
 */
public final class JarConsumer {
    public static void main(String[] args) throws Exception {
        URL[] jars = new URL[args.length];
        for (int i = 0; i < args.length; i++) jars[i] = new File(args[i]).toURI().toURL();
        // Only the jars: neither the sources nor the class output directory are on this class loader's path.
        try (URLClassLoader loader = new URLClassLoader(jars, ClassLoader.getPlatformClassLoader())) {
            Class<?> orders = loader.loadClass("shop.OrdersFile");
            Class<?> nonNull = loader.loadClass("uira.rt.NonNull");
            Class<?> rune = loader.loadClass("uira.rt.Rune");

            Method find = null;
            for (Method m : orders.getDeclaredMethods()) if (m.getName().equals("find")) find = m;
            Check.that(find != null && Modifier.isPublic(find.getModifiers()) && Modifier.isStatic(find.getModifiers()), "find is public static");
            AnnotatedType[] params = find.getAnnotatedParameterTypes();
            Check.that(params[1].isAnnotationPresent(castAnno(nonNull)), "the String parameter carries @NonNull");
            AnnotatedParameterizedType db = (AnnotatedParameterizedType) params[0];
            Check.that(db.isAnnotationPresent(castAnno(nonNull)), "the Db parameter carries @NonNull");
            Check.that(db.getAnnotatedActualTypeArguments()[0].isAnnotationPresent(castAnno(nonNull)), "Db<@NonNull Order>: the type argument keeps its marker");
            AnnotatedParameterizedType result = (AnnotatedParameterizedType) find.getAnnotatedReturnType();
            Check.that(result.isAnnotationPresent(castAnno(nonNull)), "the return type carries @NonNull");
            Check.that(result.getAnnotatedActualTypeArguments()[0].isAnnotationPresent(castAnno(nonNull)), "Result<@NonNull Lookup, ...>");
            Check.that(find.getGenericReturnType().getTypeName().contains("Result<shop.Lookup, java.lang.Throwable>"), "the Signature attribute shows Result<Lookup, Throwable> to Java");

            Class<?> runes = loader.loadClass("shop.Runes");
            Method first = runes.getDeclaredMethod("first", String.class);
            Check.that(first.getReturnType() == int.class, "a Rune is an int in the descriptor");
            Check.that(first.getAnnotatedReturnType().isAnnotationPresent(castAnno(rune)), "...and the @Rune marker is on the return type");
            Method all = runes.getDeclaredMethod("all", String.class);
            AnnotatedParameterizedType list = (AnnotatedParameterizedType) all.getAnnotatedReturnType();
            Check.that(list.getAnnotatedActualTypeArguments()[0].isAnnotationPresent(castAnno(rune)), "List<@Rune Integer>: the marker survives in a type argument");
            Object value = runes.getMethod("all", String.class).invoke(null, "a😀");
            Check.that(value.equals(List.of(97, 128512)), "a code point above the BMP is one Rune");

            Class<?> order = loader.loadClass("shop.Order");
            Check.that(order.isRecord() && order.getRecordComponents().length == 2, "Order is a real Java record with two components");
            Class<?> lookup = loader.loadClass("shop.Lookup");
            Check.that(lookup.isSealed() && lookup.getPermittedSubclasses().length == 3, "Lookup is sealed with three permitted subclasses");
        }
        Check.finish("JarConsumer");
    }

    @SuppressWarnings("unchecked")
    static Class<? extends java.lang.annotation.Annotation> castAnno(Class<?> c) { return (Class<? extends java.lang.annotation.Annotation>) c; }
}
