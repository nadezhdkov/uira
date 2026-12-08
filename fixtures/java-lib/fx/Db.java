package fx;

import java.sql.SQLException;

/** A repository as Java libraries write it: the result may be null, and the call may throw a checked exception. */
public interface Db<T> {
    /** @return the row, or null when there is none (no annotation says so). */
    T find(long id) throws SQLException;
}
