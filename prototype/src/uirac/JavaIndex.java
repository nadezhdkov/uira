package uirac;

import java.io.IOException;
import java.lang.classfile.*;
import java.lang.classfile.attribute.*;
import java.lang.reflect.AccessFlag;
import java.net.*;
import java.nio.file.*;
import java.util.*;

/**
 * Reads Java classes from class files, never by loading them: a JDK's runtime image (here the TARGET JDK 21, not the JDK this
 * compiler runs on), jars and folders. Also holds the stubs that refine nullness (ADR 0008, a subset).
 */
public final class JavaIndex implements AutoCloseable {
    /** A Java method as the compiler sees it, with the nullness that the stubs say. */
    public record Method(String owner, boolean ownerIsInterface, String name, String desc, boolean isStatic, List<Ty> params, Ty ret, boolean retChecked,
                         List<Integer> paramVars, int retVar, String conflict) {
        /** Does any parameter or the result mention the declaring class's type parameters (`E` of `List<E>`)? A parameter that does so inside another type (`Map<? extends K, ? extends V>`) is -2 in `paramVars`. */
        public boolean generic() { return retVar >= 0 || paramVars.stream().anyMatch(v -> v != -1); }
        public boolean hasNestedParam() { return paramVars.contains(-2); }
    }

    /** An element of an annotation type: its name, the descriptor of its value and whether it has a default. */
    public record AnnotElement(String name, String desc, boolean hasDefault) {}
    /** What an annotation type says about itself: `retention` is SOURCE, CLASS or RUNTIME; `targets` is null when it has no `@Target`. */
    public record AnnotType(String retention, Set<String> targets, boolean repeatable, List<AnnotElement> elements) {}

    /** The annotation type `internalName`, or empty when it is not found or is not an annotation. */
    public Optional<AnnotType> annotationType(String internalName) {
        Optional<ClassModel> m = find(internalName);
        if (m.isEmpty() || !m.get().flags().has(AccessFlag.ANNOTATION)) return Optional.empty();
        String retention = "CLASS";
        Set<String> targets = null;
        boolean repeatable = false;
        for (var a : m.get().findAttributes(Attributes.runtimeVisibleAnnotations()))
            for (var an : a.annotations()) {
                String t = an.className().stringValue();
                if (t.equals("Ljava/lang/annotation/Retention;")) for (var e : an.elements()) if (e.value() instanceof AnnotationValue.OfEnum en) retention = en.constantName().stringValue();
                if (t.equals("Ljava/lang/annotation/Target;")) {
                    targets = new HashSet<>();
                    for (var e : an.elements()) {
                        if (e.value() instanceof AnnotationValue.OfArray arr) for (var v : arr.values()) { if (v instanceof AnnotationValue.OfEnum en) targets.add(en.constantName().stringValue()); }
                        else if (e.value() instanceof AnnotationValue.OfEnum en) targets.add(en.constantName().stringValue());
                    }
                }
                if (t.equals("Ljava/lang/annotation/Repeatable;")) repeatable = true;
            }
        List<AnnotElement> elems = new ArrayList<>();
        for (MethodModel mm : m.get().methods())
            if (!mm.flags().has(AccessFlag.STATIC)) elems.add(new AnnotElement(mm.methodName().stringValue(), mm.methodType().stringValue().substring(2), mm.findAttribute(Attributes.annotationDefault()).isPresent()));
        return Optional.of(new AnnotType(retention, targets, repeatable, elems));
    }

    /** The constants of the enum `internalName`, or empty when it is not an enum. */
    public Optional<Set<String>> enumConstants(String internalName) {
        Optional<ClassModel> m = find(internalName);
        if (m.isEmpty() || !m.get().flags().has(AccessFlag.ENUM)) return Optional.empty();
        Set<String> out = new HashSet<>();
        for (FieldModel f : m.get().fields()) if (f.flags().has(AccessFlag.ENUM)) out.add(f.fieldName().stringValue());
        return Optional.of(out);
    }

