import java.lang.invoke.MethodType;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * A prototype of the stub reader of ADR 0008: it parses `.stub` files, checks each contract against the real Java classes
 * (by reflection: descriptors and type paths), and merges stubs with the annotations of the Java members, reporting
 * conflicts. The Uira compiler will do the same from class files; this is the executable form of the format.
 */
final class StubReader {
    record Diagnostic(String code, String message) {
        @Override public String toString() { return code + ": " + message; }
    }

    /** One statement about the nullness of one place. `where` says which file and line, or `annotation`. */
    record Contract(String nullness, boolean override, String where) {}

    private static final Pattern CONTRACT =
            Pattern.compile("(return|param (\\d+)|type)((?:<\\d+>|\\[\\])*) (nullable|nonnull)( override)?");
    private static final Set<String> NULLABLE = Set.of("fx.Nullable", "org.jspecify.annotations.Nullable",
            "org.jetbrains.annotations.Nullable", "javax.annotation.Nullable");
    private static final Set<String> NONNULL = Set.of("fx.NonNull", "org.jspecify.annotations.NonNull",
            "org.jetbrains.annotations.NotNull", "javax.annotation.Nonnull", "uira.rt.NonNull");

    final List<Diagnostic> diagnostics = new ArrayList<>();
    /** Everything said about each place, in reading order. */
    private final Map<String, List<Contract>> said = new LinkedHashMap<>();
    private final String libraryVersion;
    private final ClassLoader loader;

    StubReader(String libraryVersion, ClassLoader loader) {
        this.libraryVersion = libraryVersion;
        this.loader = loader;
    }

    /** The nullness when nothing says otherwise: references returned from Java are `?T`, parameters are `T`. */
    static String defaultNullness(String target) { return target.startsWith("param") ? "nonnull" : "nullable"; }

