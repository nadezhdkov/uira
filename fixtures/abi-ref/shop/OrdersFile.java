package shop;

import fx.Db;
import java.sql.SQLException;
import uira.rt.Boundary;
import uira.rt.Error;
import uira.rt.Failure;
import uira.rt.NonNull;
import uira.rt.Result;

/**
 * What the compiler must emit for `shop/orders.uira`. The Uira source is in `fixtures/uira/orders.uira.txt`.
 * Written by hand here so the ABI can be tested with javac before the compiler exists.
 */
public final class OrdersFile {
    private OrdersFile() {}

    public static @NonNull Result<@NonNull Lookup, @NonNull Error> find(@NonNull Db<@NonNull Order> db, @NonNull String raw) {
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
            order = db.find(id);               // db.find(id)
        } catch (SQLException e) {
            return new Result.Err<>(new Failure(e.getMessage()));        // the JDK exception becomes an error value: no stack trace is carried
        }
        return new Result.Ok<>(order != null ? new Lookup.Found(order) : Lookup.Missing.INSTANCE);
    }

    /** `let l = find(db, raw)?` followed by a use: the `?` returns the same `Err` object, retyped. */
    public static @NonNull Result<@NonNull String, @NonNull Error> describe(@NonNull Db<@NonNull Order> db, @NonNull String raw) {
        return describeFrom(find(db, raw));
    }

    /** The part of `describe` after `find`: an `Err` comes back as the very same object. */
    public static @NonNull Result<@NonNull String, @NonNull Error> describeFrom(@NonNull Result<@NonNull Lookup, @NonNull Error> r) {
        if (r instanceof Result.Err<Lookup, Error> err) return retype(err);
        Lookup l = ((Result.Ok<Lookup, Error>) r).value();
        return new Result.Ok<>(switch (l) {
            case Lookup.Found f -> "found " + f.order().id();
            case Lookup.Missing m -> "missing";
            case Lookup.Invalid i -> "invalid " + i.reason();
        });
    }

    /** The privileged retyping of ADR 0002: legal only because `Err` is immutable and holds no `T`. */
    @SuppressWarnings("unchecked")
    private static <U, T> Result<U, Error> retype(Result.Err<T, Error> err) {
        return (Result<U, Error>) (Result<?, ?>) err;
    }
}
