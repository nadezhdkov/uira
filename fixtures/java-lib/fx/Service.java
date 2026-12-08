package fx;

import java.util.List;

/** A class with a constructor, for stubs on `<init>`. */
public class Service {
    public Service(String name, List<String> tags) {}

    /** An inner class: its constructor takes the outer instance first, which reflection does not always show. */
    public class Inner {
        public Inner(String label) {}
    }
}
