import java.io.*;
import java.nio.file.*;
import java.util.*;
import uirac.Main;

/** Every error code the prototype produces has a program that produces it, and nothing else. Runs on JDK 25. */
public final class CompilerTest {
    static int passed, failed;
    static Path jdk21, tests;

    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    /** Compiles `file`; returns the exit code and what the compiler printed to stderr. */
    static Map.Entry<Integer, String> compile(String file, String... stubs) throws Exception {
        PrintStream old = System.err;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setErr(new PrintStream(buf, true));
        int code;
        try {
            code = Main.run(tests.resolve(file), Files.createTempDirectory("uirac"), jdk21,
                    List.of(Path.of(System.getProperty("lib"))), Arrays.stream(stubs).map(tests::resolve).toList(), false);
        } finally { System.setErr(old); }
        return Map.entry(code, buf.toString());
    }

    static Map.Entry<Integer, String> compileDir(Path dir) throws Exception {
        PrintStream old = System.err;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setErr(new PrintStream(buf, true));
        int code;
        try { code = Main.run(dir, Files.createTempDirectory("uirac"), jdk21, List.of(Path.of(System.getProperty("lib"))), List.of(), false); }
        finally { System.setErr(old); }
        return Map.entry(code, buf.toString());
    }

    static void rejects(String file, String code, int line, String... stubs) throws Exception {
        var r = compile("bad/" + file + ".uira", stubs);
        String errs = r.getValue();
        long count = errs.lines().filter(l -> l.contains(": error[")).count();
        that(r.getKey() == 1 && errs.contains("error[" + code + "]") && errs.contains(file + ".uira:" + line + ":") && count == 1,
                file + ": exactly one error, " + code + " at line " + line + ", got:\n" + errs);
    }

    public static void main(String[] a) throws Exception {
        jdk21 = Path.of(a[0]);
        tests = Path.of(a[1]);

        var ok = compile("ok/greetings.uira", "stubs/jdk.stub", "stubs/lib.stub");
        that(ok.getKey() == 0 && ok.getValue().isEmpty(), "greetings.uira compiles with its stubs: " + ok.getValue());

        // Without the stubs, the same program is rejected where a Java result is used as non-null.
        var bare = compile("ok/greetings.uira");
        that(bare.getKey() == 1 && bare.getValue().contains("error[U0304]") && bare.getValue().contains("error[U0301]"),
                "without stubs every Java result is ?T: the same file fails with U0304 and U0301:\n" + bare.getValue());

        rejects("nullable_receiver", "U0304", 3);
        rejects("nullable_as_nonnull", "U0301", 3);
        rejects("nullable_argument", "U0301", 3);
        rejects("no_stub_chain", "U0304", 3);
        rejects("null_into_nonnull", "U0301", 3);
        rejects("type_mismatch", "U0202", 3);
        rejects("missing_return", "U0210", 2);
        rejects("unknown_name", "U0201", 3);
        rejects("unknown_method", "U0203", 3);
        rejects("always_false", "U0305", 3);
        rejects("narrowing_lost", "U0304", 4);
        rejects("int_overflow_literal", "U0102", 3);
        rejects("syntax", "U0101", 2);
        rejects("unsupported", "U0901", 2);
        rejects("unreachable", "U0211", 4);
        // The compiler reads the TARGET JDK (21), not the JDK it runs on (25): Math.powExact(int, int) exists only in 25.
        rejects("not_in_target_jdk", "U0203", 3);
        // The same program that failed for lack of a stub passes with it.
        var chain = compile("bad/no_stub_chain.uira", "stubs/jdk.stub");
        that(chain.getKey() == 0, "no_stub_chain compiles once the stub says trim() is non-null: " + chain.getValue());

        // Stub diagnostics.
        var conflict = compile("ok/greetings.uira", "stubs/jdk.stub", "stubs/conflict.stub", "stubs/lib.stub");
        that(conflict.getKey() == 1 && conflict.getValue().contains("error[U0401]") && conflict.getValue().contains("jdk.stub:6") && conflict.getValue().contains("conflict.stub:5"),
                "two stubs that disagree: U0401 naming both lines:\n" + conflict.getValue());
        var nomember = compile("ok/greetings.uira", "stubs/jdk.stub", "stubs/nomember.stub", "stubs/lib.stub");
        that(nomember.getKey() == 1 && nomember.getValue().contains("error[U0402]") && nomember.getValue().contains("trimm"), "a stub for a method the class does not have: U0402:\n" + nomember.getValue());

        // Programs of several files: each folder under multi/bad has an `expect` file with one `CODE file:line` per error, and the
        // compiler must print exactly those, in that order, every time.
        try (var dirs = Files.list(tests.resolve("multi/bad"))) {
            for (Path dir : (Iterable<Path>) dirs.sorted()::iterator) {
                List<String> want = Files.readAllLines(dir.resolve("expect")).stream().filter(l -> !l.isBlank()).toList();
                var first = compileDir(dir);
                var second = compileDir(dir);
                List<String> got = first.getValue().lines().filter(l -> l.contains(": error[")).map(l -> {
                    String[] p = l.split(":", 3);
                    return l.substring(l.indexOf("error[") + 6, l.indexOf(']', l.indexOf("error["))) + " " + p[0] + ":" + p[1];
                }).toList();
                that(first.getKey() == 1 && got.equals(want), "multi/bad/" + dir.getFileName() + ": expected " + want + ", got " + got + "\n" + first.getValue());
                that(first.getValue().equals(second.getValue()), "multi/bad/" + dir.getFileName() + ": the diagnostics are the same on every run");
            }
        }
        var multi = compileDir(tests.resolve("multi/ok/calls"));
        that(multi.getKey() == 0 && multi.getValue().isEmpty(), "multi/ok/calls compiles: " + multi.getValue());

        // The IR is what the golden file says.
        PrintStream old = System.out;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true));
        int exit;
        try { exit = Main.run(tests.resolve("ok/greetings.uira"), Files.createTempDirectory("uirac"), jdk21, List.of(Path.of(System.getProperty("lib"))),
                List.of(tests.resolve("stubs/jdk.stub"), tests.resolve("stubs/lib.stub")), true); }
        finally { System.setOut(old); }
        Path golden = tests.resolve("ok/greetings.ir");
        that(exit == 0 && !buf.toString().isEmpty(), "--ir compiles and prints");
        if ("1".equals(System.getenv("UIRA_BLESS"))) { Files.writeString(golden, buf.toString()); System.out.println("blessed " + golden + ": read `git diff`"); }
        else that(buf.toString().equals(Files.readString(golden)), "the typed IR of greetings.uira equals ok/greetings.ir (UIRA_BLESS=1 to regenerate)");

        System.out.println("CompilerTest: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