    private record Contract(String nullness, String where) {}

    private final List<Path> roots = new ArrayList<>();       // folders/jars: <root>/<internal name>.class
    private final List<FileSystem> open = new ArrayList<>();
    private Path modules;                                     // /modules of a runtime image
    private Path packages;                                    // /packages
    private final Map<String, Optional<ClassModel>> classes = new HashMap<>();
    /** key: owner#name#desc#target, target is `return` or `param N` */
    private final Map<String, Contract> contracts = new HashMap<>();
    public final List<Diag> diags = new ArrayList<>();

    /** Reads the runtime image of the JDK at `home` (a JDK 9+), without running it. */
    public void addJdk(Path home) throws IOException {
        URLClassLoader l = new URLClassLoader(new URL[] {home.resolve("lib/jrt-fs.jar").toUri().toURL()});
        FileSystem fs = FileSystems.newFileSystem(URI.create("jrt:/"), Map.of("java.home", home.toString()), l);
        open.add(fs);
        modules = fs.getPath("/modules");
        packages = fs.getPath("/packages");
    }

    public void addClasspath(Path jarOrDir) throws IOException {
        if (Files.isDirectory(jarOrDir)) roots.add(jarOrDir);
        else { FileSystem fs = FileSystems.newFileSystem(jarOrDir); open.add(fs); roots.add(fs.getPath("/")); }
    }

    @Override public void close() throws IOException { for (FileSystem f : open) f.close(); }

    public boolean isPublic(String internalName) { return find(internalName).map(m -> m.flags().has(AccessFlag.PUBLIC)).orElse(false); }

    public boolean isInterface(String internalName) { return find(internalName).map(m -> m.flags().has(AccessFlag.INTERFACE)).orElse(false); }

    public Optional<ClassModel> find(String internalName) {
        return classes.computeIfAbsent(internalName, n -> {
            try {
                for (Path r : roots) {
                    Path p = r.resolve(n + ".class");
                    if (Files.exists(p)) return Optional.of(ClassFile.of().parse(Files.readAllBytes(p)));
                }
                if (modules != null) {
                    int slash = n.lastIndexOf('/');
                    Path pkg = packages.resolve(n.substring(0, Math.max(slash, 0)).replace('/', '.'));
                    if (Files.isDirectory(pkg)) {
                        try (var mods = Files.list(pkg)) {
                            for (Path m : (Iterable<Path>) mods::iterator) {
                                Path p = modules.resolve(m.getFileName().toString()).resolve(n + ".class");
                                if (Files.exists(p)) return Optional.of(ClassFile.of().parse(Files.readAllBytes(p)));
                            }
                        }
                    }
                }
            } catch (IOException | IllegalArgumentException e) {
                diags.add(new Diag("U0404", 0, 0, "cannot read class `" + n + "`: " + e, null));
            }
            return Optional.empty();
        });
    }

    // --- types of descriptors ---------------------------------------------------------------------------------------

    /** The Uira type of a descriptor, or null when the prototype cannot express it (long, double, arrays, ...). */
    static Ty ofDescriptor(String d, boolean nullableRef) {
        return switch (d.charAt(0)) {
            case 'I' -> Ty.Prim.INT;
            case 'J' -> Ty.Prim.LONG;
            case 'Z' -> Ty.Prim.BOOL;
            case 'V' -> Ty.Prim.UNIT;
            case 'L' -> new Ty.Ref(d.substring(1, d.length() - 1), nullableRef);
            default -> null;
        };
    }

