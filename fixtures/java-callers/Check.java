/** A tiny assertion helper: no test framework is installed, and none is needed yet. */
final class Check {
    static int failures = 0;
    static int count = 0;

    static void that(boolean condition, String what) {
        count++;
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    static <T extends Throwable> T throwsA(Class<T> type, Runnable action, String what) {
        count++;
        try {
            action.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) return type.cast(t);
            failures++;
            System.out.println("FAIL: " + what + ": expected " + type.getSimpleName() + " but got " + t);
            return null;
        }
        failures++;
        System.out.println("FAIL: " + what + ": nothing was thrown");
        return null;
    }

    static void finish(String name) {
        System.out.println(name + ": " + (count - failures) + "/" + count + " checks passed");
        if (failures > 0) System.exit(1);
    }
}
