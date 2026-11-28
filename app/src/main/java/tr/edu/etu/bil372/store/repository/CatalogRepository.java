package tr.edu.etu.bil372.store.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import tr.edu.etu.bil372.store.model.AchievementStat;
import tr.edu.etu.bil372.store.model.CatalogItem;
import tr.edu.etu.bil372.store.model.Genre;
import tr.edu.etu.bil372.store.model.ProductReview;

/**
 * Mağaza ve ürün detayı (FR-02, FR-03): v_catalog, genres, v_achievement_stats, reviews.
 * Kullanıcı girdisi SQL metnine eklenmez; filtreler sabit SQL parçaları ve
 * PreparedStatement parametreleriyle kurulur (T-24).
 */
public class CatalogRepository {

    public static final int PAGE_SIZE = 50;

    private static final String CATALOG_COLUMNS = """
            c.product_id, c.title, c.description, c.product_type, c.release_date, c.age_rating,
            c.publisher_id, c.publisher_name, c.base_game_id, c.base_price, c.discount_pct,
            c.current_price, c.discount_ends_at, c.genres, c.review_count, c.recommend_ratio
            """;

    /**
     * Mağaza filtreleri. Boş (null) alanlar filtre uygulanmadığı anlamına gelir.
     *
     * @param title          başlıkta geçen metin (büyük/küçük harf duyarsız)
     * @param genreId        tür; DLC'lerde ana oyunun türüne bakılır
     * @param minPrice       güncel fiyatın alt sınırı (dahil)
     * @param maxPrice       güncel fiyatın üst sınırı (dahil)
     * @param publisherName  yayıncının şirket adı
     * @param onlyDiscounted yalnızca aktif indirimdeki ürünler
     */
    public record Filter(String title, Integer genreId, BigDecimal minPrice, BigDecimal maxPrice,
                         String publisherName, boolean onlyDiscounted) {

        public static Filter none() {
            return new Filter(null, null, null, null, null, false);
        }
    }

    /** Bir sayfa sonuç ve filtreye uyan toplam ürün sayısı. */
    public record Page(List<CatalogItem> items, int pageNo, long totalCount) {

        public int pageCount() {
            return (int) Math.max(1, (totalCount + PAGE_SIZE - 1) / PAGE_SIZE);
        }
    }

