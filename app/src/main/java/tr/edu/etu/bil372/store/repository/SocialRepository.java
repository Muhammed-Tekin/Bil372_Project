package tr.edu.etu.bil372.store.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import tr.edu.etu.bil372.store.model.Friend;
import tr.edu.etu.bil372.store.model.FriendLibraryItem;
import tr.edu.etu.bil372.store.model.FriendRow;
import tr.edu.etu.bil372.store.model.FriendRow.Relation;
import tr.edu.etu.bil372.store.model.PlayerProfile;
import tr.edu.etu.bil372.store.model.Review;
import tr.edu.etu.bil372.store.model.WishlistItem;

/**
 * Arkadaşlık, istek listesi, değerlendirme ve profil sorguları (docs/14, "repository";
 * FR-04 hediye alıcısı, FR-09–FR-12). Yazma kuralları veritabanındadır: friendships, wishlist
 * ve reviews RLS politikaları oyuncunun yalnızca kendi satırlarını değiştirmesine izin verir;
 * değerlendirme için 1 saat oynama kuralı trg_reviews_rules'tadır (GS009). Kullanıcı koşulu
 * sorgularda yine de açıkça yazılır (docs/14, "Kurallar").
 */
public class SocialRepository {

    /**
     * Oturumdaki oyuncunun kabul edilmiş arkadaşları, kullanıcı adına göre sıralı.
     * friendships RLS'i oyuncuya yalnızca kendi arkadaşlıklarını gösterir; kullanıcı koşulu
     * yine de açıkça yazılır (docs/14, "Kurallar"). Adlar v_player_directory'den gelir.
     */
    public List<Friend> acceptedFriends(Connection connection) throws SQLException {
        List<Friend> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT d.player_id, d.username
                  FROM friendships f
                  JOIN v_player_directory d
                    ON d.player_id = CASE WHEN f.user_a = app_user_id() THEN f.user_b ELSE f.user_a END
                 WHERE f.status = 'ACCEPTED'
                   AND app_user_id() IN (f.user_a, f.user_b)
                 ORDER BY d.username
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Friend(rs.getInt("player_id"), rs.getString("username")));
            }
        }
        return list;
    }

    // ------------------------------------------------------------------
    // Arkadaşlar (FR-09)

    /**
     * Oturumdaki oyuncunun bütün arkadaşlık satırları: arkadaşlar, gelen ve gönderilen
     * istekler. Ad v_player_directory'den gelir; pasif hesapta boş kalır.
     */
    public List<FriendRow> friendships(Connection connection) throws SQLException {
        List<FriendRow> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT x.other_id, d.username, d.country, x.status, x.requester_id, x.since
                  FROM (SELECT CASE WHEN f.user_a = app_user_id() THEN f.user_b ELSE f.user_a END AS other_id,
                               f.status, f.requester_id, f.since
                          FROM friendships f
                         WHERE app_user_id() IN (f.user_a, f.user_b)) x
                  LEFT JOIN v_player_directory d ON d.player_id = x.other_id
                 ORDER BY x.status DESC, d.username
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(friendRow(rs, rs.getInt("other_id")));
            }
        }
        return list;
    }

    /**
     * Oyuncu arama (kullanıcı adında geçen metin, büyük/küçük harf duyarsız), en fazla 50
     * sonuç. Kendisi listelenmez; her sonuçla mevcut ilişki birlikte gelir.
     */
    public List<FriendRow> searchPlayers(Connection connection, String text) throws SQLException {
        List<FriendRow> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT d.player_id AS other_id, d.username, d.country, f.status, f.requester_id, f.since
                  FROM v_player_directory d
                  LEFT JOIN friendships f
                         ON f.user_a = LEAST(app_user_id(), d.player_id)
                        AND f.user_b = GREATEST(app_user_id(), d.player_id)
                 WHERE lower(d.username) LIKE '%' || ? || '%' ESCAPE '\\'
                   AND d.player_id <> app_user_id()
                 ORDER BY d.username
                 LIMIT 50
                """)) {
            ps.setString(1, escapeLike(text.strip().toLowerCase(java.util.Locale.ROOT)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(friendRow(rs, rs.getInt("other_id")));
                }
            }
        }
        return list;
    }

    /**
     * Arkadaşlık isteği gönderir. Satır (küçük id, büyük id) sırasıyla tek kez tutulur;
     * aralarında zaten satır varsa 23505 gelir (ekran bunu önceden kontrol eder).
     */
    public void sendRequest(Connection connection, int otherId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO friendships (user_a, user_b, requester_id, status)
                VALUES (LEAST(app_user_id(), ?), GREATEST(app_user_id(), ?), app_user_id(), 'PENDING')
                """)) {
            ps.setInt(1, otherId);
            ps.setInt(2, otherId);
            ps.executeUpdate();
        }
    }

    /** Gelen isteği kabul eder; istek yoksa ya da isteği kendisi gönderdiyse false (RLS). */
    public boolean accept(Connection connection, int otherId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                UPDATE friendships SET status = 'ACCEPTED'
                 WHERE user_a = LEAST(app_user_id(), ?) AND user_b = GREATEST(app_user_id(), ?)
                   AND requester_id <> app_user_id() AND status = 'PENDING'
                """)) {
            ps.setInt(1, otherId);
            ps.setInt(2, otherId);
            return ps.executeUpdate() == 1;
        }
    }

    /** İsteği reddeder, geri çeker ya da arkadaşlıktan çıkarır (iki taraf da silebilir). */
    public boolean remove(Connection connection, int otherId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                DELETE FROM friendships
                 WHERE user_a = LEAST(app_user_id(), ?) AND user_b = GREATEST(app_user_id(), ?)
                """)) {
            ps.setInt(1, otherId);
            ps.setInt(2, otherId);
            return ps.executeUpdate() == 1;
        }
    }

    /** Arkadaşın kütüphanesi (friend_library); arkadaş değilse GS005. */
    public List<FriendLibraryItem> friendLibrary(Connection connection, int friendId) throws SQLException {
        List<FriendLibraryItem> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT product_id, title, product_type, acquired_at, play_minutes FROM friend_library(?)")) {
            ps.setInt(1, friendId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new FriendLibraryItem(rs.getInt("product_id"), rs.getString("title"),
                            rs.getString("product_type"), toLocal(rs.getTimestamp("acquired_at")),
                            rs.getLong("play_minutes")));
                }
            }
        }
        return list;
    }

    // ------------------------------------------------------------------
    // İstek listesi (FR-10)

    /**
     * İstek listesi, en son eklenen önce. Ürün bilgisi v_catalog'dan gelir; mağazadan
     * kaldırılmış üründe boştur.
     */
    public List<WishlistItem> wishlist(Connection connection) throws SQLException {
        List<WishlistItem> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT w.product_id AS wished_id, w.added_at, " + CatalogRepository.CATALOG_COLUMNS + """
                  FROM wishlist w
                  LEFT JOIN v_catalog c ON c.product_id = w.product_id
                 WHERE w.player_id = app_user_id()
                 ORDER BY w.added_at DESC, w.product_id
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                rs.getInt("product_id");
                boolean listed = !rs.wasNull();
                list.add(new WishlistItem(rs.getInt("wished_id"), toLocal(rs.getTimestamp("added_at")),
                        listed ? CatalogRepository.catalogItem(rs) : null));
            }
        }
        return list;
    }

    public boolean inWishlist(Connection connection, int productId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT EXISTS (SELECT 1 FROM wishlist WHERE player_id = app_user_id() AND product_id = ?)")) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    /** Ürünü istek listesine ekler; zaten varsa bir şey yapmaz. */
    public void addToWishlist(Connection connection, int productId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO wishlist (player_id, product_id) VALUES (app_user_id(), ?)
                ON CONFLICT (player_id, product_id) DO NOTHING
                """)) {
            ps.setInt(1, productId);
            ps.executeUpdate();
        }
    }

    public void removeFromWishlist(Connection connection, int productId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM wishlist WHERE player_id = app_user_id() AND product_id = ?")) {
            ps.setInt(1, productId);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------
    // Değerlendirmeler (FR-11) ve profil (FR-12)

    /** Oyuncunun bu oyundaki değerlendirmesi. */
    public Optional<Review> myReview(Connection connection, int gameId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT r.review_id, r.game_id, NULL::text AS title, r.recommended, r.body, r.created_at
                  FROM reviews r
                 WHERE r.player_id = app_user_id() AND r.game_id = ?
                """)) {
            ps.setInt(1, gameId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(review(rs)) : Optional.empty();
            }
        }
    }

    /**
     * Oyuncunun bütün değerlendirmeleri, yeniden eskiye. Oyun adı önce kütüphaneden
     * (v_library, mağazadan kaldırılmış oyunlar dahil), yoksa mağazadan gelir.
     */
    public List<Review> myReviews(Connection connection) throws SQLException {
        List<Review> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT r.review_id, r.game_id,
                       COALESCE(l.title, (SELECT c.title FROM v_catalog c WHERE c.product_id = r.game_id)) AS title,
                       r.recommended, r.body, r.created_at
                  FROM reviews r
                  LEFT JOIN v_library l ON l.player_id = app_user_id() AND l.product_id = r.game_id
                 WHERE r.player_id = app_user_id()
                 ORDER BY r.created_at DESC, r.review_id DESC
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(review(rs));
            }
        }
        return list;
    }

    /**
     * Yeni değerlendirme; review_id döndürür. Oyuna sahip değilse ya da 60 dakikadan az
     * oynadıysa trigger GS009 verir; aynı oyuna ikinci değerlendirme 23505.
     */
    public int addReview(Connection connection, int gameId, boolean recommended, String body) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO reviews (player_id, game_id, recommended, body)
                VALUES (app_user_id(), ?, ?, ?)
                RETURNING review_id
                """)) {
            ps.setInt(1, gameId);
            ps.setBoolean(2, recommended);
            setText(ps, 3, body);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Kendi değerlendirmesini değiştirir (RLS başkasınınkine izin vermez). */
    public boolean updateReview(Connection connection, int reviewId, boolean recommended, String body)
            throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                UPDATE reviews SET recommended = ?, body = ?
                 WHERE review_id = ? AND player_id = app_user_id()
                """)) {
            ps.setBoolean(1, recommended);
            setText(ps, 2, body);
            ps.setInt(3, reviewId);
            return ps.executeUpdate() == 1;
        }
    }

    public boolean deleteReview(Connection connection, int reviewId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM reviews WHERE review_id = ? AND player_id = app_user_id()")) {
            ps.setInt(1, reviewId);
            return ps.executeUpdate() == 1;
        }
    }

    /** Profil özeti (v_player_profile; oyuncu yalnızca kendi satırını görür). */
    public Optional<PlayerProfile> profile(Connection connection) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT player_id, username, country, age, wallet_balance, level, game_count,
                       total_play_minutes, achievement_count, achievement_points, friend_count, review_count
                  FROM v_player_profile
                 WHERE player_id = app_user_id()
                """);
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                return Optional.empty();
            }
            int age = rs.getInt("age");
            Integer ageOrNull = rs.wasNull() ? null : age;
            return Optional.of(new PlayerProfile(rs.getInt("player_id"), rs.getString("username"),
                    rs.getString("country"), ageOrNull, rs.getBigDecimal("wallet_balance"), rs.getInt("level"),
                    rs.getLong("game_count"), rs.getLong("total_play_minutes"), rs.getLong("achievement_count"),
                    rs.getLong("achievement_points"), rs.getLong("friend_count"), rs.getLong("review_count")));
        }
    }

    // ------------------------------------------------------------------

    private static FriendRow friendRow(ResultSet rs, int otherId) throws SQLException {
        String status = rs.getString("status");
        Relation relation;
        if (status == null) {
            relation = Relation.NONE;
        } else if ("ACCEPTED".equals(status)) {
            relation = Relation.FRIEND;
        } else {
            relation = rs.getInt("requester_id") == otherId ? Relation.INCOMING : Relation.OUTGOING;
        }
        return new FriendRow(otherId, rs.getString("username"), rs.getString("country"), relation,
                toLocal(rs.getTimestamp("since")));
    }

    private static Review review(ResultSet rs) throws SQLException {
        return new Review(rs.getInt("review_id"), rs.getInt("game_id"), rs.getString("title"),
                rs.getBoolean("recommended"), rs.getString("body"), toLocal(rs.getTimestamp("created_at")));
    }

    private static void setText(PreparedStatement ps, int index, String text) throws SQLException {
        if (text == null || text.isBlank()) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, text.strip());
        }
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static LocalDateTime toLocal(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }
}
