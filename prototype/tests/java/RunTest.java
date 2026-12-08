import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import uirac.Main;

/**
 * Compiles a program and RUNS it on JDK 21 with `-Xverify:all`, comparing standard output, the exit code and a fragment of standard error.
 *   tests/run/<case>/        main.uira, expected.out; optional expected.exit (default 0), expected.stderr (lines that stderr must contain), stubs.txt
 *   tests/m1/passing.txt     the M1 corpus cases the compiler is expected to pass already; the others are pending, not failing
 *   tests/m1/passing-bad.txt the same for tests/m1/bad/<case>/ (`expect`: one `CODE file:line` per line, exactly the errors the compiler must report)
 */
public final class RunTest {
    static int passed, failed;
    static Path jdk21, tests, m1, rtClasses;
    static String lib;

    /** The stubs of a case: the corpus ones (none when the case has a `no-stub` file) and the case's own `*.stub` files. */
    static List<Path> caseStubs(Path dir) throws IOException {
        List<Path> out = new ArrayList<>(Files.exists(dir.resolve("no-stub")) ? List.<Path>of() : extraStubs);
        try (var files = Files.list(dir)) { files.filter(f -> f.toString().endsWith(".stub")).sorted().forEach(out::add); }
        return out;
    }
    static List<Path> extraStubs = List.of();          // `corpus` mode: the stubs every case is compiled with

    static List<Path> classpath() { return Arrays.stream(lib.split(File.pathSeparator)).filter(s -> !s.isEmpty()).map(Path::of).toList(); }

    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    static void runCase(String label, Path dir) throws Exception {
        Path[] made = new Path[1];
        try { runCase(label, dir, made); } finally { if (made[0] != null) delete(made[0]); }
    }

    static void runCase(String label, Path dir, Path[] made) throws Exception {
        List<Path> stubs = caseStubs(dir);
        if (Files.exists(dir.resolve("stubs.txt"))) for (String l : Files.readAllLines(dir.resolve("stubs.txt"))) if (!l.isBlank()) stubs.add(tests.resolve(l.trim()));
        Path out = Files.createTempDirectory("uirarun");
        made[0] = out;
        PrintStream oldErr = System.err;
        ByteArrayOutputStream cerr = new ByteArrayOutputStream();
        System.setErr(new PrintStream(cerr, true));
        int code;
        try { code = Main.run(dir, out, jdk21, classpath(), stubs, false); } finally { System.setErr(oldErr); }
        if (code != 0) { that(false, label + ": does not compile:\n" + cerr); return; }
        String entryPkg;
        Path mainFile;
        try (var walk = Files.walk(dir)) { mainFile = walk.filter(p -> p.getFileName().toString().equals("main.uira")).findFirst().orElseThrow(); }
        entryPkg = Files.readAllLines(mainFile).stream().filter(l -> l.startsWith("package ")).findFirst().orElseThrow().substring(8).trim();
        Process pr = new ProcessBuilder(jdk21.resolve("bin/java").toString(), "-Xverify:all", "-cp", out + File.pathSeparator + rtClasses + File.pathSeparator + lib, entryPkg + ".MainFile")
                .redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null"))).start();
        // Both streams are drained on their own threads, so a program that hangs hits the deadline instead of blocking the read.
        var outF = java.util.concurrent.CompletableFuture.supplyAsync(() -> { try { return new String(pr.getInputStream().readAllBytes()); } catch (IOException e) { return ""; } });
        var errF = java.util.concurrent.CompletableFuture.supplyAsync(() -> { try { return new String(pr.getErrorStream().readAllBytes()); } catch (IOException e) { return ""; } });
        if (!pr.waitFor(30, TimeUnit.SECONDS)) { pr.destroyForcibly(); that(false, label + ": timed out after 30 seconds"); return; }
        String stdout = outF.get(5, TimeUnit.SECONDS), stderr = errF.get(5, TimeUnit.SECONDS);
        int wantExit = Files.exists(dir.resolve("expected.exit")) ? Integer.parseInt(Files.readString(dir.resolve("expected.exit")).trim()) : 0;
        that(pr.exitValue() == wantExit, label + ": exit code " + pr.exitValue() + ", expected " + wantExit + "\n" + stderr);
        that(stdout.equals(Files.readString(dir.resolve("expected.out"))), label + ": standard output is `" + stdout + "`, expected `" + Files.readString(dir.resolve("expected.out")) + "`");
        if (Files.exists(dir.resolve("expected.stderr")))
            for (String want : Files.readAllLines(dir.resolve("expected.stderr")))
                if (!want.isBlank()) that(stderr.contains(want), label + ": standard error lacks `" + want + "`:\n" + stderr);
    }

