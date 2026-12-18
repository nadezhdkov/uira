package uira.rt;

/** Checked `Int` arithmetic (ADR 0005): overflow is a panic, never a wrap. The wrapping operators (`+%`, `-%`, `*%`) are plain JVM instructions and need no helper. */
public final class Ints {
    private Ints() {}

    /**
     * `Int.parse(text)`: an optional sign and one or more ASCII digits, nothing else (no spaces, no other scripts' digits), and the value must fit an `Int`.
     * Anything else is an `Err` with the message `not a number: <text>`.
     */
    public static Result<Object, Error> parse(String text) {
        int n = text.length(), i = n > 0 && (text.charAt(0) == '-' || text.charAt(0) == '+') ? 1 : 0;
        boolean digits = i < n;
        for (int k = i; k < n && digits; k++) digits = text.charAt(k) >= '0' && text.charAt(k) <= '9';
        if (digits) {
            try { return Result.ok(Integer.parseInt(text)); }
            catch (NumberFormatException e) { /* out of range: the same error */ }
        }
        return Result.err(new Failure("not a number: " + text));
    }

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
