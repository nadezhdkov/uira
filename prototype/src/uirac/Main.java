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

    public static int run(Path src, Path out, Path jdk, List<Path> cp, List<Path> stubs, boolean printIr) throws Exception {
        String file = src.getFileName().toString();
        String name = file.substring(0, file.lastIndexOf('.'));
        List<Diag> diags = new ArrayList<>();
        Syntax.File ast;
        try { ast = Parser.parse(Files.readString(src)); }
        catch (Parser.ParseError e) { System.err.println(e.diag.render(file)); return 1; }
        try (JavaIndex java = new JavaIndex()) {
            java.addJdk(jdk);
            for (Path p : cp) java.addClasspath(p);
            for (Path s : stubs) java.addStub(s);
            Checker checker = new Checker(java);
            Ir.File ir = checker.check(ast, name);
            diags.addAll(java.diags);
            diags.addAll(checker.diags());
            diags.sort(Comparator.comparingInt(Diag::line).thenComparingInt(Diag::col));
            if (!diags.isEmpty()) { for (Diag d : diags) System.err.println(d.render(file)); return 1; }
            if (printIr) System.out.print(Ir.print(ir));
            Path target = out.resolve(ir.pkg().replace('.', '/')).resolve(ir.className() + ".class");
            Files.createDirectories(target.getParent());
            Files.write(target, Emitter.emit(ir));
            return 0;
        }
    }
}
