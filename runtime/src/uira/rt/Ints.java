package uira.rt;

/** Checked `Int` arithmetic (ADR 0005): overflow is a panic, never a wrap. The wrapping operators (`+%`, `-%`, `*%`) are plain JVM instructions and need no helper. */
public final class Ints {
    private Ints() {}

    public static int add(int a, int b) {
        int r = a + b;
        if (((a ^ r) & (b ^ r)) < 0) throw new Panic("integer overflow");
        return r;
    }

    public static int mul(int a, int b) {
        long r = (long) a * b;
        if (r != (int) r) throw new Panic("integer overflow");
        return (int) r;
    }

    public static int div(int a, int b) {
        if (b == 0) throw new Panic("division by zero");
        if (a == Integer.MIN_VALUE && b == -1) throw new Panic("integer overflow");
        return a / b;
    }

    /** The remainder has the sign of the dividend, like Java's `%`; `MIN % -1` is 0 and does not overflow. */
    public static int rem(int a, int b) {
        if (b == 0) throw new Panic("division by zero");
        return b == -1 ? 0 : a % b;
    }

    public static int sub(int a, int b) {
        int r = a - b;
        if (((a ^ b) & (a ^ r)) < 0) throw new Panic("integer overflow");
        return r;
    }
}
