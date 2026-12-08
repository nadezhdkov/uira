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

    static final String LIB = "org.example:fx-lib";

    static StubReader reader(String version, String... files) throws Exception {
        StubReader r = new StubReader(LIB, version, StubTest.class.getClassLoader());
        for (String f : files) r.read(dir.resolve(f));
        return r;
    }

    static String k(String cls, String member, String target) { return cls + "#" + member + "#" + target; }

    static String diff(Map<String, String> a, Map<String, String> b) {
        Set<String> onlyA = new TreeSet<>(a.keySet()), onlyB = new TreeSet<>(b.keySet());
        onlyA.removeAll(b.keySet());
        onlyB.removeAll(a.keySet());
        return "missing " + onlyA + ", unexpected " + onlyB;
    }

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
        Map<String, String> expected = new LinkedHashMap<>();
        String[][] rows = {
            {"fx.Legacy", s, "return", "nonnull"},
            {"fx.Legacy", "fn names ()Ljava/util/List;", "return", "nonnull"},
            {"fx.Legacy", "fn names ()Ljava/util/List;", "return<0>", "nonnull"},
            {"fx.Legacy", "fn env ()Ljava/util/Map;", "return", "nonnull"},
            {"fx.Legacy", "fn env ()Ljava/util/Map;", "return<0>", "nonnull"},
            {"fx.Legacy", "fn env ()Ljava/util/Map;", "return<1>", "nullable"},
            {"fx.Legacy", "fn args ()[Ljava/lang/String;", "return", "nonnull"},
            {"fx.Legacy", "fn args ()[Ljava/lang/String;", "return[]", "nonnull"},
            {"fx.Legacy", "fn find (Ljava/lang/String;)Ljava/lang/String;", "return", "nullable"},
            {"fx.Legacy", "fn orEmpty (Ljava/lang/String;)Ljava/lang/String;", "param 0", "nullable"},
            {"fx.NullReturns", "fn listWithNull ()Ljava/util/List;", "return<0>", "nullable"},
            {"fx.NullReturns", "fn arrayWithNull ()[Ljava/lang/String;", "return[]", "nullable"},
            {"fx.NullReturns", "fn mapWithNullValue ()Ljava/util/Map;", "return<1>", "nullable"},
            {"fx.NullReturns", "fn length (Ljava/lang/String;)I", "param 0", "nonnull"},
            {"fx.NullReturns", "field field Ljava/lang/String;", "type", "nullable"},
            {"fx.Hostile", "fn boxedWithNull ()[Ljava/lang/Integer;", "return[]", "nullable"},
            {"fx.Service", "fn <init> (Ljava/lang/String;Ljava/util/List;)V", "param 0", "nonnull"},
            {"fx.Service", "fn <init> (Ljava/lang/String;Ljava/util/List;)V", "param 1<0>", "nonnull"},
            {"fx.Wildcards", "fn numbers ()Ljava/util/List;", "return<0>?", "nonnull"},
        };
        for (String[] r : rows) expected.put(k(r[0], r[1], r[2]), r[3]);
        Check.that(eff.equals(expected), "the effective contracts are EXACTLY the " + expected.size() + " expected (nothing more, nothing less); differences: "
                + diff(expected, eff));
        Check.that("nonnull".equals(eff.get(k("fx.Wildcards", "fn numbers ()Ljava/util/List;", "return<0>?"))), "a wildcard bound is addressed with ? (List<? extends Number>)");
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
        StubReader agree = new StubReader(LIB, V, StubTest.class.getClassLoader());
        agree.read(same);
        Check.that(agree.effective().size() == 1 && agree.diagnostics.isEmpty(), "a stub that agrees with the annotation is fine");

        // 4b. Contradictory Java annotations, and the order stubs are read in does not matter.
        StubReader contra = reader(V, "bad/contradictory.stub");
        contra.effective();
        Check.that(count(contra, "U0401") == 1 && contra.diagnostics.get(0).message().contains("contradict"), "two contradictory Java annotations: U0401 even with `override`: " + contra.diagnostics);
        StubReader reversed = reader(V, "bad/conflict-b.stub", "bad/conflict-a.stub");
        reversed.effective();
        Check.that(count(reversed, "U0401") == 1, "the same conflict in the other reading order");
        StubReader overrideFirst = reader(V, "bad/override.stub", "fx.stub");
        Check.that(overrideFirst.effective().get(k("fx.NullReturns", "fn honest ()Ljava/lang/String;", "return")).equals("nullable"), "override wins whichever file is read first");

        // 4c. A stub names the library it is for.
        StubReader foreign = reader(V, "bad/other-library.stub");
        Check.that(foreign.effective().isEmpty() && foreign.diagnostics.isEmpty(), "a stub for another library is ignored, even for a class with the same name");
        StubReader unknown = reader("not-a-version", "fx.stub");
        Check.that(unknown.effective().isEmpty() && unknown.diagnostics.isEmpty(), "an unknown library version gets no stubs (never wrong ones)");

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

        StubReader inner = reader(V, "bad/inner-ctor.stub");
        inner.effective();
        Check.that(inner.diagnostics.isEmpty() && inner.effective().size() == 1,
                "parameter indices are JVM-aligned: an inner constructor's parameter 0 is the outer instance, so `label` is `param 1`: " + inner.diagnostics);
        StubReader lower = reader(V, "bad/wildcard-lower.stub");
        lower.effective();
        Check.that(count(lower, "U0402") == 2 && lower.diagnostics.get(0).message().contains("lower bound") && lower.diagnostics.get(1).message().contains("not a wildcard"),
                "a `? super` bound cannot be addressed yet, and ? on a non-wildcard is refused: " + lower.diagnostics);

        // 6b. Hostile input becomes diagnostics, never an exception.
        Path huge = Files.createTempFile("huge", ".stub");
        Files.write(huge, new byte[StubReader.MAX_FILE_BYTES + 1]);
        StubReader big = new StubReader(LIB, V, StubTest.class.getClassLoader());
        big.read(huge);
        Check.that(count(big, "U0403") == 1, "a file over 1 MB is refused: " + big.diagnostics);
        Path binary = Files.createTempFile("binary", ".stub");
        Files.write(binary, new byte[] {(byte) 0xff, (byte) 0xfe, 0, 1, 2});
        StubReader bin = new StubReader(LIB, V, StubTest.class.getClassLoader());
        bin.read(binary);
        Check.that(count(bin, "U0403") == 1, "invalid UTF-8 is refused, not thrown: " + bin.diagnostics);
        Path wild = Files.createTempFile("wild", ".stub");
        Files.writeString(wild, "stubs 1\nlibrary org.example:fx-lib [1.0,2.0)\nclass fx.Legacy\n  fn orEmpty (Ljava/lang/String;)Ljava/lang/String;\n    param 99999999999 nullable\n    return"
                + "<1><1><1><1><1><1><1><1><1><1><1><1><1><1><1><1><1><1> nullable\n" + "x".repeat(StubReader.MAX_LINE + 1) + "\n");
        StubReader w = new StubReader(LIB, V, StubTest.class.getClassLoader());
        w.read(wild);
        Check.that(count(w, "U0403") == 3, "a huge index, a path of 18 steps and a 2001-character line: 3 x U0403: " + w.diagnostics);
        Check.that(!StubReader.validRange("(1.5)") && !StubReader.validRange("[,]") && !StubReader.validRange("[1.0,2.0") && !StubReader.validRange("[a.b,2.0)"), "invalid ranges are refused");

        // 7. Ranges.
        Check.that(StubReader.inRange("1.0", "[1.0,2.0)") && !StubReader.inRange("2.0", "[1.0,2.0)") && StubReader.inRange("1.9.9", "[1.0,2.0)"), "range [1.0,2.0)");
        Check.that(StubReader.inRange("5", "(1.0,)") && !StubReader.inRange("1.0", "(1.0,)") && StubReader.inRange("1.5", "[1.5]"), "open ranges and a single version");
        Check.that(!StubReader.inRange("1.0-rc1", "[1.0,2.0)") && StubReader.inRange("1.0-rc1", "[1.0-rc1,)") && !StubReader.inRange("2.0-SNAPSHOT", "[2.0,3.0)"),
                "Maven ordering: 1.0-rc1 comes before 1.0, and 2.0-SNAPSHOT before 2.0");
        Check.that(StubReader.inRange("1.0-alpha2", "[1.0-alpha1,1.0-beta1)") && !StubReader.inRange("1.0-beta1", "[1.0-alpha1,1.0-beta1)"), "alpha < beta");
        Check.that(!StubReader.inRange("abc", "[1.0,2.0)") && !StubReader.inRange("1.0.x", "[1.0,2.0)") && !StubReader.inRange("1.0-weird", "[1.0,2.0)"), "text that is not a version is in no range");

        Check.finish("StubTest");
    }
}
