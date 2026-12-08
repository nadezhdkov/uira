package shop;

import fx.Db;
import java.sql.SQLException;
import uira.rt.Boundary;
import uira.rt.NonNull;
import uira.rt.Result;

/**
 * What the compiler must emit for `shop/orders.uira`. The Uira source is in `fixtures/uira/orders.uira.txt`.
 * Written by hand here so the ABI can be tested with javac before the compiler exists.
 */
public final class OrdersFile {
    private OrdersFile() {}

    public static @NonNull Result<@NonNull Lookup, @NonNull Throwable> find(@NonNull Db<@NonNull Order> db, @NonNull String raw) {
        Boundary.nonNull(db, "OrdersFile.find.db");
        Boundary.nonNull(raw, "OrdersFile.find.raw");
        long id;
        try {
            id = Long.parseLong(raw);        // raw.toLongOrNull() ?? return ...
        } catch (NumberFormatException e) {
            return new Result.Ok<>(new Lookup.Invalid("bad id: " + raw));
        }
        Order order;                           // the Java call returns Order or null, so Uira sees ?Order
        try {
            order = db.find(id);               // (try[SQLException] db.find(id))
        } catch (SQLException e) {
            return new Result.Err<>(e);        // the original exception, stack trace and all
        }
        return new Result.Ok<>(order != null ? new Lookup.Found(order) : Lookup.Missing.INSTANCE);
    }

    /** `let l = find(db, raw)?` followed by a use: the `?` returns the same `Err` object, retyped. */
    public static @NonNull Result<@NonNull String, @NonNull Throwable> describe(@NonNull Db<@NonNull Order> db, @NonNull String raw) {
        return describeFrom(find(db, raw));
    }

    /** The part of `describe` after `find`: an `Err` comes back as the very same object. */
    public static @NonNull Result<@NonNull String, @NonNull Throwable> describeFrom(@NonNull Result<@NonNull Lookup, @NonNull Throwable> r) {
        if (r instanceof Result.Err<Lookup, Throwable> err) return retype(err);
        Lookup l = ((Result.Ok<Lookup, Throwable>) r).value();
        return new Result.Ok<>(switch (l) {
            case Lookup.Found f -> "found " + f.order().id();
            case Lookup.Missing m -> "missing";
            case Lookup.Invalid i -> "invalid " + i.reason();
        });
    }

    /** The privileged retyping of ADR 0002: legal only because `Err` is immutable and holds no `T`. */
    @SuppressWarnings("unchecked")
    private static <U, T> Result<U, Throwable> retype(Result.Err<T, Throwable> err) {
        return (Result<U, Throwable>) (Result<?, ?>) err;
    }
}