    /** Filtreye uyan ürünlerin istenen sayfası (0'dan başlar), başlığa göre sıralı. */
    public Page search(Connection connection, Filter filter, int pageNo) throws SQLException {
        List<Object> params = new ArrayList<>();
        String where = whereClause(filter, params);

        long total;
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT count(*) FROM v_catalog c" + where)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                total = rs.getLong(1);
            }
        }

        List<CatalogItem> items = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT " + CATALOG_COLUMNS + " FROM v_catalog c" + where
                        + " ORDER BY c.title, c.product_id LIMIT ? OFFSET ?")) {
            int next = bind(ps, params);
            ps.setInt(next, PAGE_SIZE);
            ps.setInt(next + 1, pageNo * PAGE_SIZE);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(catalogItem(rs));
                }
            }
        }
        return new Page(items, pageNo, total);
    }

    /** Mağazadaki tek ürün; mağazadan kaldırılmışsa boş döner. */
    public Optional<CatalogItem> find(Connection connection, int productId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT " + CATALOG_COLUMNS + " FROM v_catalog c WHERE c.product_id = ?")) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(catalogItem(rs)) : Optional.empty();
            }
        }
    }

    /** Bir oyunun mağazadaki DLC'leri. */
    public List<CatalogItem> dlcsOf(Connection connection, int gameId) throws SQLException {
        List<CatalogItem> items = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT " + CATALOG_COLUMNS + " FROM v_catalog c WHERE c.base_game_id = ? ORDER BY c.title")) {
            ps.setInt(1, gameId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(catalogItem(rs));
                }
            }
        }
        return items;
    }

    /** Oturumdaki oyuncu bu ürüne sahip mi (library RLS'i oyuncuya yalnızca kendi satırlarını gösterir). */
    public boolean ownedByCurrentUser(Connection connection, int productId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT EXISTS (SELECT 1 FROM library WHERE player_id = app_user_id() AND product_id = ?)")) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    /** Bir oyunun başarımları ve açılma oranları. */
    public List<AchievementStat> achievements(Connection connection, int gameId) throws SQLException {
        List<AchievementStat> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT game_id, ach_no, name, description, points, owners, unlocked, unlock_pct
                  FROM v_achievement_stats
                 WHERE game_id = ?
                 ORDER BY ach_no
                """)) {
            ps.setInt(1, gameId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new AchievementStat(
                            rs.getInt("game_id"),
                            rs.getInt("ach_no"),
                            rs.getString("name"),
                            rs.getString("description"),
                            rs.getInt("points"),
                            rs.getLong("owners"),
                            rs.getLong("unlocked"),
                            rs.getBigDecimal("unlock_pct")));
                }
            }
        }
        return list;
    }

    /** Bir oyunun en yeni değerlendirmeleri. Yazarın adı v_player_directory'den gelir. */
    public List<ProductReview> latestReviews(Connection connection, int gameId, int limit) throws SQLException {
        List<ProductReview> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT d.username, r.recommended, r.body, r.created_at
                  FROM reviews r
                  LEFT JOIN v_player_directory d ON d.player_id = r.player_id
                 WHERE r.game_id = ?
                 ORDER BY r.created_at DESC, r.review_id DESC
                 LIMIT ?
                """)) {
            ps.setInt(1, gameId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new ProductReview(
                            rs.getString("username"),
                            rs.getBoolean("recommended"),
                            rs.getString("body"),
                            rs.getObject("created_at", LocalDateTime.class)));
                }
            }
        }
        return list;
    }

    /** Tür filtresi için bütün türler, ada göre sıralı. */
    public List<Genre> genres(Connection connection) throws SQLException {
        List<Genre> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT genre_id, name FROM genres ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Genre(rs.getInt("genre_id"), rs.getString("name")));
            }
        }
        return list;
    }

    /** Yayıncı filtresi için mağazada ürünü olan yayıncıların adları. */
    public List<String> publisherNames(Connection connection) throws SQLException {
        List<String> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT DISTINCT publisher_name FROM v_catalog ORDER BY publisher_name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(rs.getString(1));
            }
        }
        return list;
    }

    // ------------------------------------------------------------------

    /** Filtreden WHERE cümlesini kurar; değerleri params'a sırasıyla ekler. */
    private static String whereClause(Filter f, List<Object> params) {
        List<String> conditions = new ArrayList<>();
        if (f.title() != null && !f.title().isBlank()) {
            // Türkçe harfler: veritabanı yerel ayarı "KRALLIK"ı "krallik" yapar, "Krallık"la
            // eşleşmez. İki taraf da küçültülüp ı/İ → i çevrilerek karşılaştırılır.
            conditions.add("translate(lower(c.title), 'ıİ', 'ii') LIKE '%' || translate(lower(?), 'ıİ', 'ii') || '%'");
            params.add(escapeLike(f.title().trim()));
        }
        if (f.genreId() != null) {
            // DLC'nin türü ana oyununun türüdür
            conditions.add("EXISTS (SELECT 1 FROM game_genres gg "
                    + "WHERE gg.game_id = COALESCE(c.base_game_id, c.product_id) AND gg.genre_id = ?)");
            params.add(f.genreId());
        }
        if (f.minPrice() != null) {
            conditions.add("c.current_price >= ?");
            params.add(f.minPrice());
        }
        if (f.maxPrice() != null) {
            conditions.add("c.current_price <= ?");
            params.add(f.maxPrice());
        }
        if (f.publisherName() != null && !f.publisherName().isBlank()) {
            conditions.add("c.publisher_name = ?");
            params.add(f.publisherName());
        }
        if (f.onlyDiscounted()) {
            conditions.add("c.discount_pct > 0");
        }
        return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
    }

    /** ILIKE'ta özel anlamı olan %, _ ve \ karakterlerini düz karakter yapar. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** Parametreleri bağlar; sıradaki boş parametre numarasını döndürür. */
    private static int bind(PreparedStatement ps, List<Object> params) throws SQLException {
        int i = 1;
        for (Object value : params) {
            ps.setObject(i++, value);
        }
        return i;
    }

    private static CatalogItem catalogItem(ResultSet rs) throws SQLException {
        int baseGameId = rs.getInt("base_game_id");
        Integer baseGame = rs.wasNull() ? null : baseGameId;
        return new CatalogItem(
                rs.getInt("product_id"),
                rs.getString("title"),
                rs.getString("description"),
                rs.getString("product_type"),
                rs.getObject("release_date", LocalDate.class),
                rs.getInt("age_rating"),
                rs.getInt("publisher_id"),
                rs.getString("publisher_name"),
                baseGame,
                rs.getBigDecimal("base_price"),
                rs.getInt("discount_pct"),
                rs.getBigDecimal("current_price"),
                rs.getObject("discount_ends_at", LocalDateTime.class),
                rs.getString("genres"),
                rs.getLong("review_count"),
                rs.getBigDecimal("recommend_ratio"));
    }
}
