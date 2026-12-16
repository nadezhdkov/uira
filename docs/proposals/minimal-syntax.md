# Uira — Minimal Syntax

> **Less syntax. More meaning.**

> **Translation.** This is the owner's proposal of 2026-12-11, translated from Portuguese on 2026-12-16 without changing its content (the status words below are the owner's).
> It is a proposal, not a decision. What was decided from it is in [ADR 0022](../decisions/0022-minimal-syntax-grammar.md) (grammar) and
> [ADR 0023](../decisions/0023-errors-as-values.md) (errors). Where they differ from this text, the ADRs win. Section 11 (Java exceptions) is moot: Java interop is no longer a goal (ADR 0021).

**Status:** proposal for a syntax revision, not an implemented specification.
**Date:** 11 December 2026.
**Base:** README.md, CHARTER.md and the Uira design discussion.

## 1. Vision

Uira is an independent, statically typed language compiled directly to JVM bytecode. Its goal is a small, modern, readable and safe language, with recoverable failures as values, explicit nullability, structured concurrency and interoperability with Java.

The revision aims to establish an own visual identity without inventing artificial differences. The central rule: if the structure already communicates the programmer's intent, an additional reserved word must justify its existence.

### Principles

- Immutable bindings by default and explicit mutability.
- Type inference when possible.
- Functions recognised by structure, without `fn`, `func`, `fun` or `def`.
- Full words where needed, avoiding unclear abbreviations.
- One preferred form for each common operation.
- Type safety and explicit errors, without sacrificing readability.
- An official formatter that aligns related declarations.
- Java as a platform and an interoperability resource, not as a mandatory design model.

## 2. State of the decisions

| Topic | Direction | State |
|---|---|---|
| Functions without a keyword | `sum(a Int, b Int) -> Int` | Preference confirmed |
| Functions by expression | `sum(a Int, b Int) -> Int = a + b` | Preference confirmed |
| Variables | `:=`, `=`, explicit mutability | Direction approved; details proposed |
| Conditionals | Keep `if` and `else` | Confirmed |
| Inheritance and interfaces | `:` | Preference confirmed |
| Return | `->` | Preference confirmed |
| Interpolation | `"Hello {name}"` | Keep |
| Standard output | `println` | Keep |
| Formatter | Vertical alignment | Keep and detail |
| Visibility | `public`, `private`, sections | Proposal |
| Selection | `when` and `->` | Proposal |
| Primary constructor | Parameters in the class declaration | Proposal |
| Own errors | `Result`, `Ok`, `Err`, `?` | Refinement proposed |
| Java exceptions | `java.capture[E]` | Experimental |
| Keywords | Initial budget of 25 | Experimental |

The general approval of the direction does not automatically turn every detail below into a frozen decision. Semantic changes need their own ADRs and tests.

## 3. Variables

```uira
name     := "Rick"
language := "Uira"
version  := 1
active   := true

var counter = 0
var balance = 100.0

counter += 1
balance -= 10.0
```

| Form | Meaning |
|---|---|
| `x := 10` | Declares an immutable binding with an inferred type |
| `x Int = 10` | Declares an immutable binding with an explicit type |
| `var x = 10` | Declares a mutable binding with an inferred type |
| `var x Int = 10` | Declares a mutable binding with an explicit type |
| `x = 20` | Assigns to an existing mutable binding |

Remove `let`, `mut` and the need for `const` for ordinary bindings. Compile-time constants, if needed, are a separate question.

```uira
name := "Rick"
name = "John" // Error: immutable binding
```

Binding immutability does not mean deep immutability of the object. `:=` declares a binding, it does not reassign an existing one. Shadowing and redeclaration rules must be defined explicitly.

## 4. Functions and methods

```uira
sum(a Int, b Int) -> Int {
    return a + b
}

greet(name String) {
    println("Hello, {name}")
}

main() {
    println(sum(10, 20))
    greet("Rick")
}
```

### 4.1. Expression body

```uira
sum(a Int, b Int)   -> Int    = a + b
sub(a Int, b Int)   -> Int    = a - b
square(n Int)       -> Int    = n * n
greet(name String)  -> String = "Hello, {name}"

log(message String) = println("[LOG] {message}")
```

The `=` introduces a single expression whose result is the function's return. It needs neither braces nor `return`. It also serves for functions without a useful result. Expressions may span more than one line; this is not the same as inlining by compiler optimisation.

