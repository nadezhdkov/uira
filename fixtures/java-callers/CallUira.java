import fx.Callbacks;
import fx.Db;
import java.sql.SQLException;
import java.util.Arrays;
import shop.Lookup;
import shop.Order;
import shop.OrdersFile;
import uira.rt.BoundaryViolation;
import uira.rt.Panic;
import uira.rt.Result;
import uira.rt.Unit;

/** Java calling the ABI of ADR 0002 (the direction Java -> Uira). */
public final class CallUira {
    static Db<Order> returning(Order o) { return id -> o; }

    public static void main(String[] args) throws Exception {
        Order ana = new Order(1, "Ana");

        // Success: a Lookup inside an Ok.
        Result<Lookup, Throwable> found = OrdersFile.find(returning(ana), "1");
        Check.that(found.isOk(), "find returns Ok for a row");
        Check.that(found instanceof Result.Ok<Lookup, Throwable> ok && ok.value() instanceof Lookup.Found f && f.order().equals(ana),
                "the Ok holds Found(order)");

        // The row is null: Missing, the singleton.
        Result<Lookup, Throwable> missing = OrdersFile.find(returning(null), "1");
        Check.that(((Result.Ok<Lookup, Throwable>) missing).value() == Lookup.Missing.INSTANCE, "a null row is Missing.INSTANCE");

        // Invalid input is a value, not an exception.
        Result<Lookup, Throwable> bad = OrdersFile.find(returning(ana), "x");
        Check.that(((Result.Ok<Lookup, Throwable>) bad).value() instanceof Lookup.Invalid i && i.reason().equals("bad id: x"),
                "bad input is Invalid, inside an Ok");

        // try[SQLException]: the same exception object, with its stack trace.
        SQLException boom = new SQLException("down");
        StackTraceElement[] traceBefore = boom.getStackTrace().clone();
        Result<Lookup, Throwable> failed = OrdersFile.find(id -> { throw boom; }, "1");
        Check.that(!failed.isOk(), "a thrown SQLException becomes Err");
        Check.that(((Result.Err<Lookup, Throwable>) failed).error() == boom, "Err holds the original exception object");
        Check.that(Arrays.equals(boom.getStackTrace(), traceBefore), "its stack trace is untouched");

        // Any other exception is not caught.
        IllegalStateException unexpected = new IllegalStateException("bug");
        Check.that(Check.throwsA(IllegalStateException.class, () -> OrdersFile.find(id -> { throw unexpected; }, "1"),
                "an unexpected exception propagates") == unexpected, "it propagates unchanged");

        // `?`: the same Err object comes back, retyped, with nothing allocated.
        Result<String, Throwable> described = OrdersFile.describe(id -> { throw boom; }, "1");
        Check.that(((Result.Err<String, Throwable>) described).error() == boom, "describe forwards the error");
        Result<Lookup, Throwable> input = new Result.Err<>(boom);
        Check.that((Object) OrdersFile.describeFrom(input) == input, "`?` returns the very same Err object, retyped, not a copy");
        Check.that(((Result.Ok<String, Throwable>) OrdersFile.describe(returning(ana), "1")).value().equals("found 1"), "describe on success");
        Check.that(((Result.Ok<String, Throwable>) OrdersFile.describe(returning(null), "1")).value().equals("missing"), "describe on a null row");

        // Java passes null into an API promised non-null: the boundary catches it before use.
        BoundaryViolation v = Check.throwsA(BoundaryViolation.class, () -> OrdersFile.find(returning(ana), null), "null argument");
        Check.that(v != null && v.getMessage().contains("OrdersFile.find.raw"), "the message names the broken contract");
        Check.throwsA(BoundaryViolation.class, () -> OrdersFile.find(null, "1"), "null db");
        Check.throwsA(Panic.class, () -> new Order(1, null), "a record rejects a null component, and it is a Panic");

        // Exhaustive switch over the sealed class, without a default branch.
        Check.that(label(Lookup.Missing.INSTANCE).equals("missing"), "switch on Missing");
        Check.that(label(new Lookup.Found(ana)).equals("found 1"), "switch on Found");
        Check.that(label(new Lookup.Invalid("r")).equals("invalid r"), "switch on Invalid");
        Check.throwsA(NullPointerException.class, () -> label(null), "a null switch selector is Java's NPE, not ours");

        // Records and variants have value semantics.
        Check.that(new Order(1, "Ana").equals(ana) && new Order(1, "Ana").hashCode() == ana.hashCode(), "record equality and hash");
        Check.that(new Lookup.Found(ana).equals(new Lookup.Found(new Order(1, "Ana"))), "variant equality");
        Check.that(ana.toString().equals("Order[id=1, customer=Ana]"), "record toString is Java's shape");

        // A callback written in Uira style: it checks what Java passes in.
        Callbacks.Handler upper = in -> uira.rt.Boundary.nonNull(in, "handler.in").toUpperCase();
        Check.that(Callbacks.call(upper, "a").equals("A"), "a callback works with a normal argument");
        Check.throwsA(BoundaryViolation.class, () -> Callbacks.callWithNull(upper), "Java passes null into a Uira callback");

        // The Unit singleton is a value.
        Check.that(Unit.INSTANCE == Unit.INSTANCE && Unit.INSTANCE.toString().equals("()"), "Unit.INSTANCE");

        Check.finish("CallUira");
    }

    static String label(Lookup l) {
        return switch (l) {
            case Lookup.Found f -> "found " + f.order().id();
            case Lookup.Missing m -> "missing";
            case Lookup.Invalid i -> "invalid " + i.reason();
        };
    }
}
