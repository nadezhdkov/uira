Found **8 blocking issues and 1 non-blocking diagnostic issue**. I compiled the compiler and reproduction programs entirely in memory, then loaded/executed generated classes on JDK 25. No files were written.

1. **[P1] `this` can escape before `super` completes, producing invalid bytecode.**  
   [Checker.java:456](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:456), [Checker.java:620](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:620)

   The guard checks only for unassigned fields. A class without fields can therefore pass `this` as a superclass constructor argument:
   ```uira
   open class A { init(a: Object) {} }
   class B: A { init() { super(this) } }
   ```
   Accepted without diagnostics, including by the IR verifier. Loading `B` produces **`VerifyError`**: `uninitializedThis` is not assignable to `Object`. Constructor state must track completion of `super(...)` separately from field initialization.

2. **[P1] Superclass constructors can dispatch into an uninitialized subclass.**  
   [Checker.java:544](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:544), [Checker.java:613](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:613)

   Only the current class’s fields participate in the initialization guard:
   ```uira
   open class A {
       init() { check() }
       fn check() -> Int { return 0 }
   }
   class B: A {
       let s: String = "ok"
       override fn check() -> Int { return s.length() }
   }
   ```
   Constructing `B()` is accepted but throws **`NullPointerException`**: `A.init` dispatches to `B.check` before `B.s` is initialized. Finishing the base class’s fields does not make virtual calls or escape of the whole instance safe.

3. **[P1] Generated accessors can be overridden with incompatible nullability.**  
   [Emitter.java:67](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Emitter.java:67), [Checker.java:561](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:561)

   Accessors are virtual methods but are absent from the method symbols used for override checking:
   ```uira
   open class A { pub let s: String = "ok" }
   class B: A {
       fn getS() -> ?String { return null }
   }
   fn test() -> Int {
       let a: A = B()
       return a.s.length()
   }
   ```
   Accepted without diagnostics; `test()` throws **`NullPointerException`**. The nullable method has the same JVM descriptor as the non-null getter and overrides it silently. Generated methods need to participate in inheritance/signature checking, or be protected against overriding.

4. **[P1] Accessor collisions produce duplicate JVM methods.**  
   [Emitter.java:67](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Emitter.java:67), [Emitter.java:88](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Emitter.java:88)

   ```uira
   class A {
       pub let x: Int = 1
       fn getX() -> Int { return 2 }
   }
   ```
   Accepted without diagnostics, then fails with **`ClassFormatError: Duplicate method name "getX" ... "()I"`**. Signature validation must include generated getters/setters, including collisions between capitalized field names.

5. **[P1] Inheritance cycles can hang compilation before cycle detection runs.**  
   [Module.java:87](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Module.java:87), [Checker.java:559](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:559)

   ```uira
   open class A: B {}
   open class B: A {}
   fn f(a: A) { a.missing() }
   ```
   Top-level function bodies are checked before `checkClass` cuts cycles. Looking up `missing` traverses `A → B → A` forever. The probe remained running; the lookup loop has no visited-set or terminating condition for this graph. Validate the entire hierarchy before checking any bodies. Field and subtype traversal have the same exposure.

6. **[P1] Methods conflicting with final `Object` methods are emitted unchecked.**  
   [Checker.java:561](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:561), [Emitter.java:88](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Emitter.java:88)

   `class A { fn notify() {} }` is accepted, but loading it throws **`IncompatibleClassChangeError: class p.A overrides final method java.lang.Object.notify()V`**. Override validation considers only Uira superclass symbols, although every emitted class inherits `Object`.

7. **[P2] Definite initialization permits multiple assignments to a `let` field.**  
   [Checker.java:523](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:523)

   ```uira
   class A {
       let x: Int
       init(b: Bool) {
           if b { x = 1 }
           x = 2
       }
   }
   ```
   Accepted and loads successfully, despite assigning `x` twice when `b` is true. After branch merging, “not definitely assigned” is incorrectly treated as “never assigned.” Repeated assignments inside loops are also accepted. Enforcing single assignment requires tracking possible assignment separately from definite assignment.

8. **[P2] A private `override` does not actually override at runtime.**  
   [Checker.java:561](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:561), [Emitter.java:88](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Emitter.java:88)

   ```uira
   open class A { fn f() -> Int { return 1 } }
   class B: A {
       private override fn f() -> Int { return 2 }
   }
   ```
   Accepted without diagnostics. Calling `f()` through `let a: A = B()` returns **1**, because the emitted private method does not override the public superclass method. Reject visibility reduction on overrides.

9. **[P2] `Unit` constructor parameters reach the internal verifier instead of a source diagnostic.**  
   [Checker.java:200](/home/hope/Documents/projects/uira-classes/prototype/src/uirac/Checker.java:200)

   `class A { init(x: Unit) {} }` produces **U0999, internal compiler error**, rather than rejecting the parameter type during checking. Parameter preparation needs the same storage-type validation already applied to fields.

**BLOCKING**

- Findings **1–6**: invalid classes, null-safety violations, or compiler nontermination.
- Findings **7–8**: violated single-assignment and override semantics.

**NON-BLOCKING**

- Finding **9**: invalid input is rejected, but with an internal-error diagnostic.

A sibling-subtype branch merge probe compiled and loaded successfully; I found no additional frame issue in that case. This was targeted verification, not a full test-suite run.