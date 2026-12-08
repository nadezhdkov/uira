import java.nio.file.*;
import java.util.*;

/**
 * Acceptance for M0 task 3: the stub format describes every nullness contract of the fixtures, merges with Java
 * annotations, and produces diagnostics for conflicts and for stubs that do not match the Java code.
 * Run with the folder of the stubs as the argument.
 */
public final class StubTest {
    static Path dir;
    static final String V = "1.5";

    static StubReader reader(String version, String... files) throws Exception {
        StubReader r = new StubReader(version, StubTest.class.getClassLoader());
        for (String f : files) r.read(dir.resolve(f));
        return r;
    }

    static String k(String cls, String member, String target) { return cls + "#" + member + "#" + target; }

    static long count(StubReader r, String code) { return r.diagnostics.stream().filter(d -> d.code().equals(code)).count(); }

    public static void main(String[] args) throws Exception {
        dir = Path.of(args[0]);

        // 1. The stub of the fixture library: no diagnostics, and every contract is as written.
        StubReader ok = reader(V, "fx.stub");
        Map<String, String> eff = ok.effective();
        Check.that(ok.diagnostics.isEmpty(), "fx.stub is accepted by the checker: " + ok.diagnostics);
        String s = "fn trimmed (Ljava/lang/String;)Ljava/lang/String;";
        Check.that("nonnull".equals(eff.get(k("fx.Legacy", s, "return"))), "an unannotated return the docs promise is non-null");
        Check.that("nonnull".equals(eff.get(k("fx.Legacy", "fn names ()Ljava/util/List;", "return<0>"))), "...and so are the elements of a list (type path <0>)");
        Check.that("nullable".equals(eff.get(k("fx.Legacy", "fn env ()Ljava/util/Map;", "return<1>"))), "the values of a map can be null (<1>), its keys not (<0>)");
        Check.that("nonnull".equals(eff.get(k("fx.Legacy", "fn env ()Ljava/util/Map;", "return<0>"))), "map keys: <0>");
        Check.that("nonnull".equals(eff.get(k("fx.Legacy", "fn args ()[Ljava/lang/String;", "return[]"))), "array elements ([])");
        Check.that("nullable".equals(eff.get(k("fx.Legacy", "fn orEmpty (Ljava/lang/String;)Ljava/lang/String;", "param 0"))), "a parameter that accepts null");
        Check.that("nullable".equals(eff.get(k("fx.NullReturns", "fn listWithNull ()Ljava/util/List;", "return<0>"))), "a list whose element can be null");
        Check.that("nullable".equals(eff.get(k("fx.NullReturns", "fn arrayWithNull ()[Ljava/lang/String;", "return[]"))), "an array with null elements");
        Check.that("nullable".equals(eff.get(k("fx.NullReturns", "fn mapWithNullValue ()Ljava/util/Map;", "return<1>"))), "a map with null values");
        Check.that("nonnull".equals(eff.get(k("fx.NullReturns", "fn length (Ljava/lang/String;)I", "param 0"))), "a parameter that rejects null");
        Check.that("nullable".equals(eff.get(k("fx.NullReturns", "field field Ljava/lang/String;", "type"))), "a field");
        Check.that("nullable".equals(eff.get(k("fx.Hostile", "fn boxedWithNull ()[Ljava/lang/Integer;", "return[]"))), "boxed elements");
        Check.that(StubReader.defaultNullness("return").equals("nullable") && StubReader.defaultNullness("param 0").equals("nonnull"),
                "without a stub: returns are ?T, parameters are T");

        // 2. A stub for another major version has no effect.
        StubReader other = reader(V, "fx.stub", "bad/other-version.stub");
        Check.that(other.effective().equals(eff) && other.diagnostics.isEmpty(), "a stub for [3.0,4.0) is ignored on 1.5");
        StubReader later = reader("3.2", "bad/other-version.stub");
        Check.that("nullable".equals(later.effective().get(k("fx.Legacy", s, "return"))), "...and applies on 3.2");

        // 3. Two stubs that disagree.
        StubReader conflict = reader(V, "bad/conflict-a.stub", "bad/conflict-b.stub");
        conflict.effective();
        Check.that(count(conflict, "U0401") == 1 && conflict.diagnostics.get(0).message().contains("conflict-a.stub:5")
                && conflict.diagnostics.get(0).message().contains("conflict-b.stub:5"), "two stubs disagree: U0401 names both lines: " + conflict.diagnostics);

        // 4. A stub against a Java annotation: a conflict, unless it says `override`.
        StubReader against = reader(V, "bad/vs-annotation.stub");
        Map<String, String> againstEff = against.effective();
        Check.that(count(against, "U0401") == 1 && againstEff.isEmpty(), "a stub against a @NonNull annotation is U0401: " + against.diagnostics);
        StubReader forced = reader(V, "bad/override.stub");
        Check.that(forced.effective().get(k("fx.NullReturns", "fn honest ()Ljava/lang/String;", "return")).equals("nullable") && forced.diagnostics.isEmpty(),
                "`override` makes the stub win, with no diagnostic");
        Path same = Files.createTempFile("agree", ".stub");
        Files.writeString(same, "stubs 1\nlibrary org.example:fx-lib [1.0,2.0)\nclass fx.NullReturns\n  fn honest ()Ljava/lang/String;\n    return nonnull\n");
        StubReader agree = new StubReader(V, StubTest.class.getClassLoader());
        agree.read(same);
        Check.that(agree.effective().size() == 1 && agree.diagnostics.isEmpty(), "a stub that agrees with the annotation is fine");

        // 5. Stubs that do not match the Java code.
        StubReader missing = reader(V, "bad/no-such-member.stub");
        missing.effective();
        Check.that(count(missing, "U0402") == 3, "a missing method, a wrong descriptor and a missing class: 3 x U0402: " + missing.diagnostics);
        StubReader badPath = reader(V, "bad/bad-path.stub");
        badPath.effective();
        Check.that(count(badPath, "U0402") == 5, "five bad paths (no type argument, <3>, [][], param 4, a primitive): " + badPath.diagnostics);
        Check.that(badPath.diagnostics.stream().anyMatch(d -> d.message().contains("never null")), "the primitive case says why");

        // 6. Syntax.
        StubReader syntax = reader(V, "bad/syntax.stub");
        syntax.effective();
        Check.that(count(syntax, "U0403") == 3, "three syntax errors, each with file and line: " + syntax.diagnostics);

        // 7. Ranges.
        Check.that(StubReader.inRange("1.0", "[1.0,2.0)") && !StubReader.inRange("2.0", "[1.0,2.0)") && StubReader.inRange("1.9.9", "[1.0,2.0)"), "range [1.0,2.0)");
        Check.that(StubReader.inRange("5", "(1.0,)") && !StubReader.inRange("1.0", "(1.0,)") && StubReader.inRange("1.5", "[1.5]"), "open ranges and a single version");
        Check.that(StubReader.inRange("2.0-SNAPSHOT", "[2.0,3.0)"), "a qualifier is ignored when comparing");

        Check.finish("StubTest");
    }
}
