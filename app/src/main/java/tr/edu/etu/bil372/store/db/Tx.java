package tr.edu.etu.bil372.store.db;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Transaction yardımcısı. Birden fazla tabloyu değiştiren her işlem bununla yapılır
 * (ders şartı: BEGIN / COMMIT / ROLLBACK, TK-04).
 *
 * <pre>{@code
 * BigDecimal total = Tx.inTransaction(conn, c -> {
 *     int orderId = orders.create(c);
 *     ...
 *     return orders.finalize(c, orderId);
 * });
 * }</pre>
 */
public final class Tx {

    private Tx() {
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    public static <T> T inTransaction(Connection connection, SqlWork<T> work) throws SQLException {
        boolean previousAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);                 // BEGIN
        try {
            T result = work.run(connection);
            connection.commit();                         // COMMIT
            return result;
        } catch (SQLException | RuntimeException e) {
            connection.rollback();                       // ROLLBACK
            throw e;
        } finally {
            connection.setAutoCommit(previousAutoCommit);
        }
    }
}
