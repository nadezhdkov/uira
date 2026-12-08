1. **Empty main crashes emission.**
   ```uira
   package probe
   fn main() {}
   ```
   Confirmed with equivalent IR against the existing compiler build: `IllegalArgumentException: The body of the try block is empty`, at `Emitter.java:59`. Valid program; compiler crashes instead of emitting a runnable main.

2. **Slot-0 reservation is absent from IR verification.**
   ```java
   new Ir.Fn("pub", "main", List.of(), Ty.Prim.UNIT,
       List.of(new Ir.Let("x", 0, Ty.Prim.INT,
           new Ir.Lit(1, Ty.Prim.INT))))
   ```
   Confirmed: `IrVerifier.verify(...)` returns `[]`. The checker reserves slot 0, but the verifier accepts this violation—including inside nested branches. This alone does **not** establish a JVM verification failure: overwriting unused args can be legal.

3. **RunTest’s timeout is unreachable for a hung child.**
   ```uira
   package probe
   import java.lang.Thread
   fn main() {
       Thread.currentThread().join()
   }
   ```
   The main thread joins itself indefinitely. `RunTest.java:33` blocks in stdout `readAllBytes()` before reaching `waitFor(30, ...)`. A regression can hang CI forever. Drain both streams concurrently and enforce the deadline before waiting for EOF.

4. **Panic tests do not prove stack traces survive.** A replacement:
   ```java
   public static void exit(Throwable t) {
       System.err.println("panic: " + t.getMessage());
       System.exit(1);
   }
   ```
   satisfies panic-message substring assertions wherever that is the sole expected stderr line, despite deleting the required trace. Assert a nested caller frame too.

**BLOCKING**