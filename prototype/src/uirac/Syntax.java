package uirac;

import java.util.List;

/** The syntax tree of the subset read by the prototype. */
public final class Syntax {
    private Syntax() {}

    public record Pos(int line, int col) {}
    /** `Int`, `?String`, or `[T]` (name `[]`, one argument). */
    public record TypeRef(Pos pos, String name, boolean nullable, List<TypeRef> args) {
        public TypeRef(Pos pos, String name, boolean nullable) { this(pos, name, nullable, List.of()); }
    }
    public record Param(Pos pos, String name, TypeRef type) {}

    public sealed interface Expr { Pos pos(); }
    /** `match x { P => e ... }`: an expression; every variant of the enum must be covered (U0212), or a `_` arm must be present. */
    public record Match(Pos pos, Expr scrutinee, List<Arm> arms) implements Expr {}
    /** `Shape.Circle(r)`, `Shape.Empty` (binders null when the variant has no parentheses) or `_` (variant null). A binder `_` ignores the component. */
    public record Pattern(Pos pos, String enumName, String variant, List<String> binders, List<Pos> binderPos) {
        /** `some(x)` and `none` match a `?T`; they have no enum name. */
        public boolean isOption() { return enumName == null && variant != null; }
    }
    public record Arm(Pos pos, Pattern pattern, Expr body) {}
    /** `recv.name` (no parentheses): a component of a record. */
    public record Member(Pos pos, Expr recv, String name) implements Expr {}
    /** `5`. The checker accepts 0..2147483648 and only `-` in front of it admits 2147483648. */
    public record IntLit(Pos pos, long value) implements Expr {}
    /** `MutList[String]()`: a collection built with its type arguments. */
    public record Construct(Pos pos, String name, List<TypeRef> typeArgs, List<Expr> args) implements Expr {}
    /** `e?`: the value of a `Result`, or the function returns the error (ADR 0003). */
    public record Propagate(Pos pos, Expr operand) implements Expr {}
    /** `if c { a } else { b }` as a value. */
    public record IfExpr(Pos pos, Expr cond, Expr then, Expr otherwise) implements Expr {}
    /** `a ?? b`: `a` when it is not null, otherwise `b`. */
    public record Coalesce(Pos pos, Expr left, Expr right) implements Expr {}
    /** `[a, b, c]`: a read-only list. */
    public record ListLit(Pos pos, List<Expr> items) implements Expr {}
    /** `5L`: a `Long`. The checker accepts 0..9223372036854775808 and only `-` in front of it admits the last. */
    public record LongLit(Pos pos, java.math.BigInteger value) implements Expr {}
    /** A string with `{expr}` parts: literal pieces and expressions, in order. */
    public record Interp(Pos pos, List<Expr> parts) implements Expr {}
    /** `-x` or `!x`. */
    public record Unary(Pos pos, String op, Expr operand) implements Expr {}
    public record StrLit(Pos pos, String value) implements Expr {}
    public record BoolLit(Pos pos, boolean value) implements Expr {}
    public record NullLit(Pos pos) implements Expr {}
    public record Name(Pos pos, String name) implements Expr {}
    public record Bin(Pos pos, String op, Expr left, Expr right) implements Expr {}
    /** `{ x, y -> body }`: a lambda. The parameters have no written types (the call's Java parameter gives them); the body is statements, the last expression is the value. */
    public record Lambda(Pos pos, List<String> params, List<Pos> paramPos, List<Stmt> body) implements Expr {}
    /** `recv.name(args)` or, with a null receiver, `name(args)`. */
    public record Call(Pos pos, Expr recv, String name, List<Expr> args) implements Expr {}

