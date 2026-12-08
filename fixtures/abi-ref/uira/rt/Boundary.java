package uira.rt;

public final class Boundary {
    private Boundary() {}

    public static <T> T nonNull(T value, String where) {
        if (value == null) throw new BoundaryViolation(where);
        return value;
    }
}