Bodies with several statements use braces. An explicit return type is recommended for public functions that return values. Whether internal functions may infer their return type needs its own decision, including how to tell an inferred return from a `Unit` return.

## 5. Visibility

### 5.1. Alternatives considered

| Model | Example | Limitation |
|---|---|---|
| Go | `Find()` / `find()` | Mixes naming with export |
| Python | `_validate()` | Mixes name with access; would need its own enforcement |
| UML | `+ find()` / `- validate()` | Less natural, potentially ambiguous symbols |
| Explicit | `public find()` | More repetition |
| By sections | `public:` | Needs scope rules |

Classes and enums stay distinguishable by `class` and `enum`, regardless of capitalisation. PascalCase for types and camelCase for functions, methods and variables is recommended, without using capitalisation to decide access.

### 5.2. Recommended proposal

```uira
public class UserService {
    private var counter Int = 0

    public count() -> Int = counter

    private validate(user User) -> Bool = user.name.isNotEmpty()
}
```

Optional grouping with the same two words:

```uira
public class Counter {
    private:
        var value Int = 0

    public:
        count() -> Int = value

        increment() {
            value += 1
        }

        reset() {
            value = 0
        }
}
```

Sections last until the next section or the end of the scope. Indentation is visual, not semantic. A possible extension is to admit sections at file level:

```uira
public:
    record User(id Long, name String)
    enum Status { Active, Inactive }

private:
    class InternalCache {}
```

Initially preserve the Charter's rules: top-level declarations internal to the module by default; `private` at the top level means local to the file; class fields private by default; concrete methods internal to the module by default; interface requirements public; record components public and read-only. Effective visibility is limited by the type that contains the declaration. JVM emission and module enforcement must keep the current guarantees.

## 6. Classes, constructors and interfaces

```uira
class Person(
    name String,
    age  Int
) {
    greet() = println("Hello, my name is {name}")

    isAdult() -> Bool = age >= 18
}

class Player(
    name       String,
    var health Int = 100,
    var energy Int = 100
) {
    attack(damage Int) {
        energy -= 10
        println("{name} attacked for {damage} damage")
    }

    heal(amount Int) {
        health += amount
    }

    isAlive() -> Bool = health > 0
}
```

The primary constructor's parameters would be private and immutable fields by default; `var` would allow mutability. Additional constructors may use a contextual `init`, subject to specification. To define: constructor visibility, public fields, initialisation order, the call to the superclass, and preventing the escape of `self` before full initialisation.

### 6.1. Inheritance

```uira
open class Animal(name String, var energy Int) {
    open sound() -> String = "..."

    eat(amount Int) {
        energy += amount
    }
}

class Dog(name String) : Animal(name, 100) {
    override sound() -> String = "Woof"
}
```

Classes are final by default; `open` allows inheritance. `:` replaces `extends` and `implements`. Proposal: `override` mandatory when overriding concrete behaviour; evaluate whether it is needed when implementing abstract requirements.

### 6.2. Interfaces

```uira
interface Drawable {
    draw()
}

interface Movable {
    move(x Int, y Int)
}

class Player : Drawable, Movable {
    var x Int = 0
    var y Int = 0

    public draw() = println("Drawing player")

    public move(x Int, y Int) {
        self.x = x
        self.y = y
    }
}
```

The checker distinguishes classes from interfaces and must prevent several concrete superclasses.

## 7. Records and enums

```uira
public record User(
    id     Long,
    name   String,
    email  String,
    active Bool
)

enum Role {
    Admin
    Moderator
    Member
    Guest
}

enum Shape {
    Circle(radius Double)
    Square(side Double)
    Rectangle(width Double, height Double)
}
```

Records represent products of data; enums represent closed alternatives, including with a payload. Preserve the structural equality and the JVM mapping foreseen by the Charter.

## 8. Conditionals and selection

Keep `if` and `else`, without mandatory parentheses. Do not swap them for `case`/`otherwise` merely for aesthetics.

```uira
if age >= 18 {
    println("Adult")
} else {
    println("Minor")
}

status := if age >= 18 {
    "Adult"
} else {
    "Minor"
}
```

The form `if condition -> value else -> fallback` stays experimental; it is not needed for the main proposal.

### 8.1. Universal selection with `when`

