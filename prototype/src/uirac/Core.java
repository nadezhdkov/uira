package uirac;

import java.util.*;

/**
 * What the compiler knows about the types the language is built on: `String`, the collections behind `[T]`, `MutList`, `MutMap` and `MutSet`, and
 * the boxes a collection stores. It is a closed table written here, not read from the target JDK: a program cannot reach any other JVM class (ADR 0021).
 * The classes are the JVM's representation of Uira types (`String` is a `java.lang.String`, `MutList` an `ArrayList`); the members are the whole
 * public API of those types today, and every result is stated here with its nullness. This table is replaced type by type by the runtime's own
 * types in M3 (own collections), with the same call shapes.
 */
public final class Core {
    /** A member as the compiler sees it: the JVM name and descriptor, the Uira types, and whether a result is known to be non-null (`retChecked`). */
    public record Method(String owner, boolean ownerIsInterface, String name, String desc, boolean isStatic, List<Ty> params, Ty ret, boolean retChecked,
                         List<Integer> paramVars, int retVar, String conflict, boolean varargs) {
        /** Does any parameter or the result mention the declaring class's type parameters (`E` of `List<E>`)? A parameter nested in another type is -2 in `paramVars`. */
        public boolean generic() { return retVar >= 0 || paramVars.stream().anyMatch(v -> v != -1); }
        public boolean hasNestedParam() { return paramVars.contains(-2); }
    }

    /** A type of the table: interface or class, how many type parameters it takes, and its direct supertypes. */
    private record Info(boolean isInterface, int typeParams, List<String> supers) {}

    private static final Map<String, Info> TYPES = new LinkedHashMap<>();
    private static final Map<String, List<Method>> MEMBERS = new HashMap<>();

    private static void type(String name, boolean iface, int typeParams, String... supers) { TYPES.put(name, new Info(iface, typeParams, List.of(supers))); }
    private static void add(String owner, Method m) { MEMBERS.computeIfAbsent(owner, k -> new ArrayList<>()).add(m); }

