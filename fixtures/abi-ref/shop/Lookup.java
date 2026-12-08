package shop;

import uira.rt.Boundary;

/** `enum Lookup { Found(order: Order)  Missing  Invalid(reason: String) }` as a sealed class, per ADR 0002. */
public abstract sealed class Lookup permits Lookup.Found, Lookup.Missing, Lookup.Invalid {
    private Lookup() {}

    public static final class Found extends Lookup {
        private final Order order;

        public Found(Order order) { this.order = Boundary.nonNull(order, "Lookup.Found.order"); }

        public Order order() { return order; }

        @Override public boolean equals(Object o) { return o instanceof Found f && f.order.equals(order); }

        @Override public int hashCode() { return order.hashCode(); }

        @Override public String toString() { return "Found(order: " + order + ")"; }
    }

    public static final class Missing extends Lookup {
        public static final Missing INSTANCE = new Missing();

        private Missing() {}

        @Override public String toString() { return "Missing"; }
    }

    public static final class Invalid extends Lookup {
        private final String reason;

        public Invalid(String reason) { this.reason = Boundary.nonNull(reason, "Lookup.Invalid.reason"); }

        public String reason() { return reason; }

        @Override public boolean equals(Object o) { return o instanceof Invalid i && i.reason.equals(reason); }

        @Override public int hashCode() { return reason.hashCode(); }

        @Override public String toString() { return "Invalid(reason: " + reason + ")"; }
    }
}