```uira
describe(age Int) -> String = when {
    age < 0  -> "Invalid"
    age < 18 -> "Minor"
    age < 60 -> "Adult"
    _        -> "Senior"
}

status(code Int) -> String = when code {
    200 -> "OK"
    404 -> "Not Found"
    500 -> "Internal Server Error"
    _   -> "Unknown"
}

area(shape Shape) -> Double = when shape {
    Shape.Circle(r)       -> Math.PI * r * r
    Shape.Square(s)       -> s * s
    Shape.Rectangle(w, h) -> w * h
}
```

`when` would replace `match` and make `switch` unnecessary. Ordered evaluation, first applicable alternative, no fall-through. `_` is the residual case; it must not be required when coverage is already provably complete. Expressions that produce values must be exhaustive. For enum pattern matching, preserving the exhaustiveness requirement is recommended even when the result is discarded; the handling of conditionals without a value may admit the absence of a fallback.

## 9. Nullability

Preserve `?T`, `none`, `some(x)` and `??`, with absence distinct from failure. No implicit conversion from `?T` to `T`.

```uira
user ?User = repository.find(1)

when user {
    some(value) -> println(value.name)
    none        -> println("Not found")
}

name := user?.name ?? "Unknown"
```

The safe access `?.` is a proposed form to verify against the current grammar. Type refinement after absence tests should only happen when the compiler can guarantee the value's stability.

## 10. Native error handling

| Category | Representation |
|---|---|
| Success | `T` or `Result.Ok(value)` |
| Absence | `?T`, `none` |
| Recoverable failure | `Result[T, E]`, shorthand `!T` |
| Panic | Unexpected failure, preserving identity and stack trace |

```uira
public enum Result[T, E] {
    Ok(value T)
    Err(error E)
}

enum MathError {
    DivisionByZero
}

divide(a Double, b Double) -> Result[Double, MathError] {
    if b == 0 {
        return Result.Err(MathError.DivisionByZero)
    }

    return Result.Ok(a / b)
}

main() {
    result := divide(10, 0)

    when result {
        Result.Ok(value)  -> println("Result: {value}")
        Result.Err(error) -> println("Error: {error}")
    }
}
```

### 10.1. Reduced variants

```uira
divide(a Double, b Double) -> Result[Double, MathError] {
    if b == 0 {
        return Err(MathError.DivisionByZero)
    }

    return Ok(a / b)
}
```

`Ok` and `Err` may be imported explicitly or resolved by the expected type if this extension is approved. The current Charter does not allow general contextual resolution of variants. Avoid ambiguities and silent changes of resolution.

### 10.2. Propagation

```uira
loadConfig(path String) -> !Config {
    content := File.read(path)?
    config  := Json.decode[Config](content)?

    return Ok(config)
}
```

`?` returns the error early if the operation fails, provided the error type is compatible. Do not convert errors implicitly. The Charter's implicit success injection is provisional and must be reconciled with the preference for explicit `Ok`.

### 10.3. Errors independent of Java

The current Charter defines `!T` as `Result[T, Throwable]`. Consider a semantic change to a native type:

```uira
record Error(
    code    String,
    message String,
    cause   ?Error
)
```

Conceptual proposal: `!T` would become `Result[T, Error]`. Domain errors could still use their own types:

```uira
enum LoginError {
    InvalidCredentials
    AccountBlocked
    UserNotFound
}
```

The relation between typed errors and `Error` is not defined. Preserving the original Java exception, its identity and stack trace needs an adapter of its own; the illustrative record alone does not solve it. Do not change the ABI or the meaning of `!T` without an ADR, tests and a migration strategy.

## 11. Interoperability with Java exceptions

The current `try[E]` explicitly catches exceptions compatible with `E`, without automatically catching other failures.

```uira
content := try[IOException] Files.readString(path)
```

Alternatives considered:

```uira
content := Files.readString(path) catch[IOException]

content := java.capture[IOException](Files.readString(path))
```

The second alternative is preferable for investigation because it separates the Java boundary from native errors without reserving `try` or `catch` globally.

```uira
readFile(path String) -> Result[String, IOException] =
    java.capture[IOException](Files.readString(path))
```

**Critical requirement:** `capture` cannot be an ordinary function with an eagerly evaluated argument. It must be an intrinsic with protected evaluation of the expression, or receive a deferred function. Catch only the indicated exception and its subclasses; other exceptions keep propagating. Preserve nullability checks at the boundary and do not hide panics.

## 12. Strings and output

```uira
name    := "Rick"
project := "Uira"
version := 1

println("{name} is developing {project}")
println("Current version: {version}")
println("Result: {10 + 20}")
println("Total: {price * quantity}")
```

