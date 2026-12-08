package uira.rt;

/** Java handed null (or something else the contract forbids) to code that was promised otherwise. */
public final class BoundaryViolation extends Panic {
    public BoundaryViolation(String where) { super("broken contract at " + where); }
}