    /** The errors a program must produce, exactly: `CODE file:line` lines, compared as a sorted list. */
    static void badCase(String label, Path dir) throws Exception {
        List<String> want = new ArrayList<>();
        for (String l : Files.readAllLines(dir.resolve("expect"))) if (!l.isBlank()) want.add(l.trim());
        Collections.sort(want);
        Path out = Files.createTempDirectory("uirabad");
        PrintStream oldErr = System.err;
        ByteArrayOutputStream cerr = new ByteArrayOutputStream();
        System.setErr(new PrintStream(cerr, true));
        int code;
        try { code = Main.run(dir, out, jdk21, classpath(), caseStubs(dir), false); } finally { System.setErr(oldErr); }
        try {
        List<String> got = new ArrayList<>();
        var m = java.util.regex.Pattern.compile("(?m)^(\\S+?):(\\d+):\\d+: error\\[(U\\d+)\\]").matcher(cerr.toString());
        while (m.find()) got.add(m.group(3) + " " + m.group(1) + ":" + m.group(2));
        Collections.sort(got);
        that(code == 1, label + ": exit code " + code + ", expected 1");
        that(got.equals(want), label + ": errors " + got + ", expected " + want + "\n" + cerr);
        try (var files = Files.list(out)) { that(files.findAny().isEmpty(), label + ": wrote class files although it has errors"); }
        } finally { delete(out); }
    }

    static void delete(Path dir) throws IOException {
        try (var walk = Files.walk(dir)) { for (Path p : (Iterable<Path>) walk.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(p); }
    }

    /** `RunTest corpus JDK DIR RT CLASSPATH STUBS`: only the cases a corpus lists as passing (`DIR/passing.txt`, `DIR/passing-bad.txt`), against a classpath and stubs (path-separated). */
    static void corpus(String[] a) throws Exception {
        jdk21 = Path.of(a[1]); Path dir = Path.of(a[2]); rtClasses = Path.of(a[3]); lib = a[4];
        extraStubs = Arrays.stream(a[5].split(File.pathSeparator)).filter(s -> !s.isEmpty()).map(Path::of).toList();
        String name = dir.getFileName().toString();
        Path list = dir.resolve("passing.txt"), badList = dir.resolve("passing-bad.txt");
        if (Files.exists(list)) for (String c : Files.readAllLines(list)) if (!c.isBlank()) runCase(name + "/" + c.trim(), dir.resolve("ok").resolve(c.trim()));
        if (Files.exists(badList)) for (String c : Files.readAllLines(badList)) if (!c.isBlank()) badCase(name + "/bad/" + c.trim(), dir.resolve("bad").resolve(c.trim()));
        System.out.println("RunTest corpus " + name + ": " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("corpus")) { corpus(a); return; }
        jdk21 = Path.of(a[0]); tests = Path.of(a[1]); m1 = Path.of(a[2]); rtClasses = Path.of(a[3]); lib = a[4];
        try (var dirs = Files.list(tests.resolve("run"))) {
            for (Path d : (Iterable<Path>) dirs.sorted()::iterator) runCase("run/" + d.getFileName(), d);
        }
        for (String name : Files.readAllLines(m1.resolve("passing.txt"))) if (!name.isBlank()) runCase("m1/" + name.trim(), m1.resolve("ok").resolve(name.trim()));
        Path badList = m1.resolve("passing-bad.txt");
        if (Files.exists(badList)) for (String name : Files.readAllLines(badList)) if (!name.isBlank()) badCase("m1/bad/" + name.trim(), m1.resolve("bad").resolve(name.trim()));
        System.out.println("RunTest: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
