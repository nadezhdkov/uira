package uirac;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * The command line of the prototype compiler.
 *
 * <pre>
 * uirac [build] [--jdk HOME] [--cp jar|dir]... [--stub file]... [--ir] -d OUT src     compile to class files
 * uirac check   [--jdk HOME] [--cp jar|dir]... [--stub file]... src                   report errors, write nothing
 * uirac run     [--jdk HOME] [--rt DIR] [--cp jar|dir]... [--stub file]... src [-- args...]
 *                                                                                    compile and run `fn main` on the target JDK
 * </pre>
 *
 * `src` is a file or a folder (every `.uira` below it). `--jdk` defaults to `$UIRA_JDK`, then `$JAVA_HOME`: it is the TARGET JDK (21), whose
 * classes the program is read against and whose `java` runs it. `--rt` (default `$UIRA_RT`) is the folder with the compiled `uira.rt` runtime.
 * Exit code: 0 compiled (for `run`: the program's own exit code), 1 diagnostics, 2 usage.
 */
public final class Main {
    private static final String USAGE = """
            usage: uirac [build] [--jdk HOME] [--cp jar]... [--stub file]... [--ir] -d OUT src
                   uirac check [--jdk HOME] [--cp jar]... [--stub file]... src
                   uirac run   [--jdk HOME] [--rt DIR] [--cp jar]... [--stub file]... src [-- args...]
            """;

    public static void main(String[] a) throws Exception {
        List<String> args = new ArrayList<>(List.of(a));
        String command = "build";
        if (!args.isEmpty() && List.of("build", "check", "run").contains(args.get(0))) command = args.remove(0);
        Path jdk = null, out = null, src = null, rt = null;
        List<Path> cp = new ArrayList<>(), stubs = new ArrayList<>();
        List<String> programArgs = new ArrayList<>();
        boolean ir = false;
        for (int k = 0; k < args.size(); k++) {
            String arg = args.get(k);
            switch (arg) {
                case "--jdk", "--rt", "--cp", "--stub", "-d" -> {
                    if (k + 1 >= args.size()) usage("`" + arg + "` needs a value");
                    Path value = Path.of(args.get(++k));
                    switch (arg) {
                        case "--jdk" -> jdk = value;
                        case "--rt" -> rt = value;
                        case "--cp" -> cp.add(value);
                        case "--stub" -> stubs.add(value);
                        default -> out = value;
                    }
                }
                case "--ir" -> ir = true;
                case "--" -> {
                    if (!command.equals("run")) usage("`--` (arguments for the program) only goes with `run`");
                    programArgs.addAll(args.subList(k + 1, args.size()));
                    k = args.size();
                }
                default -> {
                    if (arg.startsWith("-")) usage("unknown option `" + arg + "`");
                    if (src != null) usage("more than one source: `" + src + "` and `" + arg + "`");
                    src = Path.of(arg);
                }
            }
        }
        if (out != null && !command.equals("build")) usage("`-d` only goes with `build`");
        if (ir && !command.equals("build")) usage("`--ir` only goes with `build`");
        if (rt != null && !command.equals("run")) usage("`--rt` only goes with `run`");
        if (jdk == null) { String env = System.getenv("UIRA_JDK") != null ? System.getenv("UIRA_JDK") : System.getenv("JAVA_HOME"); if (env != null) jdk = Path.of(env); }
        if (rt == null && System.getenv("UIRA_RT") != null) rt = Path.of(System.getenv("UIRA_RT"));
        if (src == null) usage("no source given");
        if (jdk == null) usage("no JDK: give `--jdk` or set UIRA_JDK or JAVA_HOME");
        if (command.equals("build") && out == null) usage("`build` needs `-d OUT`");
        if (command.equals("run") && rt == null) usage("`run` needs `--rt DIR` (the compiled uira.rt) or UIRA_RT");
        switch (command) {
            case "check" -> System.exit(build(src, null, jdk, cp, stubs, false).code());
            case "run" -> System.exit(runProgram(src, jdk, rt, cp, stubs, programArgs));
            default -> System.exit(run(src, out, jdk, cp, stubs, ir));
        }
    }

    private static void usage(String why) {
        System.err.println("error: " + why);
        System.err.print(USAGE);
        System.exit(2);
    }

    /** Whether the stubs that ship with the compiler (`java.base.stub`) are read. The tests of the stub mechanism turn it off so that they see a JDK with no contracts. */
    public static boolean shippedStubs = true;

    /** What a build produced: the exit code and, when it compiled, the class that has `fn main` (dotted), or null. */
    public record Built(int code, String mainClass) {}

    /** Compiles one file or a folder of them (every `.uira` below it, in name order). Paths in diagnostics are relative to the folder. */
    public static int run(Path src, Path out, Path jdk, List<Path> cp, List<Path> stubs, boolean printIr) throws Exception {
        return build(src, out, jdk, cp, stubs, printIr).code();
    }

    /** Like `run`, with `out == null` for "check only". */
    public static Built build(Path src, Path out, Path jdk, List<Path> cp, List<Path> stubs, boolean printIr) throws Exception {
        List<Compiler.Source> sources = new ArrayList<>();
        if (Files.isDirectory(src)) {
            try (var walk = Files.walk(src)) {
                for (Path p : (Iterable<Path>) walk.filter(f -> f.toString().endsWith(".uira")).sorted()::iterator)
                    sources.add(new Compiler.Source(src.relativize(p).toString().replace(File.separatorChar, '/'), Files.readString(p)));
            }
            if (sources.isEmpty()) { System.err.println("error: no .uira file under " + src); return new Built(1, null); }
        } else if (Files.isRegularFile(src)) sources.add(new Compiler.Source(src.getFileName().toString(), Files.readString(src)));
        else { System.err.println("error: " + src + " is not a file or a folder"); return new Built(1, null); }
        try (JavaIndex java = new JavaIndex()) {
            java.addJdk(jdk);
            for (Path p : cp) java.addClasspath(p);
            if (shippedStubs) try (var in = Main.class.getResourceAsStream("java.base.stub")) {          // the stubs that ship with the compiler, then the program's own
                if (in == null) { System.err.println("error: the compiler's own java.base.stub is missing"); return new Built(1, null); }
                java.addStub("java.base.stub", new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
            }
            for (Path s : stubs) java.addStub(s);
            Compiler.Result r = Compiler.compile(sources, java);
            if (!r.diags().isEmpty()) { for (Diag d : r.diags()) System.err.println(d.render(sources.get(0).name())); return new Built(1, null); }
            String mainClass = null;
            for (Ir.File ir : r.files()) {
                if (printIr) System.out.print(Ir.print(ir));
                boolean hasMain = ir.fns().stream().anyMatch(f -> f.name().equals("main") && f.params().isEmpty() && f.ret() == Ty.Prim.UNIT);
                if (hasMain && mainClass == null) mainClass = (ir.pkg().isEmpty() ? "" : ir.pkg() + ".") + ir.className();
                if (out == null) continue;
                for (var cls : Emitter.emitAll(ir, r.superOf(), r.interfaces()).entrySet()) {
                    Path target = out.resolve(cls.getKey() + ".class");
                    Files.createDirectories(target.getParent());
                    Files.write(target, cls.getValue());
                }
            }
            return new Built(0, mainClass);
        }
    }

    /** Compiles into a temporary folder and runs `fn main` with the target JDK's `java -Xverify:all`; returns the program's exit code. */
    public static int runProgram(Path src, Path jdk, Path rt, List<Path> cp, List<Path> stubs, List<String> programArgs) throws Exception {
        Path out = Files.createTempDirectory("uira-run");
        try {
            Built b = build(src, out, jdk, cp, stubs, false);
            if (b.code() != 0) return b.code();
            if (b.mainClass() == null) { System.err.println("error: no `fn main()` in " + src); return 1; }
            StringBuilder path = new StringBuilder(out.toString()).append(File.pathSeparator).append(rt);
            for (Path p : cp) path.append(File.pathSeparator).append(p);
            List<String> cmd = new ArrayList<>(List.of(jdk.resolve("bin/java").toString(), "-Xverify:all", "-cp", path.toString(), b.mainClass()));
            cmd.addAll(programArgs);
            Process p = new ProcessBuilder(cmd).inheritIO().start();
            return p.waitFor();
        } finally {
            try (var walk = Files.walk(out)) { for (Path p : (Iterable<Path>) walk.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(p); }
        }
    }
}
