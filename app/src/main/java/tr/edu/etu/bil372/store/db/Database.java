package tr.edu.etu.bil372.store.db;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Veritabanı bağlantıları. Ayarlar classpath'teki db.properties dosyasından okunur
 * (örnek: db.properties.example).
 *
 * <p>Giriş akışı (docs/04-mimari.md, TK-06): önce {@link #openAuth()} ile yalnızca
 * authenticate() çağrılır; ardından {@link #openFor(Role, int)} kullanıcının rolüne ait
 * giriş rolüyle yeni bağlantı açar ve app.user_id oturum değişkenini ayarlar.
 */
public final class Database {

    private static final String PROPERTIES_FILE = "/db.properties";
    private static Properties settings;

    private Database() {
    }

    /** Yalnızca authenticate() çağırabilen app_auth bağlantısı. */
    public static Connection openAuth() throws SQLException {
        return open("auth");
    }

    /**
     * Rolün giriş rolüyle bağlanır ve {@code app.user_id}'yi ayarlar. View'lar, saklı
     * fonksiyonlar ve RLS politikaları kullanıcıyı bu değerden öğrenir.
     */
    public static Connection openFor(Role role, int userId) throws SQLException {
        Connection connection = open(role.propertyPrefix());
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT set_config('app.user_id', ?, false)")) {
            ps.setString(1, Integer.toString(userId));
            ps.execute();
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return connection;
    }

    private static Connection open(String prefix) throws SQLException {
        Properties settings = settings();
        Properties info = new Properties();
        info.setProperty("user", required(settings, prefix + ".user"));
        info.setProperty("password", settings.getProperty(prefix + ".password", ""));
        // Bütün nesneler store şemasında; SQL'de şema adı yazmaya gerek kalmaz
        info.setProperty("currentSchema", "store");
        info.setProperty("ApplicationName", "game-store");
        return DriverManager.getConnection(required(settings, "db.url"), info);
    }

    private static synchronized Properties settings() {
        if (settings == null) {
            try (InputStream in = Database.class.getResourceAsStream(PROPERTIES_FILE)) {
                if (in == null) {
                    throw new IllegalStateException(
                            "db.properties bulunamadı. app/src/main/resources/db.properties.example "
                            + "dosyasını db.properties adıyla kopyalayıp doldurun.");
                }
                Properties loaded = new Properties();
                loaded.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                settings = loaded;
            } catch (IOException e) {
                throw new IllegalStateException("db.properties okunamadı: " + e.getMessage(), e);
            }
        }
        return settings;
    }

    private static String required(Properties settings, String key) {
        String value = settings.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("db.properties içinde '" + key + "' eksik.");
        }
        return value.trim();
    }
}
