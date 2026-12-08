package uirac;

import java.nio.file.*;
import java.util.*;

/**
 * uirac [--jdk HOME] [--cp jar|dir]... [--stub file]... [--ir] -d OUT file.uira
 *
 * M0 prototype: the smallest compiler that reads Java the way ADR 0001 says and writes the ABI of ADR 0002.
 * Exit code: 0 compiled, 1 diagnostics, 2 usage.
 */
public final class Main {
    public static void main(String[] a) throws Exception {
        Path jdk = null, out = null, src = null;
        List<Path> cp = new ArrayList<>(), stubs = new ArrayList<>();
        boolean ir = false;
        for (int k = 0; k < a.length; k++) {
            switch (a[k]) {
                case "--jdk" -> jdk = Path.of(a[++k]);
                case "--cp" -> cp.add(Path.of(a[++k]));
                case "--stub" -> stubs.add(Path.of(a[++k]));
                case "--ir" -> ir = true;
                case "-d" -> out = Path.of(a[++k]);
                default -> src = Path.of(a[k]);
            }
        }
        if (src == null || out == null || jdk == null) { System.err.println("usage: uirac --jdk <target JDK home> [--cp jar]... [--stub file]... [--ir] -d <out> file.uira"); System.exit(2); }
        System.exit(run(src, out, jdk, cp, stubs, ir));
    }

    /** Compiles one file or a folder of them (every `.uira` below it, in name order). Paths in diagnostics are relative to the folder. */
    public static int run(Path src, Path out, Path jdk, List<Path> cp, List<Path> stubs, boolean printIr) throws Exception {
        List<Compiler.Source> sources = new ArrayList<>();
        if (Files.isDirectory(src)) {
            try (var walk = Files.walk(src)) {
                for (Path p : (Iterable<Path>) walk.filter(f -> f.toString().endsWith(".uira")).sorted()::iterator)
                    sources.add(new Compiler.Source(src.relativize(p).toString().replace(java.io.File.separatorChar, '/'), Files.readString(p)));
            }
            if (sources.isEmpty()) { System.err.println("error: no .uira file under " + src); return 1; }
        } else sources.add(new Compiler.Source(src.getFileName().toString(), Files.readString(src)));
        try (JavaIndex java = new JavaIndex()) {
            java.addJdk(jdk);
            for (Path p : cp) java.addClasspath(p);
            for (Path s : stubs) java.addStub(s);
            Compiler.Result r = Compiler.compile(sources, java);
            if (!r.diags().isEmpty()) { for (Diag d : r.diags()) System.err.println(d.render(sources.get(0).name())); return 1; }
            for (Ir.File ir : r.files()) {
                if (printIr) System.out.print(Ir.print(ir));
                for (var cls : Emitter.emitAll(ir, r.superOf(), r.interfaces()).entrySet()) {
                    Path target = out.resolve(cls.getKey() + ".class");
                    Files.createDirectories(target.getParent());
                    Files.write(target, cls.getValue());
                }
            }
            return 0;
        }
    }
}
