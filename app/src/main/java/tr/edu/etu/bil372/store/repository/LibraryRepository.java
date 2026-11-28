package tr.edu.etu.bil372.store.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import tr.edu.etu.bil372.store.model.AchievementGame;
import tr.edu.etu.bil372.store.model.LibraryItem;
import tr.edu.etu.bil372.store.model.PlayerAchievement;

/**
 * Kütüphane, oyun oturumları ve başarımlarım (docs/14, "repository"; FR-06, FR-07).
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

    /**
     * Başarımlarım ekranının oyun listesi: kütüphanedeki oyunlar, her birinin başarım sayısı,
     * açılan başarım sayısı ve puanlar. Başarımı olmayan oyunlar da listelenir.
     */
    public List<AchievementGame> achievementGames(Connection connection) throws SQLException {
        List<AchievementGame> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT l.product_id, l.title,
                       COALESCE(t.total, 0)        AS total,
                       COALESCE(t.total_points, 0) AS total_points,
                       COALESCE(u.unlocked, 0)     AS unlocked,
                       COALESCE(u.earned, 0)       AS earned
                  FROM v_library l
                  LEFT JOIN LATERAL (
                      SELECT count(*) AS total, sum(a.points) AS total_points
                        FROM achievements a WHERE a.game_id = l.product_id
                  ) t ON true
                  LEFT JOIN LATERAL (
                      SELECT count(*) AS unlocked, sum(a.points) AS earned
                        FROM player_achievements pa
                        JOIN achievements a ON a.game_id = pa.game_id AND a.ach_no = pa.ach_no
                       WHERE pa.player_id = l.player_id AND pa.game_id = l.product_id
                  ) u ON true
                 WHERE l.player_id = app_user_id() AND l.product_type = 'GAME'
                 ORDER BY l.title, l.product_id
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new AchievementGame(rs.getInt("product_id"), rs.getString("title"), rs.getInt("total"),
                        rs.getInt("unlocked"), rs.getInt("earned"), rs.getInt("total_points")));
            }
        }
        return list;
    }

    /**
     * Bir oyunun başarımları: açılanlar önce (açılma zamanıyla), sonra açılmayanlar. Nadirlik
     * v_achievement_stats'tan (S-11); filtre view'ın CTE'lerine iner.
     */
    public List<PlayerAchievement> achievements(Connection connection, int gameId) throws SQLException {
        List<PlayerAchievement> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                WITH stats AS (
                    SELECT ach_no, unlock_pct FROM v_achievement_stats WHERE game_id = ?
                )
                SELECT a.ach_no, a.name, a.description, a.points, pa.unlocked_at, s.unlock_pct
                  FROM achievements a
                  LEFT JOIN player_achievements pa
                         ON pa.player_id = app_user_id() AND pa.game_id = a.game_id AND pa.ach_no = a.ach_no
                  LEFT JOIN stats s ON s.ach_no = a.ach_no
                 WHERE a.game_id = ?
                 ORDER BY pa.unlocked_at IS NULL, pa.unlocked_at, a.ach_no
                """)) {
            ps.setInt(1, gameId);
            ps.setInt(2, gameId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new PlayerAchievement(rs.getInt("ach_no"), rs.getString("name"),
                            rs.getString("description"), rs.getInt("points"), toLocal(rs.getTimestamp("unlocked_at")),
                            rs.getBigDecimal("unlock_pct")));
                }
            }
        }
        return list;
    }

    /**
     * Oyuncunun bu oyundaki toplam oynama süresi (dakika); oyun kütüphanesinde değilse null.
     * Ürün detayındaki değerlendirme kutusu bunu kullanır (1 saat kuralı, BR-04b).
     */
    public Long playMinutes(Connection connection, int gameId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT play_minutes FROM v_library WHERE player_id = app_user_id() AND product_id = ?")) {
            ps.setInt(1, gameId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    private static LocalDateTime toLocal(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }
}