    void read(Path file) throws java.io.IOException {
        String name = file.getFileName().toString();
        List<String> lines = Files.readAllLines(file);
        boolean header = false, applies = true;
        Class<?> cls = null;
        String className = null;
        String memberKind = null, memberName = null, memberDesc = null;
        Set<String> reported = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            int hash = raw.indexOf('#');
            String line = (hash >= 0 ? raw.substring(0, hash) : raw).stripTrailing();
            if (line.isBlank()) continue;
            String where = name + ":" + (i + 1);
            int indent = line.length() - line.stripLeading().length();
            String text = line.strip();
            if (indent == 0) {
                memberKind = null;
                if (text.equals("stubs 1")) { header = true; continue; }
                if (text.startsWith("library ")) {
                    String[] p = text.split(" +");
                    if (p.length != 3 || !validRange(p[2])) { syntax(where, "expected `library group:artifact [from,to)`"); continue; }
                    applies = inRange(libraryVersion, p[2]);
                    continue;
                }
                if (text.startsWith("class ")) {
                    className = text.substring(6).trim();
                    cls = null;
                    try { cls = Class.forName(className, false, loader); }
                    catch (ClassNotFoundException e) {
                        if (applies) diagnostics.add(new Diagnostic("U0402", where + ": there is no class `" + className + "`"));
                    }
                    continue;
                }
                syntax(where, "expected `stubs 1`, `library ...` or `class ...`");
            } else if (indent == 2) {
                String[] p = text.split(" +");
                if (className == null || p.length != 3 || !(p[0].equals("fn") || p[0].equals("field"))) {
                    syntax(where, "expected `fn name descriptor` or `field name descriptor` inside a class");
                    memberKind = null;
                    continue;
                }
                memberKind = p[0]; memberName = p[1]; memberDesc = p[2];
            } else if (indent == 4 && memberKind != null) {
                Matcher m = CONTRACT.matcher(text);
                if (!m.matches()) { syntax(where, "expected `return|param N|type`, an optional path (`<i>` or `[]`), `nullable|nonnull`, and optionally `override`"); continue; }
                if (!applies || cls == null) continue;
                String target = m.group(1), path = m.group(3);
                String key = className + "#" + memberKind + " " + memberName + " " + memberDesc + "#" + target + path;
                String reason = place(cls, memberKind, memberName, memberDesc, target, m.group(2), path, m.group(4), key, where);
                if (reason != null) diagnostics.add(new Diagnostic("U0402", where + ": " + reason));
                else said.computeIfAbsent(key, k -> new ArrayList<>()).add(new Contract(m.group(4), m.group(5) != null, where));
            } else {
                syntax(where, "unexpected line");
            }
        }
        if (!header) diagnostics.add(new Diagnostic("U0403", name + ": the file does not start with `stubs 1`"));
    }

    private void syntax(String where, String what) { diagnostics.add(new Diagnostic("U0403", where + ": " + what)); }

    /**
     * Checks that the place exists in the class and can hold the contract; records the Java annotation on it, if any.
     * Returns the reason it cannot, or null.
     */
    private String place(Class<?> cls, String kind, String name, String desc, String target, String paramIndex,
            String path, String nullness, String key, String where) {
        AnnotatedType type;
        AnnotatedElement declaration;
        if (kind.equals("fn")) {
            Method method = null;
            for (Method m : cls.getDeclaredMethods())
                if (m.getName().equals(name) && MethodType.methodType(m.getReturnType(), m.getParameterTypes()).toMethodDescriptorString().equals(desc)) method = m;
            if (method == null) return "`" + cls.getName() + "` has no method `" + name + "` with descriptor `" + desc + "`";
            if (target.equals("return")) {
                if (method.getReturnType() == void.class) return "`" + name + "` returns void";
                type = method.getAnnotatedReturnType();
                declaration = method;
            } else if (target.startsWith("param")) {
                int n = Integer.parseInt(paramIndex);
                if (n >= method.getParameterCount()) return "`" + name + "` has " + method.getParameterCount() + " parameters, not " + (n + 1);
                type = method.getAnnotatedParameterTypes()[n];
                declaration = method.getParameters()[n];
            } else return "`type` is for fields";
        } else {
            Field field = null;
            for (Field f : cls.getDeclaredFields())
                if (f.getName().equals(name) && MethodType.methodType(f.getType()).toMethodDescriptorString().substring(2).equals(desc)) field = f;
            if (field == null) return "`" + cls.getName() + "` has no field `" + name + "` of type `" + desc + "`";
            if (!target.equals("type")) return "a field takes `type`, not `" + target + "`";
            type = field.getAnnotatedType();
            declaration = field;
        }
        boolean root = path.isEmpty();
        Matcher steps = Pattern.compile("<(\\d+)>|\\[\\]").matcher(path);
        while (steps.find()) {
            if (steps.group(1) != null) {
                int n = Integer.parseInt(steps.group(1));
                if (!(type instanceof AnnotatedParameterizedType p) || n >= p.getAnnotatedActualTypeArguments().length)
                    return "there is no type argument " + n + " at `" + target + path.substring(0, steps.end()) + "`";
                type = ((AnnotatedParameterizedType) type).getAnnotatedActualTypeArguments()[n];
            } else {
                if (!(type instanceof AnnotatedArrayType a)) return "`" + target + path.substring(0, steps.end()) + "` is not an array";
                type = a.getAnnotatedGenericComponentType();
            }
        }
        if (type.getType() instanceof Class<?> c && c.isPrimitive()) return "a primitive (`" + c.getName() + "`) is never null";
        String fromJava = null;
        List<java.lang.annotation.Annotation> all = new ArrayList<>(Arrays.asList(type.getAnnotations()));
        if (root) all.addAll(Arrays.asList(declaration.getAnnotations()));
        for (var a : all) {
            String n = a.annotationType().getName();
            if (NULLABLE.contains(n)) fromJava = "nullable";
            else if (NONNULL.contains(n)) fromJava = "nonnull";
        }
        if (fromJava != null && said.computeIfAbsent(key, k -> new ArrayList<>()).stream().noneMatch(c -> c.where.equals("annotation")))
            said.get(key).add(0, new Contract(fromJava, false, "annotation"));
        return null;
    }

    /** Merges everything said and reports conflicts. Call once, after the last `read`. */
    Map<String, String> effective() {
        Map<String, String> result = new LinkedHashMap<>();
        for (var e : said.entrySet()) {
            List<Contract> list = e.getValue();
            Contract java = list.stream().filter(c -> c.where.equals("annotation")).findFirst().orElse(null);
            List<Contract> stubs = list.stream().filter(c -> !c.where.equals("annotation")).toList();
            if (stubs.isEmpty()) continue;
            Set<String> values = new LinkedHashSet<>();
            stubs.forEach(c -> values.add(c.nullness));
            if (values.size() > 1) {
                diagnostics.add(new Diagnostic("U0401", "two stubs disagree about " + e.getKey() + ": "
                        + String.join(", ", stubs.stream().map(c -> c.where + " says " + c.nullness).toList())));
                continue;
            }
            String stub = stubs.get(0).nullness;
            boolean override = stubs.stream().anyMatch(c -> c.override);
            if (java != null && !java.nullness.equals(stub) && !override) {
                diagnostics.add(new Diagnostic("U0401", stubs.get(0).where + ": the stub says " + stub + " but the Java annotation says "
                        + java.nullness + " for " + e.getKey() + "; write `override` if the stub is right"));
                continue;
            }
            result.put(e.getKey(), stub);
        }
        return result;
    }

    // --- version ranges: [1.0,2.0)  (1.0,)  [1.5] ------------------------------------------------------------------

    static boolean validRange(String r) { return r.matches("[\\[(][0-9A-Za-z.\\-]*(,[0-9A-Za-z.\\-]*)?[\\])]"); }

    static boolean inRange(String version, String range) {
        boolean lowIncl = range.charAt(0) == '[', highIncl = range.charAt(range.length() - 1) == ']';
        String[] parts = range.substring(1, range.length() - 1).split(",", -1);
        if (parts.length == 1) return compare(version, parts[0]) == 0;
        boolean low = parts[0].isEmpty() || (lowIncl ? compare(version, parts[0]) >= 0 : compare(version, parts[0]) > 0);
        boolean high = parts[1].isEmpty() || (highIncl ? compare(version, parts[1]) <= 0 : compare(version, parts[1]) < 0);
        return low && high;
    }

    static int compare(String a, String b) {
        String[] x = a.split("-")[0].split("\\."), y = b.split("-")[0].split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? Integer.parseInt(x[i]) : 0, q = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }
}