    /** Methods called `name` visible on `owner`: its own, then its superclasses and interfaces. */
    public List<Method> methods(String owner, String name) {
        List<Method> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Deque<String> todo = new ArrayDeque<>(List.of(owner));
        while (!todo.isEmpty()) {
            String c = todo.pop();
            if (!seen.add(c)) continue;
            Optional<ClassModel> m = find(c);
            if (m.isEmpty()) continue;
            boolean iface = m.get().flags().has(AccessFlag.INTERFACE);
            for (MethodModel mm : m.get().methods()) {
                if (!mm.methodName().stringValue().equals(name) || !mm.flags().has(AccessFlag.PUBLIC)) continue;
                if (iface && mm.flags().has(AccessFlag.STATIC) && !c.equals(owner)) continue;     // static interface methods are not inherited
                Method jm = describe(c, iface, mm, m.get());
                // The same method seen again through a supertype is an override, not another overload: the first (most specific) wins.
                if (jm != null && out.stream().noneMatch(o -> o.desc().equals(jm.desc()))) out.add(jm);
            }
            m.get().superclass().ifPresent(s -> todo.add(s.asInternalName()));
            m.get().interfaces().forEach(s -> todo.add(s.asInternalName()));
        }
        return out;
    }

    /** The class's type parameters by name (`E` for `List<E>`), from its `Signature` attribute. */
    private static List<String> typeParams(ClassModel cm) {
        return cm.findAttribute(Attributes.signature()).map(a -> ClassSignature.parseFrom(a.signature().stringValue()).typeParameters().stream().map(Signature.TypeParam::identifier).toList()).orElse(List.of());
    }

    /** Does the signature mention one of the class's type parameters anywhere inside it? */
    private static boolean mentions(Signature s, List<String> tps) {
        return switch (s) {
            case Signature.TypeVarSig tv -> tps.contains(tv.identifier());
            case Signature.ArrayTypeSig at -> mentions(at.componentSignature(), tps);
            case Signature.ClassTypeSig ct -> ct.typeArgs().stream().anyMatch(a -> a instanceof Signature.TypeArg.Bounded b && mentions(b.boundType(), tps))
                    || ct.outerType().map(o -> mentions(o, tps)).orElse(false);
            default -> false;
        };
    }

    private Method describe(String owner, boolean iface, MethodModel mm, ClassModel cm) {
        String desc = mm.methodType().stringValue();
        MethodTypeDescSplit s = MethodTypeDescSplit.of(desc);
        List<Ty> params = new ArrayList<>();
        String conflict = null;
        Map<String, String> notes = annotationNullness(mm);          // "return" / "param N" -> nullable | nonnull | conflict
        for (int k = 0; k < s.params.size(); k++) {
            Contract c = merge(contracts.get(key(owner, mm.methodName().stringValue(), desc, "param " + k)), notes.get("param " + k));
            if (c != null && c.nullness.equals("conflict")) { conflict = "parameter " + (k + 1) + " of `" + mm.methodName().stringValue() + "`: " + c.where; c = new Contract("nullable", c.where); }
            Ty t = ofDescriptor(s.params.get(k), c != null && c.nullness.equals("nullable"));
            if (t == null) return null;                 // not expressible yet: the method does not exist for the prototype
            params.add(t);
        }
        Contract rc = merge(contracts.get(key(owner, mm.methodName().stringValue(), desc, "return")), notes.get("return"));
        if (rc != null && rc.nullness.equals("conflict")) { conflict = "the result of `" + mm.methodName().stringValue() + "`: " + rc.where; rc = new Contract("nullable", rc.where); }
        Ty ret = ofDescriptor(s.ret, rc == null || rc.nullness.equals("nullable"));    // an unannotated Java reference is `?T`
        if (ret == null) return null;
        // Which parameters and result have the type of a class type parameter, by index: `Map<K, V>.put(K, V)` is [0, 1] and `V`.
        List<Integer> vars = new ArrayList<>();
        for (int k = 0; k < params.size(); k++) vars.add(-1);
        int retVar = -1;
        List<String> tps = typeParams(cm);
        Optional<SignatureAttribute> sig = mm.findAttribute(Attributes.signature());
        if (!tps.isEmpty() && sig.isPresent() && !mm.flags().has(AccessFlag.STATIC)) {
            MethodSignature ms = MethodSignature.parseFrom(sig.get().signature().stringValue());
            if (ms.arguments().size() == params.size())
                for (int k = 0; k < params.size(); k++) {
                    Signature a = ms.arguments().get(k);
                    if (a instanceof Signature.TypeVarSig tv) vars.set(k, tps.indexOf(tv.identifier()));
                    else if (mentions(a, tps)) vars.set(k, -2);
                }
            if (ms.result() instanceof Signature.TypeVarSig tv) retVar = tps.indexOf(tv.identifier());
        }
        return new Method(owner, iface, mm.methodName().stringValue(), desc, mm.flags().has(AccessFlag.STATIC), params, ret,
                rc != null && rc.nullness.equals("nonnull") && ret instanceof Ty.Ref, List.copyOf(vars), retVar, conflict);
    }

