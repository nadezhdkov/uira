import java.io.IOException;
import java.lang.invoke.MethodType;
import java.lang.reflect.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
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

    static final int MAX_FILE_BYTES = 1_000_000, MAX_LINE = 2_000;
    private static final String STEP = "<\\d{1,4}>|\\[\\]|\\?";
    private static final Pattern CONTRACT =
            Pattern.compile("(return|param (\\d{1,4})|type)((?:" + STEP + "){0,16}) (nullable|nonnull)( override)?");
    private static final Set<String> NULLABLE = Set.of("fx.Nullable", "org.jspecify.annotations.Nullable",
            "org.jetbrains.annotations.Nullable", "javax.annotation.Nullable");
    private static final Set<String> NONNULL = Set.of("fx.NonNull", "org.jspecify.annotations.NonNull",
            "org.jetbrains.annotations.NotNull", "javax.annotation.Nonnull", "uira.rt.NonNull");

    final List<Diagnostic> diagnostics = new ArrayList<>();
    /** Everything said about each place, in reading order. */
    private final Map<String, List<Contract>> said = new LinkedHashMap<>();
    private final String coordinate, libraryVersion;
    private final ClassLoader loader;

    /** `coordinate` is `group:artifact` of the library being compiled against; a stub for another library is ignored. */
    StubReader(String coordinate, String libraryVersion, ClassLoader loader) {
        this.coordinate = coordinate;
        this.libraryVersion = libraryVersion;
        this.loader = loader;
    }

    /** The nullness when nothing says otherwise: references returned from Java are `?T`, parameters are `T`. */
    static String defaultNullness(String target) { return target.startsWith("param") ? "nonnull" : "nullable"; }

    void read(Path file) throws IOException {
        String name = file.getFileName().toString();
        if (Files.size(file) > MAX_FILE_BYTES) { diagnostics.add(new Diagnostic("U0403", name + ": the file is larger than " + MAX_FILE_BYTES + " bytes")); return; }
        String content;
        try {
            content = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(Files.readAllBytes(file))).toString();
        } catch (CharacterCodingException e) {
            diagnostics.add(new Diagnostic("U0403", name + ": the file is not valid UTF-8"));
            return;
        }
        String[] lines = content.split("\r?\n", -1);
        boolean header = false, applies = true;
        Class<?> cls = null;
        String className = null;
        String memberKind = null, memberName = null, memberDesc = null;
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            String where = name + ":" + (i + 1);
            if (raw.length() > MAX_LINE) { syntax(where, "the line is longer than " + MAX_LINE + " characters"); continue; }
            int hash = raw.indexOf('#');
            String line = (hash >= 0 ? raw.substring(0, hash) : raw).stripTrailing();
            if (line.isBlank()) continue;
            int indent = line.length() - line.stripLeading().length();
            String text = line.strip();
            if (indent == 0) {
                memberKind = null;
                if (text.equals("stubs 1")) { header = true; continue; }
                if (text.startsWith("library ")) {
                    String[] p = text.split(" +");
                    if (p.length != 3 || !p[1].matches("[\\w.\\-]+:[\\w.\\-]+") || !validRange(p[2])) {
                        syntax(where, "expected `library group:artifact [from,to)`");
                        applies = false;
                        continue;
                    }
                    applies = p[1].equals(coordinate) && inRange(libraryVersion, p[2]);
                    continue;
                }
                if (text.startsWith("class ")) {
                    className = text.substring(6).trim();
                    cls = null;
                    if (!applies) continue;
                    try { cls = Class.forName(className, false, loader); }
                    catch (ClassNotFoundException e) { diagnostics.add(new Diagnostic("U0402", where + ": there is no class `" + className + "`")); }
                    catch (LinkageError e) { diagnostics.add(new Diagnostic("U0402", where + ": `" + className + "` cannot be loaded: " + e)); }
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
                if (!m.matches()) { syntax(where, "expected `return|param N|type`, an optional path (`<i>`, `[]` or `?`), `nullable|nonnull`, and optionally `override`"); continue; }
                if (!applies || cls == null) continue;
                String target = m.group(1), path = m.group(3);
                String key = className + "#" + memberKind + " " + memberName + " " + memberDesc + "#" + target + path;
                String reason = place(cls, memberKind, memberName, memberDesc, target, m.group(2), path, key);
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
     * Checks that the place exists in the class and can hold the contract; records what the Java annotations say about it.
     * Returns the reason it cannot, or null.
     */
    private String place(Class<?> cls, String kind, String name, String desc, String target, String paramIndex,
            String path, String key) {
        AnnotatedType type;
        AnnotatedElement declaration;
        if (kind.equals("fn")) {
            Executable exec = null;
            if (name.equals("<init>")) {
                for (Constructor<?> c : cls.getDeclaredConstructors())
                    if (MethodType.methodType(void.class, c.getParameterTypes()).toMethodDescriptorString().equals(desc)) exec = c;
            } else {
                for (Method m : cls.getDeclaredMethods())
                    if (m.getName().equals(name) && MethodType.methodType(m.getReturnType(), m.getParameterTypes()).toMethodDescriptorString().equals(desc)) exec = m;
            }
            if (exec == null) return "`" + cls.getName() + "` has no " + (name.equals("<init>") ? "constructor" : "method `" + name + "`") + " with descriptor `" + desc + "`";
            if (target.equals("return")) {
                if (!(exec instanceof Method method)) return "a constructor has no `return`";
                if (method.getReturnType() == void.class) return "`" + name + "` returns void";
                type = method.getAnnotatedReturnType();
                declaration = method;
            } else if (target.startsWith("param")) {
                int n = Integer.parseInt(paramIndex);
                if (n >= exec.getParameterCount()) return "`" + name + "` has " + exec.getParameterCount() + " parameters, not " + (n + 1);
                // Reflection drops the implicit parameters of inner-class and enum constructors from this list.
                if (exec.getAnnotatedParameterTypes().length != exec.getParameterCount())
                    return "`" + name + "` has hidden parameters (an inner class or an enum): reflection cannot index it; the class-file reader will";
                type = exec.getAnnotatedParameterTypes()[n];
                declaration = exec.getParameters()[n];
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
        Matcher steps = Pattern.compile("<(\\d+)>|\\[\\]|\\?").matcher(path);
        while (steps.find()) {
            String so_far = target + path.substring(0, steps.end());
            if (steps.group(1) != null) {
                int n = Integer.parseInt(steps.group(1));
                if (!(type instanceof AnnotatedParameterizedType p) || n >= p.getAnnotatedActualTypeArguments().length)
                    return "there is no type argument " + n + " at `" + so_far + "`";
                type = ((AnnotatedParameterizedType) type).getAnnotatedActualTypeArguments()[n];
            } else if (steps.group().equals("?")) {
                if (!(type instanceof AnnotatedWildcardType w)) return "`" + so_far + "` is not a wildcard";
                if (w.getAnnotatedLowerBounds().length > 0) return "`" + so_far + "` has a lower bound (`? super`); a stub cannot address it yet";
                type = w.getAnnotatedUpperBounds()[0];
            } else {
                if (!(type instanceof AnnotatedArrayType a)) return "`" + so_far + "` is not an array";
                type = a.getAnnotatedGenericComponentType();
            }
        }
        if (type.getType() instanceof Class<?> c && c.isPrimitive()) return "a primitive (`" + c.getName() + "`) is never null";
        Set<String> fromJava = new TreeSet<>();
        List<java.lang.annotation.Annotation> all = new ArrayList<>(Arrays.asList(type.getAnnotations()));
        if (root) all.addAll(Arrays.asList(declaration.getAnnotations()));
        for (var a : all) {
            String n = a.annotationType().getName();
            if (NULLABLE.contains(n)) fromJava.add("nullable");
            else if (NONNULL.contains(n)) fromJava.add("nonnull");
        }
        if (!fromJava.isEmpty() && said.computeIfAbsent(key, k -> new ArrayList<>()).stream().noneMatch(c -> c.where.equals("annotation")))
            said.get(key).add(0, new Contract(fromJava.size() > 1 ? "contradiction" : fromJava.iterator().next(), false, "annotation"));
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
            if (java != null && java.nullness.equals("contradiction")) {
                diagnostics.add(new Diagnostic("U0401", "the Java annotations contradict each other (both nullable and non-null) at " + e.getKey()
                        + "; a stub cannot settle it, the library has to be fixed"));
                continue;
            }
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

    // --- versions: a subset of Maven's ordering (1.0-alpha < beta < milestone < rc < snapshot < 1.0 < sp) ---------------
    // The compiler should adopt maven-artifact's ComparableVersion; this is enough to test the rules.

    private static final List<String> QUALIFIERS = List.of("alpha", "beta", "milestone", "rc", "snapshot", "", "sp");

    /** Numbers and a qualifier rank, or null when the text is not a version. */
    private record Version(List<Long> numbers, int rank, String tail) {}

    private static Version parse(String text) {
        if (text.isEmpty() || text.length() > 64) return null;
        String[] dash = text.split("-", 2);
        List<Long> numbers = new ArrayList<>();
        for (String part : dash[0].split("\\.", -1)) {
            if (!part.matches("\\d{1,9}")) return null;
            numbers.add(Long.parseLong(part));
        }
        String qualifier = dash.length > 1 ? dash[1].toLowerCase(Locale.ROOT) : "";
        int rank = QUALIFIERS.indexOf("");
        String tail = qualifier;
        for (String q : QUALIFIERS) if (!q.isEmpty() && qualifier.startsWith(q)) { rank = QUALIFIERS.indexOf(q); tail = qualifier.substring(q.length()); }
        if (!qualifier.isEmpty() && rank == QUALIFIERS.indexOf("")) return null;   // an unknown qualifier: refuse rather than guess
        return new Version(numbers, rank, tail);
    }

    private static int compare(Version a, Version b) {
        for (int i = 0; i < Math.max(a.numbers.size(), b.numbers.size()); i++) {
            long p = i < a.numbers.size() ? a.numbers.get(i) : 0, q = i < b.numbers.size() ? b.numbers.get(i) : 0;
            if (p != q) return Long.compare(p, q);
        }
        if (a.rank != b.rank) return Integer.compare(a.rank, b.rank);
        return a.tail.compareTo(b.tail);
    }

    static boolean validRange(String r) {
        if (!r.matches("[\\[(][^\\[\\]()]*[\\])]")) return false;
        boolean lo = r.charAt(0) == '[', hi = r.charAt(r.length() - 1) == ']';
        String[] parts = r.substring(1, r.length() - 1).split(",", -1);
        if (parts.length == 1) return lo && hi && parse(parts[0]) != null;          // `[1.5]`, never `(1.5)`
        if (parts.length != 2 || (parts[0].isEmpty() && parts[1].isEmpty())) return false;
        return (parts[0].isEmpty() || parse(parts[0]) != null) && (parts[1].isEmpty() || parse(parts[1]) != null);
    }

    /** False when `version` is not a version, so a library of an unknown version gets no stubs rather than wrong ones. */
    static boolean inRange(String version, String range) {
        Version v = parse(version);
        if (v == null || !validRange(range)) return false;
        boolean lowIncl = range.charAt(0) == '[', highIncl = range.charAt(range.length() - 1) == ']';
        String[] parts = range.substring(1, range.length() - 1).split(",", -1);
        if (parts.length == 1) return compare(v, parse(parts[0])) == 0;
        boolean low = parts[0].isEmpty() || (lowIncl ? compare(v, parse(parts[0])) >= 0 : compare(v, parse(parts[0])) > 0);
        boolean high = parts[1].isEmpty() || (highIncl ? compare(v, parse(parts[1])) <= 0 : compare(v, parse(parts[1])) < 0);
        return low && high;
    }
}
