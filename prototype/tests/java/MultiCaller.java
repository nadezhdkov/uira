import java.lang.reflect.*;

/** Java 21 calling a program of five files in two packages: names resolved across files, and what `private` becomes. */
public final class MultiCaller {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    public static void main(String[] a) throws Exception {
        that(app.MainFile.run() == 17, "app.run: an import of util.total, a function of its own file, 7 + 10");
        that(app.EvenFile.even(10) && !app.EvenFile.even(7) && app.OddFile.odd(7), "mutual recursion between two files, no import");
        that(util.MoreFile.doubled(4) == 8, "a sibling file of the same package needs no import");
        that(util.MoreFile.later() == 42, "a forward reference to a file that comes later");
        that(util.SumFile.viaHidden() == 1, "a public function calls a private one of its file");
        Method hidden = util.SumFile.class.getDeclaredMethod("hidden");
        that(!Modifier.isPublic(hidden.getModifiers()) && !Modifier.isPrivate(hidden.getModifiers()) && Modifier.isStatic(hidden.getModifiers()), "`private` is a package-private static method of the file class (file-local is the compiler's rule, so classes of the file can call it)");
        Method total = util.SumFile.class.getMethod("total", int.class, int.class);
        that(Modifier.isPublic(total.getModifiers()), "`pub` is public");
        that(Modifier.isPublic(app.MainFile.class.getDeclaredMethod("localHelper").getModifiers()), "module-internal is emitted public (ADR 0004, provisional)");
        that(app.MainFile.class.getName().equals("app.MainFile") && util.MoreFile.class.getName().equals("util.MoreFile"), "file class names follow ADR 0002");
        that(p.AFile.useA() == 1 && p.CFile.useC() == 2, "a private function hides the visible one of the same name only in its own file");
        System.out.println("MultiCaller: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