Preserve interpolation with expressions, raw strings and multi-line strings, including the Charter's escape and indentation rules.

```uira
message := """
    Welcome, {name}!
    Your account is active.
    """

pattern := r"\d+\.\d+"
```

Numeric formatting inside interpolation is a future extension, not yet specified:

```uira
println("Price: {price:.2}")
println("Progress: {progress:.1}%")
```

`println` is the preferred global operation and always adds a line break. To write without a line break, use the IO API, without multiplying global functions.

```uira
stdout.write("Loading...")
stdout.flush()
```

## 13. Official formatter

The formatter is part of the visual identity. It must produce automatic, deterministic, idempotent alignment, without changing semantics.

**Before:**

```uira
record User(
  id Long,
    name String,
  email String
)
name:="Rick"
age:=22
language:="Uira"
```

**After:**

```uira
record User(
    id    Long,
    name  String,
    email String
)

name     := "Rick"
age      := 22
language := "Uira"
```

Other groups:

```uira
class ServerConfig {
    host       String   = "localhost"
    port       Int      = 8080
    timeout    Duration = Duration.seconds(30)
    maxWorkers Int      = 16
    debug      Bool     = false
}
```

```uira
add(a Int, b Int) -> Int = a + b
sub(a Int, b Int) -> Int = a - b
mul(a Int, b Int) -> Int = a * b
div(a Int, b Int) -> Int = a / b
```

Proposed rules: four spaces per level, alignment only between related declarations, a blank line ends a group, a padding limit for very long identifiers, comment preservation, and no alignment that changes the content of strings. Imports grouped by origin. The maximum width and the line-breaking policy still need to be defined.

```sh
uira fmt .
```

## 14. Structured concurrency

Preserve the Charter's vision: blocking functions over virtual threads, without `async`, `await` or `suspend`; `spawn` creates tasks bound to structured scopes.

```uira
fetchUsers() -> ![User] = Http.get("/users")?
fetchOrders() -> ![Order] = Http.get("/orders")?

main() -> !Unit {
    scope {
        users  := spawn fetchUsers()
        orders := spawn fetchOrders()

        userList  := users.join()?
        orderList := orders.join()?

        println("Users:  {userList.size()}")
        println("Orders: {orderList.size()}")
    }
}
```

Illustrative APIs: define how `scope` is called, how an error crosses its boundary and how `join` represents failures. Preserve waiting for children, cooperative cancellation, blocking channels and `select` without polling. Do not promise the absence of data races or deadlocks.

## 15. Tests

Use annotations to avoid a dedicated keyword.

```uira
@Test
addition() {
    assert(sum(10, 20) == 30)
}

@Test
divisionByZero() {
    result := divide(10, 0)
    assert(result == Result.Err(MathError.DivisionByZero))
}
```

```sh
uira test
```

Define discovery, isolation, reports and the exit code of the official test runner.

## 16. Reserved-word budget

| Category | Words | Total |
|---|---|---:|
| Declarations | `class`, `record`, `enum`, `interface`, `var` | 5 |
| Visibility and inheritance | `public`, `private`, `open`, `override` | 4 |
| Control flow | `if`, `else`, `when`, `for`, `while`, `in`, `break`, `continue` | 8 |
| Values and functions | `return`, `true`, `false`, `none`, `self` | 5 |
| Organisation | `package`, `import` | 2 |
| Concurrency | `spawn` | 1 |
| **Experimental total** | | **25** |

`println`, `Result`, `Ok`, `Err`, `Error`, `scope`, `select`, `capture`, `init`, `some` and `out` could be identifiers, intrinsics or contextual words. This needs to be validated against the grammar and the existing features. If `try` stays reserved, the count rises. The budget is neither a guarantee nor a sufficient measure of ease of learning.

## 17. Integrated example: a backend service

```uira
package example

public record User(
    id    Long,
    name  String,
    email String,
    role  Role
)

public enum Role {
    Admin
    Member
    Guest
}

public enum UserError {
    NotFound
    InvalidEmail
    AlreadyExists
}

public interface Repository[T] {
    find(id Long) -> ?T
    save(value T)
    remove(id Long)
}

public class UserService(repo Repository[User]) {
    private:
        validate(email String) -> Bool = email.contains("@")

    public:
        find(id Long) -> Result[User, UserError] {
            user := repo.find(id)

            return when user {
                some(value) -> Result.Ok(value)
                none        -> Result.Err(UserError.NotFound)
            }
        }

        create(user User) -> Result[User, UserError] {
            if !validate(user.email) {
                return Result.Err(UserError.InvalidEmail)
            }

            repo.save(user)
            return Result.Ok(user)
        }

        describe(user User) -> String = when user.role {
            Role.Admin  -> "Administrator"
            Role.Member -> "Member"
            Role.Guest  -> "Guest"
        }
}

main() {
    name  := "Rick"
    email := "rick@example.com"
    user  := User(1, name, email, Role.Admin)

    println("Name:  {user.name}")
    println("Email: {user.email}")
    println("Role:  {user.role}")
}
```