    /** Annotation names that mean a nullness, by simple name: JSpecify, JetBrains, javax, jakarta, Checker Framework, Android and the fixtures'. */
    private static String nullnessOf(String descriptor) {
        String n = descriptor.substring(descriptor.lastIndexOf('/') + 1, descriptor.length() - 1);
        n = n.substring(n.lastIndexOf('$') + 1);
        return switch (n) { case "NonNull", "NotNull", "Nonnull" -> "nonnull"; case "Nullable", "CheckForNull" -> "nullable"; default -> null; };
    }

    private static String join(String old, String now) { return old == null || old.equals(now) ? now : "conflict"; }

    /** What the class file's annotations say about the result and each parameter of `mm` (declaration and type annotations, not on type arguments or array elements). */
    private static Map<String, String> annotationNullness(MethodModel mm) {
        Map<String, String> out = new HashMap<>();
        java.util.function.BiConsumer<String, String> add = (target, nullness) -> { if (nullness != null) out.merge(target, nullness, JavaIndex::join); };
        for (var a : mm.findAttributes(Attributes.runtimeVisibleAnnotations())) for (Annotation an : a.annotations()) add.accept("return", nullnessOf(an.className().stringValue()));
        for (var a : mm.findAttributes(Attributes.runtimeInvisibleAnnotations())) for (Annotation an : a.annotations()) add.accept("return", nullnessOf(an.className().stringValue()));
        for (var a : mm.findAttributes(Attributes.runtimeVisibleParameterAnnotations()))
            for (int k = 0; k < a.parameterAnnotations().size(); k++) for (Annotation an : a.parameterAnnotations().get(k)) add.accept("param " + k, nullnessOf(an.className().stringValue()));
        for (var a : mm.findAttributes(Attributes.runtimeInvisibleParameterAnnotations()))
            for (int k = 0; k < a.parameterAnnotations().size(); k++) for (Annotation an : a.parameterAnnotations().get(k)) add.accept("param " + k, nullnessOf(an.className().stringValue()));
        List<TypeAnnotation> types = new ArrayList<>();
        for (var a : mm.findAttributes(Attributes.runtimeVisibleTypeAnnotations())) types.addAll(a.annotations());
        for (var a : mm.findAttributes(Attributes.runtimeInvisibleTypeAnnotations())) types.addAll(a.annotations());
        for (TypeAnnotation t : types) {
            if (!t.targetPath().isEmpty()) continue;                 // `List<@Nullable String>`, `String @Nullable []`: the paths of roadmap item 18
            String n = nullnessOf(t.annotation().className().stringValue());
            if (t.targetInfo().targetType() == TypeAnnotation.TargetType.METHOD_RETURN) add.accept("return", n);
            else if (t.targetInfo() instanceof TypeAnnotation.FormalParameterTarget f) add.accept("param " + f.formalParameterIndex(), n);
        }
        return out;
    }

