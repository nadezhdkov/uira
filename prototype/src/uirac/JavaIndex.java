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
                         List<Integer> paramVars, int retVar, String conflict, boolean varargs) {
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

    /** A public Java field as the compiler sees it: a reference is `?T` unless a contract says non-null, and then each read is checked. */
    public record Field(String owner, String name, String desc, boolean isStatic, Ty ty, boolean checked, String conflict, boolean isFinal) {}

    /** What a stub or an annotation says about one place; `override` (stubs only) settles a disagreement with the class file. */
    private record Contract(String nullness, String where, boolean override) {
        Contract(String nullness, String where) { this(nullness, where, false); }
    }

    /** The merged contract at a target with its type path (`return`, `return<0>`, `param 1<0>`, `type`). */
    private interface Said { Contract at(String target); }

    private final List<Path> roots = new ArrayList<>();       // folders/jars: <root>/<internal name>.class
    private final List<FileSystem> open = new ArrayList<>();
    private Path modules;                                     // /modules of a runtime image
    private Path packages;                                    // /packages
    private final Map<String, Optional<ClassModel>> classes = new HashMap<>();
    /** key: owner#name#desc#target, target is `return`, `param N` or `type` (a field), followed by its type path */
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

    public boolean isAbstract(String internalName) { return find(internalName).map(m -> m.flags().has(AccessFlag.ABSTRACT)).orElse(false); }

    public boolean isFinal(String internalName) { return find(internalName).map(m -> m.flags().has(AccessFlag.FINAL)).orElse(false); }

    /** An enum, an annotation, a record or an interface: a class the program cannot extend. */
    public boolean isSpecialKind(String internalName) {
        return find(internalName).map(m -> m.flags().has(AccessFlag.ENUM) || m.flags().has(AccessFlag.ANNOTATION) || m.flags().has(AccessFlag.INTERFACE)
                || m.superclass().map(x -> x.asInternalName().equals("java/lang/Record")).orElse(false)).orElse(false);
    }

    public Optional<String> superclassOf(String internalName) { return find(internalName).flatMap(m -> m.superclass().map(x -> x.asInternalName())); }

    /** Does a subclass in another package have a constructor to call: a public or a protected one? */
    public boolean hasSubclassConstructor(String internalName) {
        return find(internalName).map(m -> m.methods().stream().anyMatch(mm -> mm.methodName().stringValue().equals("<init>")
                && (mm.flags().has(AccessFlag.PUBLIC) || mm.flags().has(AccessFlag.PROTECTED)))).orElse(false);
    }

    /** The Java interfaces a class declares itself (not those of its superclasses). */
    public List<String> directInterfaces(String internalName) {
        return find(internalName).map(m -> m.interfaces().stream().map(x -> x.asInternalName()).toList()).orElse(List.of());
    }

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

    /** Is class or interface `a` the same as `b`, a subclass or an implementation of it (any depth), or is `b` `Object`? Only what the classpath knows. */
    public boolean subtype(String a, String b) {
        if (a.equals(b) || b.equals("java/lang/Object")) return true;
        Set<String> seen = new HashSet<>();
        Deque<String> todo = new ArrayDeque<>(List.of(a));
        while (!todo.isEmpty()) {
            String c = todo.pop();
            if (!seen.add(c)) continue;
            Optional<ClassModel> m = find(c);
            if (m.isEmpty()) continue;
            m.get().superclass().ifPresent(s -> todo.add(s.asInternalName()));
            m.get().interfaces().forEach(s -> todo.add(s.asInternalName()));
        }
        return seen.contains(b);
    }

    /** Every interface `iface` extends, directly or not (not `iface` itself). */
    public Set<String> superInterfaces(String iface) {
        Set<String> out = new LinkedHashSet<>();
        Deque<String> todo = new ArrayDeque<>(List.of(iface));
        while (!todo.isEmpty()) {
            Optional<ClassModel> m = find(todo.pop());
            if (m.isEmpty()) continue;
            for (var s : m.get().interfaces()) if (out.add(s.asInternalName())) todo.add(s.asInternalName());
        }
        return out;
    }

    /**
     * A public instance method an interface declares (abstract or default), with the interface that declares it. `method` is null when the prototype
     * cannot express it; `methodGeneric` when it has type parameters of its own (`<T> T get()`) or mentions its interface's (`T get()`);
     * `ownTypeParams` only the first; `nestedVars` when a parameter or the result builds a type from the interface's type parameters (`List<T> items()`).
     */
    public record IfaceMethod(Method method, boolean isAbstract, boolean methodGeneric, String declaring, String name, String desc, boolean ownTypeParams, boolean nestedVars, boolean isFinal) {}

    /**
     * Every public instance method of the interface `iface` and of its superinterfaces, one entry per declaration (the same name and descriptor
     * declared twice appears twice), without the `Object` methods an interface may redeclare (`equals`, `hashCode`, `toString`).
     */
    public List<IfaceMethod> interfaceMethods(String iface) {
        List<IfaceMethod> out = new ArrayList<>();
        Set<String> all = new LinkedHashSet<>(List.of(iface));
        all.addAll(superInterfaces(iface));
        for (String c : all) {
            Optional<ClassModel> m = find(c);
            if (m.isEmpty()) continue;
            for (MethodModel mm : m.get().methods()) {
                if (mm.flags().has(AccessFlag.STATIC) || !mm.flags().has(AccessFlag.PUBLIC) || mm.methodName().stringValue().startsWith("<")) continue;
                String name = mm.methodName().stringValue(), desc = mm.methodType().stringValue();
                String key = name + desc;
                if (key.equals("equals(Ljava/lang/Object;)Z") || key.equals("hashCode()I") || key.equals("toString()Ljava/lang/String;")) continue;
                List<String> tps = typeParams(m.get());          // the class's own type parameters: any mention, nested ones too (`List<T> items()`), makes the method generic
                Optional<MethodSignature> msg = mm.findAttribute(Attributes.signature()).map(a -> MethodSignature.parseFrom(a.signature().stringValue()));
                boolean own = msg.map(ms -> !ms.typeParameters().isEmpty()).orElse(false);
                boolean generic = own || msg.map(ms -> !tps.isEmpty() && (mentions(ms.result(), tps) || ms.arguments().stream().anyMatch(x -> mentions(x, tps)))).orElse(false);
                boolean nested = msg.map(ms -> !tps.isEmpty() && (nestedMention(ms.result(), tps) || ms.arguments().stream().anyMatch(x -> nestedMention(x, tps)))).orElse(false);
                out.add(new IfaceMethod(describe(c, true, mm, m.get()), mm.flags().has(AccessFlag.ABSTRACT), generic, c, name, desc, own, nested, false));
            }
        }
        return out;
    }

    /**
     * Every instance method a subclass in another package can override or must implement, declared by the class `cls` and its superclasses up to
     * (not including) `Object`: public or protected, not static, not a constructor, one entry per declaration. The `Object` methods are left out.
     */
    public List<IfaceMethod> classMethods(String cls) {
        List<IfaceMethod> out = new ArrayList<>();
        for (String c = cls; c != null && !c.equals("java/lang/Object"); c = superclassOf(c).orElse(null)) {
            Optional<ClassModel> m = find(c);
            if (m.isEmpty()) break;
            for (MethodModel mm : m.get().methods()) {
                boolean vis = mm.flags().has(AccessFlag.PUBLIC) || mm.flags().has(AccessFlag.PROTECTED);
                if (mm.flags().has(AccessFlag.STATIC) || !vis || mm.flags().has(AccessFlag.BRIDGE) || mm.methodName().stringValue().startsWith("<")) continue;
                String name = mm.methodName().stringValue(), desc = mm.methodType().stringValue();
                String key = name + desc;
                if (key.equals("equals(Ljava/lang/Object;)Z") || key.equals("hashCode()I") || key.equals("toString()Ljava/lang/String;")) continue;
                List<String> tps = typeParams(m.get());
                Optional<MethodSignature> msg = mm.findAttribute(Attributes.signature()).map(a -> MethodSignature.parseFrom(a.signature().stringValue()));
                boolean own = msg.map(ms -> !ms.typeParameters().isEmpty()).orElse(false);
                boolean generic = own || msg.map(ms -> !tps.isEmpty() && (mentions(ms.result(), tps) || ms.arguments().stream().anyMatch(x -> mentions(x, tps)))).orElse(false);
                boolean nested = msg.map(ms -> !tps.isEmpty() && (nestedMention(ms.result(), tps) || ms.arguments().stream().anyMatch(x -> nestedMention(x, tps)))).orElse(false);
                out.add(new IfaceMethod(describe(c, false, mm, m.get()), mm.flags().has(AccessFlag.ABSTRACT), generic, c, name, desc, own, nested, mm.flags().has(AccessFlag.FINAL)));
            }
        }
        return out;
    }

    /** Methods called `name` visible on `owner`: its own, then its superclasses and interfaces. */
    public List<Method> methods(String owner, String name) { return methods(owner, name, false); }

    /** As above; `protectedToo` also reads protected methods (the constructors a subclass calls with `super(...)`). */
    public List<Method> methods(String owner, String name, boolean protectedToo) {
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
                if (!mm.methodName().stringValue().equals(name) || !(mm.flags().has(AccessFlag.PUBLIC) || protectedToo && mm.flags().has(AccessFlag.PROTECTED))) continue;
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

    /**
     * The public field `name` visible on `owner` (its own, then its superclasses' and interfaces'), or empty. A reference is `?T`: Java can
     * change a field at any time. A contract that says non-null makes it `T`, checked at every read; a `static final` constant (a
     * `ConstantValue`) is never null. Empty also when its type is not expressible yet (arrays, `char`, ...).
     */
    public Optional<Field> field(String owner, String name) {
        Optional<Map.Entry<String, FieldModel>> found = resolveField(owner, name, new HashSet<>());
        if (found.isEmpty()) return Optional.empty();
        String c = found.get().getKey();
        FieldModel fm = found.get().getValue();
        if (!fm.flags().has(AccessFlag.PUBLIC)) return Optional.empty();
        String desc = fm.fieldType().stringValue();
        Merged said = new Merged(c, name, desc, annotationNullness(fm));
        boolean constant = fm.flags().has(AccessFlag.STATIC) && fm.flags().has(AccessFlag.FINAL) && fm.findAttribute(Attributes.constantValue()).isPresent();
        Signature sig = fm.findAttribute(Attributes.signature()).map(a -> Signature.parseFrom(a.signature().stringValue())).orElse(null);
        Ty t = typeAt(sig, desc, "type", !constant, said);
        if (t == null) return Optional.empty();
        Contract top = said.at("type");
        boolean checked = t instanceof Ty.Ref r && !r.nullable() && !constant && top != null;
        return Optional.of(new Field(c, name, desc, fm.flags().has(AccessFlag.STATIC), t, checked, said.conflict, fm.flags().has(AccessFlag.FINAL)));
    }

    /**
     * The field the JVM resolves for `c.name` (JVMS 5.4.3.2): one `c` declares, else the one found in its direct superinterfaces, each
     * searched with its own superinterfaces first, else the one of its superclass. The emitted `getstatic`/`getfield` names `c`, so the
     * compiler must type the same field the JVM will read. A non-public field found first is returned too: it hides the others.
     */
    private Optional<Map.Entry<String, FieldModel>> resolveField(String c, String name, Set<String> seen) {
        if (!seen.add(c)) return Optional.empty();
        Optional<ClassModel> m = find(c);
        if (m.isEmpty()) return Optional.empty();
        for (FieldModel fm : m.get().fields()) if (fm.fieldName().stringValue().equals(name)) return Optional.of(Map.entry(c, fm));
        for (var i : m.get().interfaces()) {
            Optional<Map.Entry<String, FieldModel>> r = resolveField(i.asInternalName(), name, seen);
            if (r.isPresent()) return r;
        }
        return m.get().superclass().flatMap(sc -> resolveField(sc.asInternalName(), name, seen));
    }

    /** The class's type parameters by name (`E` for `List<E>`), from its `Signature` attribute. */
    private static List<String> typeParams(ClassModel cm) {
        return cm.findAttribute(Attributes.signature()).map(a -> ClassSignature.parseFrom(a.signature().stringValue()).typeParameters().stream().map(Signature.TypeParam::identifier).toList()).orElse(List.of());
    }

    /** Is `cls` a member class that is not static (`Outer.Inner` that needs an `Outer` instance to be built)? Its constructor has a hidden first parameter. */
    public boolean isInnerInstance(String cls) {
        return find(cls).flatMap(m -> m.findAttribute(Attributes.innerClasses())).map(a -> a.classes().stream().anyMatch(ic ->
                ic.innerClass().asInternalName().equals(cls) && ic.outerClass().isPresent() && !ic.flags().contains(AccessFlag.STATIC))).orElse(false);
    }

    /**
     * The bounds of each type parameter of `cls`, as class names (`T extends Number` is [`java/lang/Number`]); empty for an unbounded one. A bound that is
     * another type variable (`U extends T`) or a parameterised type (`Comparable<String>`) is reported as null: the prototype cannot check it.
     */
    public List<List<String>> typeParamBounds(String cls) {
        return find(cls).flatMap(m -> m.findAttribute(Attributes.signature())).map(a -> {
            List<List<String>> out = new ArrayList<>();
            for (Signature.TypeParam tp : ClassSignature.parseFrom(a.signature().stringValue()).typeParameters()) {
                List<String> bounds = new ArrayList<>();
                List<Signature.RefTypeSig> all = new ArrayList<>();
                tp.classBound().ifPresent(all::add);
                all.addAll(tp.interfaceBounds());
                for (Signature.RefTypeSig b : all) {
                    if (b instanceof Signature.ClassTypeSig ct && ct.typeArgs().isEmpty() && ct.outerType().isEmpty()) { if (!ct.className().equals("java/lang/Object")) bounds.add(ct.className()); }
                    else bounds.add(null);
                }
                out.add(bounds);
            }
            return out;
        }).orElse(List.of());
    }

    /** How many type parameters the class declares (`Function<T, R>` is 2), 0 when it is not generic or not found. */
    public int typeParamCount(String cls) { return find(cls).map(m -> typeParams(m).size()).orElse(0); }

    /** Does the signature build a type from the class's type parameters (`List<T>`, `T[]`), as opposed to being one (`T`) or not mentioning them? */
    private static boolean nestedMention(Signature s, List<String> tps) { return !(s instanceof Signature.TypeVarSig) && mentions(s, tps); }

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

    /** The contracts of one member, stubs merged with the class file's annotations; a conflict is remembered (the last one found) and read as nullable. */
    private final class Merged implements Said {
        final String owner, name, desc;
        final Map<String, String> notes;
        String conflict;
        Merged(String owner, String name, String desc, Map<String, String> notes) { this.owner = owner; this.name = name; this.desc = desc; this.notes = notes; }
        @Override public Contract at(String target) {
            Contract c = merge(contracts.get(key(owner, name, desc, target)), notes.get(target));
            if (c == null || !c.nullness.equals("conflict")) return c;
            conflict = describeTarget(target, name) + ": " + c.where;
            return new Contract("nullable", c.where);
        }
    }

    private static String describeTarget(String target, String name) {
        int cut = target.indexOf('<') < 0 ? target.indexOf('[') : target.indexOf('[') < 0 ? target.indexOf('<') : Math.min(target.indexOf('<'), target.indexOf('['));
        String base = cut < 0 ? target : target.substring(0, cut), path = cut < 0 ? "" : " at the type path `" + target.substring(cut) + "`";
        if (base.equals("return")) return "the result of `" + name + "`" + path;
        if (base.equals("type")) return "the field `" + name + "`" + path;
        return "parameter " + (Integer.parseInt(base.substring(6)) + 1) + " of `" + name + "`" + path;
    }

    /**
     * The Uira type at `target` (`return`, `param N`, `type`): the erased descriptor, with the type arguments of the generic signature when
     * every one of them is an exact class type (`List<String>` is `MutList[String]`). A wildcard, a type variable or an array inside it keeps
     * the raw type, as before. A type argument is non-null unless a contract on its path says nullable: Uira reads it as `T` and checks each read.
     */
    static Ty typeAt(Signature sig, String desc, String target, boolean nullableByDefault, Said said) {
        Contract top = said.at(target);
        boolean nullable = top == null ? nullableByDefault : !top.nullness.equals("nonnull");
        if (desc.charAt(0) == '[') return arrayType(desc, target, nullable, said);
        Ty raw = ofDescriptor(desc, nullable);
        if (raw instanceof Ty.Ref r && sig instanceof Signature.ClassTypeSig ct && ct.outerType().isEmpty() && !ct.typeArgs().isEmpty()) {
            List<Ty> args = typeArgs(ct, target, said);
            if (args != null) return new Ty.Ref(r.cls(), nullable, args, false);
        }
        return raw;
    }

    /**
     * A Java array as `Array[T]`: `int[]`, `long[]` and `boolean[]` hold `Int`, `Long` and `Bool`; `Integer[]`, `Long[]` and `Boolean[]` hold them boxed
     * (a null element panics before unboxing); a class array holds `T`, or `?T` when a contract on the path `[]` says nullable. Elements are checked
     * as they are read. `byte`, `char`, `short`, `float` and `double` elements are not expressible yet: null, and the member does not exist for the prototype.
     */
    private static Ty arrayType(String desc, String target, boolean nullable, Said said) {
        String comp = desc.substring(1);
        String elemTarget = target + "[]";
        Contract c = said.at(elemTarget);
        boolean elemNullable = c != null && !c.nullness.equals("nonnull");
        Ty elem = switch (comp.charAt(0)) {
            case 'I' -> Ty.Prim.INT;
            case 'J' -> Ty.Prim.LONG;
            case 'Z' -> Ty.Prim.BOOL;
            case 'L' -> {
                String cls = comp.substring(1, comp.length() - 1);
                Ty prim = switch (cls) { case "java/lang/Integer" -> Ty.Prim.INT; case "java/lang/Long" -> Ty.Prim.LONG; case "java/lang/Boolean" -> Ty.Prim.BOOL; default -> null; };
                yield prim != null ? (elemNullable ? null : prim) : new Ty.Ref(cls, elemNullable);       // `?Int` elements are not expressible
            }
            case '[' -> arrayType(comp, elemTarget, elemNullable, said);
            default -> null;
        };
        return elem == null ? null : new Ty.Ref(desc, nullable, List.of(elem), false);
    }

    private static List<Ty> typeArgs(Signature.ClassTypeSig ct, String target, Said said) {
        List<Ty> args = new ArrayList<>();
        for (int i = 0; i < ct.typeArgs().size(); i++) {
            Ty a = typeArg(ct.typeArgs().get(i), target + "<" + i + ">", said);
            if (a == null) return null;
            args.add(a);
        }
        return List.copyOf(args);
    }

    /** A type argument Uira can hold: an exact class type; `Integer`, `Long` and `Boolean` are `Int`, `Long` and `Bool` (never null). Null otherwise. */
    private static Ty typeArg(Signature.TypeArg a, String target, Said said) {
        if (!(a instanceof Signature.TypeArg.Bounded b) || b.wildcardIndicator() != Signature.TypeArg.Bounded.WildcardIndicator.NONE
                || !(b.boundType() instanceof Signature.ClassTypeSig ct) || ct.outerType().isPresent()) return null;
        Contract c = said.at(target);
        boolean nullable = c != null && !c.nullness.equals("nonnull");
        Ty prim = switch (ct.className()) { case "java/lang/Integer" -> Ty.Prim.INT; case "java/lang/Long" -> Ty.Prim.LONG; case "java/lang/Boolean" -> Ty.Prim.BOOL; default -> null; };
        if (prim != null) return nullable ? null : prim;            // `?Int` is not a type argument yet
        if (ct.typeArgs().isEmpty()) return new Ty.Ref(ct.className(), nullable);
        List<Ty> args = typeArgs(ct, target, said);
        return args == null ? null : new Ty.Ref(ct.className(), nullable, args, false);
    }

    private Method describe(String owner, boolean iface, MethodModel mm, ClassModel cm) {
        String desc = mm.methodType().stringValue(), name = mm.methodName().stringValue();
        MethodTypeDescSplit s = MethodTypeDescSplit.of(desc);
        Optional<SignatureAttribute> sigAttr = mm.findAttribute(Attributes.signature());
        MethodSignature msig = sigAttr.map(a -> MethodSignature.parseFrom(a.signature().stringValue())).orElse(null);
        if (msig != null && msig.arguments().size() != s.params.size()) {                      // synthetic parameters (inner classes, enums): the erasure only
            if (name.equals("<init>") && !typeParams(cm).isEmpty()) return null;               // but a generic class's constructor would lose its type variables: not expressible
            msig = null;
        }
        if (msig != null && !msig.typeParameters().isEmpty()) {
            // A type parameter of the method that two parameters mention (`<U> put(C<U> dst, U v)`, `<T> copy(List<? super T>, List<? extends T>)`) is the link that
            // makes the call safe; erased to `Object` and raw types it is lost, so such a method is not expressible yet. One parameter alone (`<T> sort(List<T>)`) is safe.
            List<String> mtps = msig.typeParameters().stream().map(Signature.TypeParam::identifier).toList();
            for (Signature.TypeParam mp : msig.typeParameters()) {
                List<String> one = List.of(mp.identifier());
                if (msig.arguments().stream().filter(a -> mentions(a, one)).count() > 1) return null;
                List<Signature.RefTypeSig> bs = new ArrayList<>();
                mp.classBound().ifPresent(bs::add);
                bs.addAll(mp.interfaceBounds());
                bs.removeIf(b -> b instanceof Signature.ClassTypeSig ct && ct.className().equals("java/lang/Object") && ct.typeArgs().isEmpty());
                // `<V extends U>`: the link goes through the bound.
                List<String> others = mtps.stream().filter(x -> !x.equals(mp.identifier())).toList();
                if (bs.stream().anyMatch(b -> mentions(b, others))) return null;
                // `<U extends Number> f(C<U>)`: erased to a raw `C`, the bound that the argument must satisfy is lost (a self-bound such as `T extends Comparable<? super T>` is the usual `sort(List<T>)`).
                boolean nested = msig.arguments().stream().anyMatch(a -> !(a instanceof Signature.TypeVarSig) && mentions(a, one));
                if (nested && bs.stream().anyMatch(b -> !mentions(b, one))) return null;
            }
        }
        if (msig != null && !typeParams(cm).isEmpty())            // `<U extends T> C(U v)`: a type parameter of the method bounded by one of the class's would be read as `Object`
            for (Signature.TypeParam mp : msig.typeParameters()) {
                List<Signature.RefTypeSig> bs = new ArrayList<>();
                mp.classBound().ifPresent(bs::add);
                bs.addAll(mp.interfaceBounds());
                if (bs.stream().anyMatch(b -> mentions(b, typeParams(cm)))) return null;
            }
        List<Ty> params = new ArrayList<>();
        Merged said = new Merged(owner, name, desc, annotationNullness(mm));
        for (int k = 0; k < s.params.size(); k++) {
            Ty t = typeAt(msig == null ? null : msig.arguments().get(k), s.params.get(k), "param " + k, false, said);
            if (t == null) return null;                 // not expressible yet: the method does not exist for the prototype
            params.add(t);
        }
        Ty ret = typeAt(msig == null ? null : msig.result(), s.ret, "return", true, said);    // an unannotated Java reference is `?T`
        if (ret == null) return null;
        Contract rc = said.at("return");
        String conflict = said.conflict;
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
                rc != null && rc.nullness.equals("nonnull") && ret instanceof Ty.Ref, List.copyOf(vars), retVar, conflict, mm.flags().has(AccessFlag.VARARGS));
    }

    /** Annotation names that mean a nullness, by simple name: JSpecify, JetBrains, javax, jakarta, Checker Framework, Android and the fixtures'. */
    private static String nullnessOf(String descriptor) {
        String n = descriptor.substring(descriptor.lastIndexOf('/') + 1, descriptor.length() - 1);
        n = n.substring(n.lastIndexOf('$') + 1);
        return switch (n) { case "NonNull", "NotNull", "Nonnull" -> "nonnull"; case "Nullable", "CheckForNull" -> "nullable"; default -> null; };
    }

    private static String join(String old, String now) { return old == null || old.equals(now) ? now : "conflict"; }

    /** A type annotation's path as a stub writes it (`<0>`, `[]`, `?`), or null when it goes through an owner type (`Outer.@A Inner`), which stubs cannot address. */
    private static String pathOf(List<TypeAnnotation.TypePathComponent> path) {
        StringBuilder b = new StringBuilder();
        for (TypeAnnotation.TypePathComponent c : path)
            switch (c.typePathKind()) {
                case TYPE_ARGUMENT -> b.append('<').append(c.typeArgumentIndex()).append('>');
                case ARRAY -> b.append("[]");
                case WILDCARD -> b.append('?');
                default -> { return null; }
            }
        return b.toString();
    }

    /** What the class file's annotations say about a field: on the declaration and on its type, with type paths. */
    private static Map<String, String> annotationNullness(FieldModel fm) {
        Map<String, String> out = new HashMap<>();
        java.util.function.BiConsumer<String, String> add = (target, nullness) -> { if (nullness != null) out.merge(target, nullness, JavaIndex::join); };
        for (var a : fm.findAttributes(Attributes.runtimeVisibleAnnotations())) for (Annotation an : a.annotations()) add.accept("type", nullnessOf(an.className().stringValue()));
        for (var a : fm.findAttributes(Attributes.runtimeInvisibleAnnotations())) for (Annotation an : a.annotations()) add.accept("type", nullnessOf(an.className().stringValue()));
        List<TypeAnnotation> types = new ArrayList<>();
        for (var a : fm.findAttributes(Attributes.runtimeVisibleTypeAnnotations())) types.addAll(a.annotations());
        for (var a : fm.findAttributes(Attributes.runtimeInvisibleTypeAnnotations())) types.addAll(a.annotations());
        for (TypeAnnotation t : types) {
            String path = pathOf(t.targetPath());
            if (path != null && t.targetInfo().targetType() == TypeAnnotation.TargetType.FIELD) add.accept("type" + path, nullnessOf(t.annotation().className().stringValue()));
        }
        return out;
    }

    /** What the class file's annotations say about the result and each parameter of `mm`: declaration annotations, and type annotations with their type paths. */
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
            String path = pathOf(t.targetPath());                   // `List<@Nullable String>` is `return<0>`
            if (path == null) continue;
            String n = nullnessOf(t.annotation().className().stringValue());
            if (t.targetInfo().targetType() == TypeAnnotation.TargetType.METHOD_RETURN) add.accept("return" + path, n);
            else if (t.targetInfo() instanceof TypeAnnotation.FormalParameterTarget f) add.accept("param " + f.formalParameterIndex() + path, n);
        }
        return out;
    }

    /** A stub and the annotations of the class file agree or one is silent; when they disagree it is a conflict (U0401), reported where the member is used. */
    private static Contract merge(Contract stub, String annotation) {
        if (annotation == null) return stub;
        if (annotation.equals("conflict")) return new Contract("conflict", "it is annotated both `@NonNull` and `@Nullable`");
        if (stub == null) return new Contract(annotation, "annotation");
        if (stub.nullness.equals(annotation) || stub.override) return stub;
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

    // --- stubs (the ADR 0008 format, without versions) -----------------------------------------------------------------

    public void addStub(Path file) throws IOException { addStub(file.getFileName().toString(), Files.readAllLines(file)); }

    /** `return`, `param N` or `type`, a type path of `<i>`, `[]` and `?` steps, the nullness, and `override`. Indices have at most 4 digits and no leading zero, so one place has one spelling (`<00>` is U0403). */
    private static final java.util.regex.Pattern CONTRACT = java.util.regex.Pattern.compile("(return|param (0|[1-9]\\d{0,3})|type)((?:<(?:0|[1-9]\\d{0,3})>|\\[\\]|\\?)*) (nullable|nonnull)( override)?");
    private static final java.util.regex.Pattern STEP = java.util.regex.Pattern.compile("<(\\d+)>|\\[\\]|\\?");
    private static final int MAX_STEPS = 16, MAX_LINE = 2000;

    public void addStub(String name, List<String> lines) {
        String owner = null, member = null, desc = null;
        boolean isField = false, header = false, skip = false;     // `skip`: the contracts of a member already reported
        Signature[] roots = null;                     // the member's generic types: [result or field type, param 0, param 1, ...]
        for (int n = 0; n < lines.size(); n++) {
            String raw = lines.get(n);
            String where = name + ":" + (n + 1);
            if (raw.length() > MAX_LINE) { stubError("U0403", where, "the line is longer than " + MAX_LINE + " characters"); continue; }
            String line = (raw.contains("#") ? raw.substring(0, raw.indexOf('#')) : raw).stripTrailing();
            if (line.isBlank()) continue;
            String t = line.strip();
            int indent = line.length() - line.stripLeading().length();
            if (indent == 0 && t.equals("stubs 1")) header = true;
            else if (indent == 0 && t.startsWith("library ")) { /* coordinates and versions are not checked by the prototype */ }
            else if (indent == 0 && t.startsWith("class ")) { owner = t.substring(6).trim().replace('.', '/'); member = null; skip = false; }
            else if (indent == 2 && (t.startsWith("fn ") || t.startsWith("field ")) && owner != null) {
                String[] p = t.split(" +");
                isField = p[0].equals("field");
                member = null;
                skip = true;
                if (p.length != 3) { stubError("U0403", where, "expected `" + p[0] + " name descriptor`"); continue; }
                roots = isField ? fieldRoots(owner, p[1], p[2]) : methodRoots(owner, p[1], p[2]);
                if (roots == null) {
                    stubError("U0402", where, "`" + owner.replace('/', '.') + "` has no " + (isField ? "field `" + p[1] + "` of type `" : p[1].equals("<init>") ? "constructor with descriptor `" : "method `" + p[1] + "` with descriptor `") + p[2] + "`");
                    continue;
                }
                member = p[1]; desc = p[2];
            } else if (indent == 4 && member == null && skip) { /* under a member that was already reported */ }
            else if (indent == 4 && member != null) {
                var m = CONTRACT.matcher(t);
                if (!m.matches()) { stubError("U0403", where, "expected `return`, `param N` or `type`, an optional type path (`<i>`, `[]`, `?`), `nullable` or `nonnull`, and optionally `override`"); continue; }
                String base = m.group(1), path = m.group(3), value = m.group(4);
                long steps = STEP.matcher(path).results().count();
                if (steps > MAX_STEPS) { stubError("U0403", where, "a type path has at most " + MAX_STEPS + " steps"); continue; }
                String reason = place(roots, isField, member, base, m.group(2), path);
                if (reason != null) { stubError("U0402", where, reason); continue; }
                String k = key(owner, member, desc, base + path);
                Contract old = contracts.get(k);
                if (old != null && !old.nullness.equals(value)) { stubError("U0401", where, "two stubs disagree: " + old.where + " says " + old.nullness + ", " + where + " says " + value); continue; }
                if (old == null || m.group(5) != null && !old.override) contracts.put(k, new Contract(value, where, m.group(5) != null));    // `override` in any of the stubs that agree counts, whatever their order
            } else stubError("U0403", where, "unexpected line");
        }
        if (!header) stubError("U0403", name, "the file does not start with `stubs 1`");
        classes.clear();     // methods are described lazily, with the contracts known now
    }

    private void stubError(String code, String where, String msg) { diags.add(new Diag(code, 0, 0, where + ": " + msg, null)); }

    /** The generic types of a method, `[result, param 0, ...]` (the erasure where there is no `Signature`, or it hides synthetic parameters), or null when there is no such method. */
    private Signature[] methodRoots(String owner, String name, String desc) {
        Optional<ClassModel> cm = find(owner);
        if (cm.isEmpty()) return null;
        for (MethodModel mm : cm.get().methods()) {
            if (!mm.methodName().stringValue().equals(name) || !mm.methodType().stringValue().equals(desc)) continue;
            MethodSignature erased = MethodSignature.parseFrom(desc);
            MethodSignature ms = mm.findAttribute(Attributes.signature()).map(a -> MethodSignature.parseFrom(a.signature().stringValue())).orElse(erased);
            if (ms.arguments().size() != erased.arguments().size()) ms = erased;
            Signature[] out = new Signature[ms.arguments().size() + 1];
            out[0] = ms.result();
            for (int k = 0; k < ms.arguments().size(); k++) out[k + 1] = ms.arguments().get(k);
            return out;
        }
        return null;
    }

    private Signature[] fieldRoots(String owner, String name, String desc) {
        Optional<ClassModel> cm = find(owner);
        if (cm.isEmpty()) return null;
        for (FieldModel fm : cm.get().fields())
            if (fm.fieldName().stringValue().equals(name) && fm.fieldType().stringValue().equals(desc))
                return new Signature[] {fm.findAttribute(Attributes.signature()).map(a -> Signature.parseFrom(a.signature().stringValue())).orElse(Signature.parseFrom(desc))};
        return null;
    }

    /** The upper bound of a wildcard reached by `<i>` (`?` alone is `? extends Object`); `lower` for `? super`. */
    private record Wild(Signature bound, boolean lower) {}

    /** Can the member hold a contract at `base` + `path`? The reason it cannot (U0402), or null. */
    private static String place(Signature[] roots, boolean isField, String member, String base, String paramIndex, String path) {
        Object type;
        if (isField) {
            if (!base.equals("type")) return "a field takes `type`, not `" + base + "`";
            type = roots[0];
        } else if (base.equals("type")) return "`type` is for fields";
        else if (base.equals("return")) {
            if (member.equals("<init>")) return "a constructor has no `return`";
            if (roots[0] instanceof Signature.BaseTypeSig b && b.baseType() == 'V') return "`" + member + "` returns void";
            type = roots[0];
        } else {
            int n = Integer.parseInt(paramIndex);
            if (n >= roots.length - 1) return "`" + member + "` has " + (roots.length - 1) + " parameter" + (roots.length == 2 ? "" : "s") + ": there is no `param " + n + "`";
            type = roots[n + 1];
        }
        var steps = STEP.matcher(path);
        while (steps.find()) {
            String soFar = base + path.substring(0, steps.end());
            if (steps.group(1) != null) {
                int i = Integer.parseInt(steps.group(1));
                if (!(type instanceof Signature.ClassTypeSig ct) || i >= ct.typeArgs().size()) return "there is no type argument " + i + " at `" + soFar + "`";
                type = switch (ct.typeArgs().get(i)) {
                    case Signature.TypeArg.Bounded b when b.wildcardIndicator() == Signature.TypeArg.Bounded.WildcardIndicator.NONE -> b.boundType();
                    case Signature.TypeArg.Bounded b -> new Wild(b.boundType(), b.wildcardIndicator() == Signature.TypeArg.Bounded.WildcardIndicator.SUPER);
                    default -> new Wild(Signature.ClassTypeSig.of("java/lang/Object"), false);
                };
            } else if (steps.group().equals("?")) {
                if (!(type instanceof Wild w)) return "`" + soFar + "` is not a wildcard";
                if (w.lower()) return "`" + soFar + "` has a lower bound (`? super`); a stub cannot address it yet";
                type = w.bound();
            } else {
                if (!(type instanceof Signature.ArrayTypeSig a)) return "`" + soFar + "` is not an array";
                type = a.componentSignature();
            }
        }
        if (type instanceof Signature.BaseTypeSig b) return "a primitive (`" + java.lang.constant.ClassDesc.ofDescriptor(String.valueOf(b.baseType())).displayName() + "`) is never null";
        return null;
    }
}
