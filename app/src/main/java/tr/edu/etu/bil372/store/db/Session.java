package tr.edu.etu.bil372.store.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Giriş yapmış kullanıcı ve ona ait tek açık bağlantı. Uygulamada aynı anda tek bir
 * oturum vardır; çıkışta veya uygulama kapanırken bağlantı kapatılır.
 */
public final class Session {

    private static final Logger LOG = Logger.getLogger(Session.class.getName());
    private static Session current;

    private final int userId;
    private final String username;
    private final Role role;
    private final Connection connection;

    private Session(int userId, String username, Role role, Connection connection) {
        this.userId = userId;
        this.username = username;
        this.role = role;
        this.connection = connection;
    }

    /** Yeni oturumu başlatır; varsa öncekini kapatır. */
    public static synchronized Session start(int userId, String username, Role role, Connection connection) {
        end();
        current = new Session(userId, username, role, connection);
        return current;
    }

    /** Açık oturum; giriş yapılmamışsa hata verir. */
    public static synchronized Session current() {
        if (current == null) {
            throw new IllegalStateException("Giriş yapılmamış.");
        }
        return current;
    }

    /** Oturumu ve bağlantıyı kapatır; oturum yoksa bir şey yapmaz. */
    public static synchronized void end() {
        if (current == null) {
            return;
        }
        try {
            current.connection.close();
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "Bağlantı kapatılamadı", e);
        }
        current = null;
    }

    public int userId() {
        return userId;
    }

    public String username() {
        return username;
    }

    public Role role() {
        return role;
    }

    public Connection connection() {
        return connection;
    }
}
