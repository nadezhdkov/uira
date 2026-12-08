package uira.rt;

/** Checked `Int` arithmetic (ADR 0005): overflow is a panic, never a wrap. The wrapping operators (`+%`) arrive with PR 5. */
public final class Ints {
    private Ints() {}

    public static int add(int a, int b) {
        int r = a + b;
        if (((a ^ r) & (b ^ r)) < 0) throw new Panic("integer overflow");
        return r;
    }

    public static int sub(int a, int b) {
        int r = a - b;
        if (((a ^ b) & (a ^ r)) < 0) throw new Panic("integer overflow");
        return r;
    }
}