    public sealed interface Stmt { Pos pos(); }
    /** `let x = e` (immutable) or `var x = e` / `var x: T` (mutable; without a value it must be assigned before it is read). */
    public record Let(Pos pos, String name, TypeRef type, Expr init, boolean mutable) implements Stmt {}
    public record Assign(Pos pos, String name, Expr value) implements Stmt {}
    public record While(Pos pos, Expr cond, List<Stmt> body) implements Stmt {}
    /** `for i in from..to { }`: `to` is exclusive. */
    public record ForRange(Pos pos, String var, Expr from, Expr to, List<Stmt> body) implements Stmt {}
    /** `for x in collection { }`: parsed, reported as unsupported until arrays and generics exist. */
    public record ForIn(Pos pos, String var, Expr collection, List<Stmt> body) implements Stmt {}
    /** `recv.name = value`: a field (a record component is refused by the checker). */
    public record AssignMember(Pos pos, Expr recv, String name, Expr value) implements Stmt {}
    /** `super(args)`: the first statement of an `init` of a class that extends another. */
    public record SuperCall(Pos pos, List<Expr> args) implements Stmt {}
    public record Break(Pos pos) implements Stmt {}
    public record Continue(Pos pos) implements Stmt {}
    public record If(Pos pos, Expr cond, List<Stmt> then, List<Stmt> otherwise) implements Stmt {}
    public record Return(Pos pos, Expr value) implements Stmt {}
    public record Do(Pos pos, Expr expr) implements Stmt {}
    /** The body `= expr` of a function with no `->`: it returns `Unit`, so `expr` must have type `Unit` (ADR 0022). */
    public record UnitBody(Pos pos, Expr expr) implements Stmt {}

    /** `vis` is "pub" (written `public`), "private" or "" (nothing written: public, ADR 0022; only `private` changes what the compiler does). */
    public record Fn(Pos pos, String vis, String name, List<Param> params, TypeRef ret, List<Stmt> body) {}
    public record Import(Pos pos, String name) {}
    /** `record Point(x: Int, y: Int)`: immutable, structural equality, a real Java record in the class file. */
    public record RecordDecl(Pos pos, String name, List<Param> comps) {}
    /** `enum Shape { Circle(r: Int)  Empty }`: a closed set of variants, each with its own components. */
    public record EnumDecl(Pos pos, String name, List<Variant> variants) {}
    public record Variant(Pos pos, String name, List<Param> comps) {}
    /** `class Dog : Animal { ... }`: final unless `open`; `pub` fields get accessors; `init` declares constructors. */
    public record Ref(Pos pos, String name) {}
    /** A class or an interface (`iface`). `superName` is the first name after `:` (a class or an interface, the checker tells), `ifaces` the others. A method of an interface has no body (`null`). */
    public record ClassDecl(Pos pos, String name, boolean open, String superName, Pos superPos, List<FieldDecl> fields, List<InitDecl> inits, List<MethodDecl> methods, boolean iface, List<Ref> ifaces) {}
    public record FieldDecl(Pos pos, boolean pub, boolean mutable, String name, TypeRef type, Expr init) {}
    public record InitDecl(Pos pos, List<Param> params, List<Stmt> body) {}
    public record MethodDecl(Pos pos, String vis, boolean override, boolean open, String name, List<Param> params, TypeRef ret, List<Stmt> body) {}
    /** `@Name(args)`: a Java annotation (or, reserved, a compiler attribute `@uira.compiler.x`). `name` is as written, possibly dotted. */
    public record Annot(Pos pos, String name, List<AnnotArg> args) {}
    /** An argument: `name = value`, or just `value` (`name` is null, the shorthand for `value = ...`). */
    public record AnnotArg(Pos pos, String name, AnnotValue value) {}
    /** What may stand in an annotation argument: a constant, an enum constant (`Level.HIGH`) or an array of them. */
    public sealed interface AnnotValue { Pos pos(); }
    public record AVInt(Pos pos, long value) implements AnnotValue {}
    public record AVBool(Pos pos, boolean value) implements AnnotValue {}
    public record AVStr(Pos pos, String value) implements AnnotValue {}
    public record AVName(Pos pos, String name) implements AnnotValue {}
    public record AVArray(Pos pos, List<AnnotValue> items) implements AnnotValue {}
    /** `annots` maps a declaration (a `Fn`, `RecordDecl`, `ClassDecl`, `FieldDecl`, `InitDecl`, `MethodDecl` or `Param`, by identity) to what is written before it. */
    public record File(String pkg, List<Import> imports, List<Fn> fns, List<RecordDecl> records, List<EnumDecl> enums, List<ClassDecl> classes, java.util.Map<Object, List<Annot>> annots) {
        public File(String pkg, List<Import> imports, List<Fn> fns, List<RecordDecl> records, List<EnumDecl> enums, List<ClassDecl> classes) { this(pkg, imports, fns, records, enums, classes, new java.util.IdentityHashMap<>()); }
        public List<Annot> annotsOf(Object decl) { return annots.getOrDefault(decl, List.of()); }
    }
}