    static {
        type("java/lang/Object", false, 0);
        type("java/lang/String", false, 0);
        type("java/lang/Integer", false, 0);
        type("java/lang/Long", false, 0);
        type("java/lang/Boolean", false, 0);
        type("java/lang/Iterable", true, 1);
        type("java/util/Collection", true, 1, "java/lang/Iterable");
        type("java/util/List", true, 1, "java/util/Collection");
        type("java/util/Set", true, 1, "java/util/Collection");
        type("java/util/Map", true, 2);
        type("java/util/ArrayList", false, 1, "java/util/List");
        type("java/util/LinkedHashSet", false, 1, "java/util/Set");
        type("java/util/LinkedHashMap", false, 2, "java/util/Map");
        add("java/lang/String", new Method("java/lang/String", false, "length", "()I", false, List.of(), Ty.Prim.INT, false, List.of(), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "trim", "()Ljava/lang/String;", false, List.of(), new Ty.Ref("java/lang/String", false, List.of(), false), true, List.of(), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "strip", "()Ljava/lang/String;", false, List.of(), new Ty.Ref("java/lang/String", false, List.of(), false), true, List.of(), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "toUpperCase", "()Ljava/lang/String;", false, List.of(), new Ty.Ref("java/lang/String", false, List.of(), false), true, List.of(), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "toLowerCase", "()Ljava/lang/String;", false, List.of(), new Ty.Ref("java/lang/String", false, List.of(), false), true, List.of(), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "isEmpty", "()Z", false, List.of(), Ty.Prim.BOOL, false, List.of(), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "startsWith", "(Ljava/lang/String;)Z", false, List.of(new Ty.Ref("java/lang/String", false, List.of(), false)), Ty.Prim.BOOL, false, List.of(-1), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "endsWith", "(Ljava/lang/String;)Z", false, List.of(new Ty.Ref("java/lang/String", false, List.of(), false)), Ty.Prim.BOOL, false, List.of(-1), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "substring", "(I)Ljava/lang/String;", false, List.of(Ty.Prim.INT), new Ty.Ref("java/lang/String", false, List.of(), false), true, List.of(-1), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "substring", "(II)Ljava/lang/String;", false, List.of(Ty.Prim.INT, Ty.Prim.INT), new Ty.Ref("java/lang/String", false, List.of(), false), true, List.of(-1, -1), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "repeat", "(I)Ljava/lang/String;", false, List.of(Ty.Prim.INT), new Ty.Ref("java/lang/String", false, List.of(), false), true, List.of(-1), -1, null, false));
        add("java/lang/String", new Method("java/lang/String", false, "indexOf", "(Ljava/lang/String;)I", false, List.of(new Ty.Ref("java/lang/String", false, List.of(), false)), Ty.Prim.INT, false, List.of(-1), -1, null, false));
        add("java/util/List", new Method("java/util/List", true, "add", "(Ljava/lang/Object;)Z", false, List.of(new Ty.Ref("java/lang/Object", false, List.of(), false)), Ty.Prim.BOOL, false, List.of(0), -1, null, false));
        add("java/util/List", new Method("java/util/List", true, "get", "(I)Ljava/lang/Object;", false, List.of(Ty.Prim.INT), new Ty.Ref("java/lang/Object", true, List.of(), false), false, List.of(-1), 0, null, false));
        add("java/util/List", new Method("java/util/List", true, "set", "(ILjava/lang/Object;)Ljava/lang/Object;", false, List.of(Ty.Prim.INT, new Ty.Ref("java/lang/Object", false, List.of(), false)), new Ty.Ref("java/lang/Object", true, List.of(), false), false, List.of(-1, 0), 0, null, false));
        add("java/util/List", new Method("java/util/List", true, "size", "()I", false, List.of(), Ty.Prim.INT, false, List.of(), -1, null, false));
        add("java/util/List", new Method("java/util/List", true, "isEmpty", "()Z", false, List.of(), Ty.Prim.BOOL, false, List.of(), -1, null, false));
        add("java/util/List", new Method("java/util/List", true, "contains", "(Ljava/lang/Object;)Z", false, List.of(new Ty.Ref("java/lang/Object", false, List.of(), false)), Ty.Prim.BOOL, false, List.of(-1), -1, null, false));
        add("java/util/List", new Method("java/util/List", true, "clear", "()V", false, List.of(), Ty.Prim.UNIT, false, List.of(), -1, null, false));
        add("java/util/Map", new Method("java/util/Map", true, "get", "(Ljava/lang/Object;)Ljava/lang/Object;", false, List.of(new Ty.Ref("java/lang/Object", false, List.of(), false)), new Ty.Ref("java/lang/Object", true, List.of(), false), false, List.of(-1), 1, null, false));
        add("java/util/Map", new Method("java/util/Map", true, "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false, List.of(new Ty.Ref("java/lang/Object", false, List.of(), false), new Ty.Ref("java/lang/Object", false, List.of(), false)), new Ty.Ref("java/lang/Object", true, List.of(), false), false, List.of(0, 1), 1, null, false));
        add("java/util/Map", new Method("java/util/Map", true, "containsKey", "(Ljava/lang/Object;)Z", false, List.of(new Ty.Ref("java/lang/Object", false, List.of(), false)), Ty.Prim.BOOL, false, List.of(-1), -1, null, false));
        add("java/util/Map", new Method("java/util/Map", true, "size", "()I", false, List.of(), Ty.Prim.INT, false, List.of(), -1, null, false));
        add("java/util/Map", new Method("java/util/Map", true, "isEmpty", "()Z", false, List.of(), Ty.Prim.BOOL, false, List.of(), -1, null, false));
        add("java/util/Map", new Method("java/util/Map", true, "clear", "()V", false, List.of(), Ty.Prim.UNIT, false, List.of(), -1, null, false));
        add("java/util/Set", new Method("java/util/Set", true, "add", "(Ljava/lang/Object;)Z", false, List.of(new Ty.Ref("java/lang/Object", false, List.of(), false)), Ty.Prim.BOOL, false, List.of(0), -1, null, false));
        add("java/util/Set", new Method("java/util/Set", true, "contains", "(Ljava/lang/Object;)Z", false, List.of(new Ty.Ref("java/lang/Object", false, List.of(), false)), Ty.Prim.BOOL, false, List.of(-1), -1, null, false));
        add("java/util/Set", new Method("java/util/Set", true, "size", "()I", false, List.of(), Ty.Prim.INT, false, List.of(), -1, null, false));
        add("java/util/Set", new Method("java/util/Set", true, "isEmpty", "()Z", false, List.of(), Ty.Prim.BOOL, false, List.of(), -1, null, false));
        add("java/util/Set", new Method("java/util/Set", true, "clear", "()V", false, List.of(), Ty.Prim.UNIT, false, List.of(), -1, null, false));
    }

    /** Is `cls` a type of the table? */
    public boolean has(String cls) { return TYPES.containsKey(cls); }

    public boolean isInterface(String cls) { Info i = TYPES.get(cls); return i != null && i.isInterface(); }

    /** The table has no abstract class: an interface is the only thing that cannot be built. */
    public boolean isAbstract(String cls) { return false; }

    public int typeParamCount(String cls) { Info i = TYPES.get(cls); return i == null ? 0 : i.typeParams(); }

    /** Is `a` the same as `b`, a subtype of it (any depth), or is `b` `Object`? */
    public boolean subtype(String a, String b) {
        if (a.equals(b) || b.equals("java/lang/Object")) return true;
        Set<String> seen = new HashSet<>();
        Deque<String> todo = new ArrayDeque<>(List.of(a));
        while (!todo.isEmpty()) {
            String c = todo.pop();
            if (!seen.add(c)) continue;
            Info i = TYPES.get(c);
            if (i != null) todo.addAll(i.supers());
        }
        return seen.contains(b);
    }

    /** The members called `name` that `owner` has: its own, then its supertypes'. The same descriptor seen again through a supertype is an override: the first wins. */
    public List<Method> methods(String owner, String name) {
        List<Method> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Deque<String> todo = new ArrayDeque<>(List.of(owner));
        while (!todo.isEmpty()) {
            String c = todo.pop();
            if (!seen.add(c)) continue;
            for (Method m : MEMBERS.getOrDefault(c, List.of()))
                if (m.name().equals(name) && out.stream().noneMatch(o -> o.desc().equals(m.desc()))) out.add(m);
            Info i = TYPES.get(c);
            if (i != null) todo.addAll(i.supers());
        }
        return out;
    }
}
