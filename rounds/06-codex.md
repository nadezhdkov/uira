**Ready for M0 after document corrections—not yet a complete implementation contract.** No files changed.

### 1. Kof and charter consistency

Against your supplied Kof summary:

- **“That makes the language a framework”** is unfair: integrated libraries need not dictate language semantics. Replace with: “Uira defers integrated HTTP/ORM/DI/serialization to keep v1 small; optional ecosystem adapters remain possible.”
- **“No needless magic”** is Uira’s interpretation, not an established Kof quotation; label it accordingly.
- **“no hidden failure”** contradicts unchecked panics. Use “recoverable failures are explicit values.”
- **“Errors found at compile time”** needs “where statically detectable”; boundary checks deliberately fail at runtime.
- Keep a **small typed IR from M0**, representing calls, checks, catches, and returns; do not design speculative multi-backend infrastructure. Direct emission and an owned frontend are architectural choices, not proof of safety.
- “Panics … stay outside the promise” must not exempt their identity preservation or boundary-check behavior.

Other cleanup: remove stale **OPEN** labels for interpolation indentation and explicit type application; mark the name chosen; reconcile “PROVISIONAL … confirmed by M0” with coercion’s M1 confirmation. In `01-purpose.md`, qualify “a function that can fail,” preserve the inherited-overload exception, and mark virtual threads provisional. README “decided” labels overstate proposed ADRs; its rounds link should be `../rounds/` → `../../rounds/`.

### 2. Tour corrections

The actual syntax, strings, patterns, visibility, and coercions are consistent **under provisional success injection**. These lines need correction or qualification:

- **L23**, replace the misleading automatic-conversion comment:
  ```uira
  some(o) => Lookup.Found(o) // the enclosing tail match receives success injection
  ```
- **L39**, replace with: “A newline ends a complete statement, except inside parentheses/brackets or after a continuation token.”
- **L42**, replace with: “`try[SQLException]` catches that class and subclasses; other exceptions propagate unchanged.”

L21 requires a declared Java fixture contract establishing nullable `Order`. L28–35 need imports or explicitly identified placeholder definitions for `Route`, `Request`, and `Response`; state whether `Response.json` is Java overload resolution or one Uira function accepting a common body type.

Do not imply `@Route` alone makes the generated static method discoverable. Explain the adapter/framework requirement beside the example.

### 3. ADRs: one finding each

- **0001:** Still blocks M0: specify nested nullness and constructor escape checks, including superclass constructors invoking overrides.
- **0002:** Freeze a provisional classfile target, boxing/capture rules, accessor signatures, and filename-owner collision handling before the fixture.
- **0003:** A thrown-on-error adapter is additional scope, not an alternative `Result` representation; choose the ordinary sealed ABI first and specify `fail` inference.
- **0004:** Define module identity and metadata retention; ordinary Java source can directly call emitted-public members, without reflection.
- **0005:** Restrict overflow/wrapping rules to integers and decide floating-point zero division; the charter currently says all zero division panics.
- **0006:** Resolve read-only arguments before M0: recommend requiring mutation capability for unknown Java collection parameters, with explicit copying otherwise.

### 4. Name

`uira` and `.uira` have straightforward ASCII spelling; editors, syntax highlighting, and file associations still need registration. The limited search did not establish a tooling collision, but cannot establish availability.

The “bird” derivation is supported by [Infopédia](https://www.infopedia.pt/dicionarios/lingua-portuguesa/uir%C3%A1). NAMES currently offers conflicting stress guidance, and README contains no pronunciation note.

Suggested exact line:

> **Uira is pronounced approximately “wee-RAH,” with stress on the final syllable; write `uira` in commands and `.uira` for files.**

### 5. First five M0 tasks

1. **Freeze the fixture’s provisional ABI:** acceptance: descriptors, generic signatures, nullness, `Result`, and owner names are written down.
2. **Build Java adversarial fixtures:** acceptance: tests cover null returns/elements, callbacks, wildcard capture, exception identity, and constructor callbacks.
3. **Sketch versioned stubs:** acceptance: method descriptors plus nested type paths describe every fixture contract; conflicts produce diagnostics.
4. **Compare bytecode tooling with tiny emitters:** acceptance: candidate emitters produce verifier-valid classes callable from Java, preserving signatures and annotations.
5. **Implement the minimal Uira round trip:** acceptance: the same fixture passes through parsed source → typed IR → bytecode → Java; record the implementation-language choice.

### 6. Owner decisions

**Nothing** requiring owner arbitration now. The remaining items are technical decisions to resolve and record during M0, not reasons to reopen Uira’s identity.