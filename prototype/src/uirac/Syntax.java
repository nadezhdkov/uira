package uirac;

import java.util.List;

/** The syntax tree of the subset read by the prototype. */
public final class Syntax {
    private Syntax() {}

    public record Pos(int line, int col) {}
    public record TypeRef(Pos pos, String name, boolean nullable) {}
    public record Param(Pos pos, String name, TypeRef type) {}

    public sealed interface Expr { Pos pos(); }
    /** `recv.name` (no parentheses): a component of a record. */
    public record Member(Pos pos, Expr recv, String name) implements Expr {}
    /** `5`. The checker accepts 0..2147483648 and only `-` in front of it admits 2147483648. */
    public record IntLit(Pos pos, long value) implements Expr {}
    /** A string with `{expr}` parts: literal pieces and expressions, in order. */
    public record Interp(Pos pos, List<Expr> parts) implements Expr {}
    /** `-x` or `!x`. */
    public record Unary(Pos pos, String op, Expr operand) implements Expr {}
    public record StrLit(Pos pos, String value) implements Expr {}
    public record BoolLit(Pos pos, boolean value) implements Expr {}
    public record NullLit(Pos pos) implements Expr {}
    public record Name(Pos pos, String name) implements Expr {}
    public record Bin(Pos pos, String op, Expr left, Expr right) implements Expr {}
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
    public record Break(Pos pos) implements Stmt {}
    public record Continue(Pos pos) implements Stmt {}
    public record If(Pos pos, Expr cond, List<Stmt> then, List<Stmt> otherwise) implements Stmt {}
    public record Return(Pos pos, Expr value) implements Stmt {}
    public record Do(Pos pos, Expr expr) implements Stmt {}

    /** `vis` is "pub", "private" or "" (module-internal, the default of ADR 0004). */
    public record Fn(Pos pos, String vis, String name, List<Param> params, TypeRef ret, List<Stmt> body) {}
    public record Import(Pos pos, String name) {}
    /** `record Point(x: Int, y: Int)`: immutable, structural equality, a real Java record in the class file. */
    public record RecordDecl(Pos pos, String name, List<Param> comps) {}
    public record File(String pkg, List<Import> imports, List<Fn> fns, List<RecordDecl> records) {}
}
