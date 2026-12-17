import uira.rt.*;
import uira.rt.Error;

/** Java 21 calling Uira functions that take and return `Result` (ADR 0002, 0003): the sealed class, the same objects, hostile values stopped. */
public final class ResultCaller {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] a) throws Exception {
        Result<Integer, Error> ok = results.MainFile.parse("abc");
        that(ok instanceof Result.Ok<Integer, Error> o && o.value() == 3, "`-> !Int` returns Result.Ok(3): " + ok);
        Result<Integer, Error> err = results.MainFile.parse("");
        that(err instanceof Result.Err<Integer, Error> e && e.error() instanceof Failure && e.error().message().equals("empty"), "`fail(\"empty\")` is Err(Failure): " + err);

        Result<Integer, results.Oops> five = new Result.Ok<>(5);
        Result<String, results.Oops> out = results.MainFile.through(five);
        that(out instanceof Result.Ok<String, results.Oops> o && o.value().equals("n=5"), "`?` gives the value: " + out);
        results.Oops io = new results.Oops("io");
        Result<Integer, results.Oops> bad = new Result.Err<>(io);
        Result<String, results.Oops> back = results.MainFile.through(bad);
        that(back == (Result) bad, "`?` returns the very same Err object");

        Result<Integer, results.Oops> wrong = new Result.Err(new Failure("not an Oops"));
        try { results.MainFile.through(wrong); that(false, "an Err of the wrong class passed `?`"); }
        catch (BoundaryViolation v) { that(v.getMessage().contains("uira.rt.Failure"), "a wrong Err is stopped at `?`: " + v.getMessage()); }

        try { results.MainFile.through(null); that(false, "null for a Result parameter"); }
        catch (BoundaryViolation v) { that(true, "null for a Result parameter is stopped"); }

        Result<String, results.Oops> nullOk = new Result.Ok<>(null);
        try { results.MainFile.describe(nullOk); that(false, "Ok(null) read as a String"); }
        catch (BoundaryViolation v) { that(v.getMessage().contains("Result.Ok.value"), "Ok(null) is stopped where the payload is read: " + v.getMessage()); }
        that(results.MainFile.describe(new Result.Ok<>("fine")).equals("fine") && results.MainFile.describe(new Result.Err<>(io)).equals("err"), "match on a Java-built Result");

        Result<Unit, results.Oops> unitOk = new Result.Ok<>(Unit.INSTANCE);
        that(results.MainFile.unit(unitOk) instanceof Result.Ok, "a Unit result");
        Result<Unit, results.Oops> unitErr = new Result.Err<>(io);
        that(results.MainFile.unit(unitErr) == (Result) unitErr, "a Unit result propagates the same Err");

        System.out.println("ResultCaller: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
