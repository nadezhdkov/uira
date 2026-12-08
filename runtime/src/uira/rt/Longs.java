package uira.rt;

/** Checked `Long` arithmetic (ADR 0005): overflow is a panic, never a wrap. The wrapping operators are plain JVM instructions. */
public final class Longs {
    private Longs() {}

    public static long add(long a, long b) {
        long r = a + b;
        if (((a ^ r) & (b ^ r)) < 0) throw new Panic("integer overflow");
        return r;
    }

    public static long sub(long a, long b) {
        long r = a - b;
        if (((a ^ b) & (a ^ r)) < 0) throw new Panic("integer overflow");
        return r;
    }

    public static long mul(long a, long b) {
        long hi = Math.multiplyHigh(a, b), lo = a * b;
        if (hi != (lo >> 63)) throw new Panic("integer overflow");
        return lo;
    }

    public static long div(long a, long b) {
        if (b == 0) throw new Panic("division by zero");
        if (a == Long.MIN_VALUE && b == -1) throw new Panic("integer overflow");
        return a / b;
    }

    /** The remainder has the sign of the dividend, like Java's `%`; `MIN % -1` is 0 and does not overflow. */
    public static long rem(long a, long b) {
        if (b == 0) throw new Panic("division by zero");
        return b == -1 ? 0 : a % b;
    }
}
