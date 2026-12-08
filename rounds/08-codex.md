The suite demonstrates Java behavior, but several checks cannot detect missing Uira protections. Review only: I did not rerun the write-producing build in this read-only session.

Eight additions, in priority order. Sketches omit imports/helpers. **All hostile Java producers are testable with javac now; automatic checks, imported types and rejection diagnostics require Uira.**

1. **GenericNull** — `Db<T>` already covers nullable generic returns; non-null substitution is missing.
```java
class Box<T> { @NonNull T get() { return null; } }
Box<String> b = new Box<>();
String s = b.get();
```
Expected: `BoundaryViolation` before null becomes a Uira `String`; also exercise `new Result.Ok<String,Throwable>(null)`.

2. **DefaultBridgeNull** — cover inherited defaults, covariant overrides and erased dispatch.
```java
interface G<T> { default @NonNull T get() { return null; } }
class S implements G<String> { public String get() { return null; } }
G<String> a = new G<>() {}, b = new S();
```
Expected: calls through both interface and concrete receivers preserve the non-null contract and check results.

3. **NullOptional**
```java
static @NonNull Optional<String> get() { return null; }
Optional<String> x = get();
x.orElse("fallback");
```
Expected: boundary violation, not empty Optional, fallback, or incidental NPE.

4. **VarargsAndBoxing**
```java
static void take(String... xs) {}
take((String[]) null); take((String) null);
int[] a = {0}; Integer[] b = {null};
```
Expected: distinguish null array from null element; check boxed elements before unboxing; preserve primitive arrays.

5. **InitializationEscape**
```java
static String observed = read(), value = "set";
static String read() { return value; }
class Inner { String readOuter() { return value; } }
```
Expected: reject/guard premature non-null reads. Extend with an outer constructor publishing `new Inner()` before instance-field initialization. Static reentrancy can expose default nulls. ([JLS §12](https://docs.oracle.com/javase/specs/jls/se21/html/jls-12.html))

6. **DeserializeNull**
```java
class S implements Serializable {
  transient String value = new String("set");
}
```
Round-trip `S`; expected: validate/reject or check reads, since deserialization skips its constructor and leaves `value` null. Records need a separate control: their canonical constructor runs. ([Serialization specification](https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/input.html))

7. **PoisonFinal**
```java
var f = Lookup.Found.class.getDeclaredField("order");
f.setAccessible(true);
f.set(found, null);
```
Expected: checked access or an explicit exclusion from the guarantee. Ordinary instance-final fields differ from record finals, whose reflective mutation is prohibited. ([Field API](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/reflect/Field.html))

8. **RuneBoundary**
```java
char surrogate = '\uD800';
@Rune int invalid = 0x110000;
List<@Rune Integer> runes = Arrays.asList(null, 0xD800);
```
Expected: preserve Java `char`; reject invalid Unicode scalars and null boxed Runes.

Finalizer resurrection also deserves coverage, but GC-triggered finalization is nondeterministic; direct invocation cannot prove that lifecycle. ([JLS §12.6](https://docs.oracle.com/javase/specs/jls/se21/html/jls-12.html#jls-12.6))

Existing false assurances:

- **CallUira:48:** `"describe forwards the Err"` checks `.error() == boom`, not Err identity; allocating another Err passes.
- **CallUira:39:** `boom.getStackTrace().length > 0` permits a replaced trace; compare a saved trace.
- **Hazards:46:** `"a null element reaches an unguarded callback"` correctly demonstrates Java failure, but needs a guarded counterpart expecting `BoundaryViolation`.
- **Hazards:89:** `Constructors.observed.equals("null")` is a negative control, not the future compiler acceptance condition.
- ABI-reference classes use none of the nullness/Rune markers; no jar-only metadata round trip exists.

`Check.throwsA` rejects wrong types and missing exceptions; subclasses intentionally pass. Broad expectations can mask wrong causes; use exact types, identity and location where relevant.

Makefile/CI: no evident clean Ubuntu/JDK21 blocker. Local builds additionally need make/POSIX utilities and matching `java`/`javac`. One combined compilation never tests jar-only consumption.

**BLOCKING**
- Err identity assertion; missing metadata round trip; separate hazard controls from compiler acceptance tests.

**NON-BLOCKING**
- Add the eight fixtures; explicitly scope reflective mutation and finalizer guarantees.