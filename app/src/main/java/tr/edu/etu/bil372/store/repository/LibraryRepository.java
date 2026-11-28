package tr.edu.etu.bil372.store.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import tr.edu.etu.bil372.store.model.LibraryItem;

/**
 * Kütüphane ve oyun oturumları (docs/14, "repository"; FR-06).
 */
public class LibraryRepository {

    /**
     * Oturumdaki oyuncunun kütüphanesi, başlığa göre sıralı. v_library mağazadan kaldırılmış
     * ürünlerin adını da verir (S-12); kullanıcı koşulu açıkça yazılır (docs/14, "Kurallar").
     */
    public List<LibraryItem> items(Connection connection) throws SQLException {
        List<LibraryItem> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT product_id, title, product_type, base_game_title, acquired_at, source,
                       is_listed, play_minutes, last_played
                  FROM v_library
                 WHERE player_id = app_user_id()
                 ORDER BY title, product_id
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new LibraryItem(
                        rs.getInt("product_id"),
                        rs.getString("title"),
                        rs.getString("product_type"),
                        rs.getString("base_game_title"),
                        toLocal(rs.getTimestamp("acquired_at")),
                        rs.getString("source"),
                        rs.getBoolean("is_listed"),
                        rs.getLong("play_minutes"),
                        toLocal(rs.getTimestamp("last_played"))));
            }
        }
        return list;
    }

    /**
     * Veritabanı sunucusunun şu anki zamanı. Oturumun başlangıç ve bitişi bununla alınır:
     * record_session bitişi sunucunun saatiyle karşılaştırır (GS015); uygulamanın saati
     * sunucudan farklıysa oturum yanlışlıkla reddedilmez.
     */
    public LocalDateTime serverNow(Connection connection) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT clock_timestamp()::timestamp");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getTimestamp(1).toLocalDateTime();
        }
    }

    /**
     * Biten oturumu yazar; session_id döndürür. Oyun kütüphanede değilse 23503, zaman
     * geçersizse GS015 gelir (docs/12, record_session).
     */
    public long recordSession(Connection connection, int gameId, LocalDateTime start, LocalDateTime end)
            throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT record_session(?, ?, ?)")) {
            ps.setInt(1, gameId);
            ps.setTimestamp(2, Timestamp.valueOf(start));
            ps.setTimestamp(3, Timestamp.valueOf(end));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static LocalDateTime toLocal(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }
}