The example serves to evaluate readability; it is not a validated runnable application. A production repository would need to model persistence failures and uniqueness conflicts.

## 18. Comparison with the previous syntax

| Feature | Previous | Proposal |
|---|---|---|
| Functions | `fn sum()` | `sum()` |
| Short body | To be specified | `sum() -> Int = 10` |
| Inferred immutable | `let x = 10` | `x := 10` |
| Explicit immutable | `let x Int = 10` | `x Int = 10` |
| Mutable | `var x = 10` | Kept |
| Public | `pub` | `public` |
| Private | `private` | Kept |
| Access sections | Not foreseen | `public:` / `private:` |
| Inheritance and interfaces | `:` | Kept |
| Return | `->` | Kept |
| Constructors | explicit `init` | Primary; additional ones to define |
| Conditionals | `if`, `else` | Kept |
| Pattern matching | `match` | `when` |
| Selection arms | `=>` | `->` |
| Absence | `?T` | Kept |
| Failure | `!T` | Kept; error type under review |
| Java exceptions | `try[E]` | Evaluate `java.capture[E]` |
| Interpolation | `"{value}"` | Kept |
| Standard output | `println` | Kept |
| Concurrency | `spawn` | Kept |
| Formatting | Formatter | Refined alignment |

## 19. Technical validation before implementation

### Grammar and parser

- Distinguish function declaration, call, constructor and assignment. Initially restrict function declarations to module level and type members; local functions need their own grammar.
- Specify declaration boundaries without `fn`, including functions without parameters, abstract requirements and generic calls.
- Define the precedence of `:=`, `=`, `->`, `?`, `??` and type applications in brackets.
- Define expression return, block return and `Unit`, without introducing two interpretations of the same signature.
- Validate visibility sections, modifiers and primary constructors.
- Validate exhaustiveness, unreachable patterns and variant resolution.

### Semantics and JVM

- Preserve non-nullability contracts, safe initialisation and checks at foreign boundaries.
- Test export and access of class, method, file and module.
- Decide the native error model before changing `!T` or the ABI of `Result`.
- Test the capture of specific Java exceptions, preserving identity and stack trace.
- Preserve structured concurrency and cancellation contracts.

### Acceptance tests

- [ ] Positive and negative fixtures for each declaration form.
- [ ] Rejection of reassigning immutable bindings.
- [ ] Rejection of improper private access.
- [ ] Rejection of non-exhaustive selection where required.
- [ ] Expression functions with and without a result.
- [ ] Interpolation, escapes and multi-line strings.
- [ ] Idempotent formatter and AST preservation.
- [ ] Bytecode round trip and Java interoperability in both directions.
- [ ] Clear diagnostics for the old syntax and for new ambiguities.

## 20. Suggested evolution plan

1. Record the ADR of the syntactic identity and freeze representative examples.
2. Write the formal grammar and fixtures before changing the parser.
3. Implement functions without a keyword, bindings and expression bodies.
4. Review visibility, constructors and selection.
5. Adapt the formatter and diagnostics along with the parser changes.
6. Treat semantic changes of errors and interoperability separately.
7. Update README, Charter, tour, examples and migration documentation.

The README describes an M0 stage, while the Charter indicates M0 and M1 done. Check the real state of the repository before running the migration. Do not assume that the illustrated APIs already exist.

## 21. Intended final identity

```uira
record Person(name String, age Int)

greet(person Person) = println("Hello, {person.name}!")

describe(person Person) -> String = when {
    person.age < 18 -> "Minor"
    person.age < 60 -> "Adult"
    _               -> "Senior"
}

main() {
    person := Person("Rick", 22)

    greet(person)
    println("Category: {describe(person)}")
}
```

Uira's identity does not depend on each symbol being unprecedented. It depends on the coherent combination of safety, minimalism, readability, structured concurrency and its own tooling.

**Less syntax. More meaning.**