    /** A stub and the annotations of the class file agree or one is silent; when they disagree it is a conflict (U0401), reported where the member is used. */
    private static Contract merge(Contract stub, String annotation) {
        if (annotation == null) return stub;
        if (annotation.equals("conflict")) return new Contract("conflict", "it is annotated both `@NonNull` and `@Nullable`");
        if (stub == null) return new Contract(annotation, "annotation");
        if (stub.nullness.equals(annotation)) return stub;
        return new Contract("conflict", "the stub (" + stub.where + ") says " + stub.nullness + " and the class file says " + annotation);
    }

    private static String key(String owner, String name, String desc, String target) { return owner + "#" + name + "#" + desc + "#" + target; }

    private record MethodTypeDescSplit(List<String> params, String ret) {
        static MethodTypeDescSplit of(String d) {
            List<String> ps = new ArrayList<>();
            int k = 1;
            while (d.charAt(k) != ')') {
                int s = k;
                while (d.charAt(k) == '[') k++;
                k = d.charAt(k) == 'L' ? d.indexOf(';', k) + 1 : k + 1;
                ps.add(d.substring(s, k));
            }
            return new MethodTypeDescSplit(ps, d.substring(k + 1));
        }
    }

    // --- stubs (the ADR 0008 format, without type paths, versions or annotations) ------------------------------------

    public void addStub(Path file) throws IOException { addStub(file.getFileName().toString(), Files.readAllLines(file)); }

    public void addStub(String name, List<String> lines) {
        String owner = null, member = null, desc = null;
        boolean header = false;
        for (int n = 0; n < lines.size(); n++) {
            String raw = lines.get(n);
            String line = (raw.contains("#") ? raw.substring(0, raw.indexOf('#')) : raw).stripTrailing();
            if (line.isBlank()) continue;
            String where = name + ":" + (n + 1), t = line.strip();
            int indent = line.length() - line.stripLeading().length();
            if (indent == 0 && t.equals("stubs 1")) header = true;
            else if (indent == 0 && t.startsWith("library ")) { /* coordinates and versions are not checked by the prototype */ }
            else if (indent == 0 && t.startsWith("class ")) { owner = t.substring(6).trim().replace('.', '/'); member = null; }
            else if (indent == 2 && t.startsWith("fn ") && owner != null) {
                String[] p = t.split(" +");
                if (p.length != 3) { stubError("U0403", where, "expected `fn name descriptor`"); member = null; continue; }
                member = p[1]; desc = p[2];
                Optional<ClassModel> cm = find(owner);
                boolean exists = cm.isPresent() && cm.get().methods().stream().anyMatch(m -> m.methodName().stringValue().equals(p[1]) && m.methodType().stringValue().equals(p[2]));
                if (!exists) { stubError("U0402", where, "`" + owner.replace('/', '.') + "` has no method `" + p[1] + "` with descriptor `" + p[2] + "`"); member = null; }
            } else if (indent == 4 && member != null) {
                String[] p = t.split(" +");
                String target = p[0].equals("return") && p.length == 2 ? "return" : p[0].equals("param") && p.length == 3 ? "param " + p[1] : null;
                String value = p.length >= 2 ? p[p.length - 1] : "";
                if (target == null || !(value.equals("nullable") || value.equals("nonnull"))) { stubError("U0403", where, "expected `return nullable|nonnull` or `param N nullable|nonnull`"); continue; }
                String k = key(owner, member, desc, target);
                Contract old = contracts.get(k);
                if (old != null && !old.nullness.equals(value)) { stubError("U0401", where, "two stubs disagree: " + old.where + " says " + old.nullness + ", " + where + " says " + value); continue; }
                contracts.putIfAbsent(k, new Contract(value, where));
            } else stubError("U0403", where, "unexpected line");
        }
        if (!header) stubError("U0403", name, "the file does not start with `stubs 1`");
        classes.clear();     // methods are described lazily, with the contracts known now
    }

    private void stubError(String code, String where, String msg) { diags.add(new Diag(code, 0, 0, where + ": " + msg, null)); }
}
