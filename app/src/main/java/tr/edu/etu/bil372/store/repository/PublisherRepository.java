package tr.edu.etu.bil372.store.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import tr.edu.etu.bil372.store.model.DiscountRow;
import tr.edu.etu.bil372.store.model.Genre;
import tr.edu.etu.bil372.store.model.ProductDraft;
import tr.edu.etu.bil372.store.model.PublisherAchievement;
import tr.edu.etu.bil372.store.model.PublisherProduct;
import tr.edu.etu.bil372.store.model.SalesRow;

/**
 * Yayıncı sorguları (docs/14, "repository"; FR-13–FR-16). Yayıncının yalnızca kendi
 * ürünlerini görmesi ve değiştirmesi RLS ile sağlanır (02_roles.sql, publisher_own); yeni
 * ürünün publisher_id'si app_user_id()'dir ve WITH CHECK bunu doğrular. Kullanıcı koşulu
 * sorgularda yine de açıkça yazılır. Bu sınıftaki yazma metotları commit yapmaz; birden
 * fazla tabloyu değiştiren işlemleri PublisherService transaction içinde çağırır (TK-04).
 */
public class PublisherRepository {

    // ------------------------------------------------------------------
    // Ürünler (FR-13) ve fiyat (FR-14)

    /** Yayıncının bütün ürünleri, şu anki indirimiyle; başlığa göre sıralı. */
    public List<PublisherProduct> products(Connection connection) throws SQLException {
        List<PublisherProduct> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT p.product_id, p.title, p.product_type, p.base_price, p.release_date, p.age_rating,
                       p.is_listed, d.base_game_id, bg.title AS base_game_title,
                       COALESCE(ad.percent, 0) AS active_discount
                  FROM products p
                  LEFT JOIN dlcs d      ON d.product_id = p.product_id
                  LEFT JOIN products bg ON bg.product_id = d.base_game_id
                  LEFT JOIN discounts ad
                         ON ad.product_id = p.product_id AND ad.start_at <= now() AND now() < ad.end_at
                 WHERE p.publisher_id = app_user_id()
                 ORDER BY p.title, p.product_id
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                int base = rs.getInt("base_game_id");
                Integer baseId = rs.wasNull() ? null : base;
                list.add(new PublisherProduct(rs.getInt("product_id"), rs.getString("title"),
                        rs.getString("product_type"), rs.getBigDecimal("base_price"),
                        rs.getObject("release_date", LocalDate.class), rs.getInt("age_rating"),
                        rs.getBoolean("is_listed"), baseId, rs.getString("base_game_title"),
                        rs.getInt("active_discount")));
            }
        }
        return list;
    }

    /** Düzenleme formu için ürünün bütün alanları; başka yayıncının ürünüyse boş (RLS). */
    public Optional<ProductDraft> draft(Connection connection, int productId) throws SQLException {
        ProductDraft base;
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT p.product_id, p.product_type, p.title, p.description, p.base_price, p.release_date,
                       p.age_rating, p.is_listed, d.base_game_id, g.developer, g.min_ram_gb, g.storage_gb
                  FROM products p
                  LEFT JOIN games g ON g.product_id = p.product_id
                  LEFT JOIN dlcs d  ON d.product_id = p.product_id
                 WHERE p.product_id = ? AND p.publisher_id = app_user_id()
                """)) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                int bg = rs.getInt("base_game_id");
                Integer baseGameId = rs.wasNull() ? null : bg;
                base = new ProductDraft(rs.getInt("product_id"), rs.getString("product_type"), rs.getString("title"),
                        rs.getString("description"), rs.getBigDecimal("base_price"),
                        rs.getObject("release_date", LocalDate.class), rs.getInt("age_rating"),
                        rs.getBoolean("is_listed"), baseGameId, rs.getString("developer"), rs.getInt("min_ram_gb"),
                        rs.getInt("storage_gb"), List.of(), List.of());
            }
        }
        if (!base.isGame()) {
            return Optional.of(base);
        }
        List<Integer> genreIds = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT genre_id FROM game_genres WHERE game_id = ? ORDER BY genre_id")) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    genreIds.add(rs.getInt(1));
                }
            }
        }
        List<String> languages = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT language_code FROM game_languages WHERE game_id = ? ORDER BY language_code")) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    languages.add(rs.getString(1));
                }
            }
        }
        return Optional.of(new ProductDraft(base.productId(), base.productType(), base.title(), base.description(),
                base.basePrice(), base.releaseDate(), base.ageRating(), base.listed(), null, base.developer(),
                base.minRamGb(), base.storageGb(), genreIds, languages));
    }

    /** products satırını ekler; product_id döndürür. Aynı yayıncıda aynı başlık 23505. */
    public int insertProduct(Connection connection, ProductDraft d) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO products (publisher_id, title, description, base_price, release_date, age_rating,
                                      product_type, is_listed)
                VALUES (app_user_id(), ?, ?, ?, ?, ?, ?, ?)
                RETURNING product_id
                """)) {
            ps.setString(1, d.title());
            setText(ps, 2, d.description());
            ps.setBigDecimal(3, d.basePrice());
            ps.setDate(4, Date.valueOf(d.releaseDate()));
            ps.setInt(5, d.ageRating());
            ps.setString(6, d.productType());
            ps.setBoolean(7, d.listed());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public void insertGame(Connection connection, int productId, ProductDraft d) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO games (product_id, developer, min_ram_gb, storage_gb) VALUES (?, ?, ?, ?)")) {
            ps.setInt(1, productId);
            ps.setString(2, d.developer());
            ps.setInt(3, d.minRamGb());
            ps.setInt(4, d.storageGb());
            ps.executeUpdate();
        }
    }

    /** DLC satırı; ana oyun yayıncının kendi oyunu değilse RLS WITH CHECK reddeder (42501). */
    public void insertDlc(Connection connection, int productId, int baseGameId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO dlcs (product_id, base_game_id) VALUES (?, ?)")) {
            ps.setInt(1, productId);
            ps.setInt(2, baseGameId);
            ps.executeUpdate();
        }
    }

    /** products alanlarını günceller (fiyat hariç: fiyat ekranı ayrı, FR-14). */
    public void updateProduct(Connection connection, ProductDraft d) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                UPDATE products
                   SET title = ?, description = ?, release_date = ?, age_rating = ?, is_listed = ?
                 WHERE product_id = ? AND publisher_id = app_user_id()
                """)) {
            ps.setString(1, d.title());
            setText(ps, 2, d.description());
            ps.setDate(3, Date.valueOf(d.releaseDate()));
            ps.setInt(4, d.ageRating());
            ps.setBoolean(5, d.listed());
            ps.setInt(6, d.productId());
            expectOne(ps.executeUpdate());
        }
    }

    public void updateGame(Connection connection, ProductDraft d) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE games SET developer = ?, min_ram_gb = ?, storage_gb = ? WHERE product_id = ?")) {
            ps.setString(1, d.developer());
            ps.setInt(2, d.minRamGb());
            ps.setInt(3, d.storageGb());
            ps.setInt(4, d.productId());
            expectOne(ps.executeUpdate());
        }
    }

    /** Oyunun türlerini verilen listeyle değiştirir (sil + ekle). */
    public void replaceGenres(Connection connection, int gameId, List<Integer> genreIds) throws SQLException {
        try (PreparedStatement del = connection.prepareStatement("DELETE FROM game_genres WHERE game_id = ?")) {
            del.setInt(1, gameId);
            del.executeUpdate();
        }
        try (PreparedStatement ins = connection.prepareStatement(
                "INSERT INTO game_genres (game_id, genre_id) VALUES (?, ?)")) {
            for (int genreId : genreIds) {
                ins.setInt(1, gameId);
                ins.setInt(2, genreId);
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    /** Oyunun dillerini verilen listeyle değiştirir (sil + ekle). */
    public void replaceLanguages(Connection connection, int gameId, List<String> codes) throws SQLException {
        try (PreparedStatement del = connection.prepareStatement("DELETE FROM game_languages WHERE game_id = ?")) {
            del.setInt(1, gameId);
            del.executeUpdate();
        }
        try (PreparedStatement ins = connection.prepareStatement(
                "INSERT INTO game_languages (game_id, language_code) VALUES (?, ?)")) {
            for (String code : codes) {
                ins.setInt(1, gameId);
                ins.setString(2, code);
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    /** Mağazada göster / mağazadan kaldır (yayıncı ürünü silemez; satış geçmişi korunur). */
    public void setListed(Connection connection, int productId, boolean listed) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE products SET is_listed = ? WHERE product_id = ? AND publisher_id = app_user_id()")) {
            ps.setBoolean(1, listed);
            ps.setInt(2, productId);
            expectOne(ps.executeUpdate());
        }
    }

    /** Taban fiyatı değiştirir. Geçmiş satışlar etkilenmez: order_items ödenen fiyatı saklar. */
    public void setPrice(Connection connection, int productId, BigDecimal price) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE products SET base_price = ? WHERE product_id = ? AND publisher_id = app_user_id()")) {
            ps.setBigDecimal(1, price);
            ps.setInt(2, productId);
            expectOne(ps.executeUpdate());
        }
    }

    public List<Genre> genres(Connection connection) throws SQLException {
        List<Genre> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("SELECT genre_id, name FROM genres ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Genre(rs.getInt(1), rs.getString(2)));
            }
        }
        return list;
    }

    // ------------------------------------------------------------------
    // İndirimler (FR-14)

    /** Ürünün bütün indirimleri, en yenisi önce, şu ana göre durumlarıyla. */
    public List<DiscountRow> discounts(Connection connection, int productId) throws SQLException {
        List<DiscountRow> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT discount_id, product_id, percent, start_at, end_at,
                       CASE WHEN now() < start_at THEN 'UPCOMING'
                            WHEN now() < end_at   THEN 'ACTIVE'
                            ELSE 'PAST' END AS status
                  FROM discounts
                 WHERE product_id = ?
                 ORDER BY start_at DESC
                """)) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new DiscountRow(rs.getInt("discount_id"), rs.getInt("product_id"), rs.getInt("percent"),
                            toLocal(rs.getTimestamp("start_at")), toLocal(rs.getTimestamp("end_at")),
                            DiscountRow.Status.valueOf(rs.getString("status"))));
                }
            }
        }
        return list;
    }

    /**
     * İndirim ekler. Aynı üründe tarihleri çakışan indirim EXCLUDE kısıtına takılır (23P01);
     * yüzde 1–90 ve bitiş > başlangıç CHECK kısıtlarıdır (23514).
     */
    public void addDiscount(Connection connection, int productId, int percent, LocalDateTime start,
                            LocalDateTime end) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO discounts (product_id, percent, start_at, end_at) VALUES (?, ?, ?, ?)")) {
            ps.setInt(1, productId);
            ps.setInt(2, percent);
            ps.setTimestamp(3, Timestamp.valueOf(start));
            ps.setTimestamp(4, Timestamp.valueOf(end));
            ps.executeUpdate();
        }
    }

    /** Henüz başlamamış indirimi siler; başlamış olanlar satış geçmişinin parçası olduğu için silinmez. */
    public boolean deleteUpcomingDiscount(Connection connection, int discountId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM discounts WHERE discount_id = ? AND start_at > now()")) {
            ps.setInt(1, discountId);
            return ps.executeUpdate() == 1;
        }
    }

    /** Geçerli indirimi şimdi bitirir (bitiş = now()). */
    public boolean endActiveDiscount(Connection connection, int discountId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE discounts SET end_at = now() WHERE discount_id = ? AND start_at < now() AND now() < end_at")) {
            ps.setInt(1, discountId);
            return ps.executeUpdate() == 1;
        }
    }

    // ------------------------------------------------------------------
    // Başarımlar (FR-15)

    public List<PublisherAchievement> achievements(Connection connection, int gameId) throws SQLException {
        List<PublisherAchievement> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT game_id, ach_no, name, description, points
                  FROM achievements
                 WHERE game_id = ?
                 ORDER BY ach_no
                """)) {
            ps.setInt(1, gameId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new PublisherAchievement(rs.getInt("game_id"), rs.getInt("ach_no"), rs.getString("name"),
                            rs.getString("description"), rs.getInt("points")));
                }
            }
        }
        return list;
    }

    /**
     * Başarım ekler; numarası oyundaki en büyük numaranın bir fazlasıdır. Aynı oyunda aynı ad
     * 23505; puan 5–100 CHECK (23514). Oyun yayıncının değilse RLS reddeder (42501).
     */
    public int addAchievement(Connection connection, int gameId, String name, String description, int points)
            throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO achievements (game_id, ach_no, name, description, points)
                SELECT ?, COALESCE(max(ach_no), 0) + 1, ?, ?, ?
                  FROM achievements WHERE game_id = ?
                RETURNING ach_no
                """)) {
            ps.setInt(1, gameId);
            ps.setString(2, name);
            setText(ps, 3, description);
            ps.setInt(4, points);
            ps.setInt(5, gameId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public void updateAchievement(Connection connection, int gameId, int achNo, String name, String description,
                                  int points) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE achievements SET name = ?, description = ?, points = ? WHERE game_id = ? AND ach_no = ?")) {
            ps.setString(1, name);
            setText(ps, 2, description);
            ps.setInt(3, points);
            ps.setInt(4, gameId);
            ps.setInt(5, achNo);
            expectOne(ps.executeUpdate());
        }
    }

    // ------------------------------------------------------------------
    // Satış raporları (FR-16)

    /**
     * Aylık toplamlar, en yeni ay önce. fromMonth null ise bütün aylar. v_publisher_sales
     * filtreli bir view; kullanıcı koşulu açıkça yazılır (en büyük yayıncıda ~50 ms).
     */
    public List<SalesRow> monthly(Connection connection, LocalDate fromMonth) throws SQLException {
        return sales(connection, "month, NULL::integer AS product_id, NULL::text AS title", "month", "month DESC",
                fromMonth);
    }

    /** Ürün bazında toplamlar; sıralama ekranda yapılır (en çok satan, iade oranı, indirim payı). */
    public List<SalesRow> byProduct(Connection connection, LocalDate fromMonth) throws SQLException {
        return sales(connection, "NULL::date AS month, product_id, title", "product_id, title", "sum(units_sold) DESC",
                fromMonth);
    }

    private List<SalesRow> sales(Connection connection, String keys, String groupBy, String orderBy,
                                 LocalDate fromMonth) throws SQLException {
        // keys, groupBy ve orderBy bu sınıftaki sabit metinlerdir; kullanıcı girdisi değildir
        String sql = "SELECT " + keys + """
                ,
                       sum(units_sold)         AS units_sold,
                       sum(gross_revenue)      AS gross_revenue,
                       sum(refund_count)       AS refund_count,
                       sum(refunded_amount)    AS refunded_amount,
                       sum(net_revenue)        AS net_revenue,
                       sum(discounted_units)   AS discounted_units,
                       sum(discounted_revenue) AS discounted_revenue
                  FROM v_publisher_sales
                 WHERE publisher_id = app_user_id()
                   AND (CAST(? AS date) IS NULL OR month >= CAST(? AS date))
                """ + " GROUP BY " + groupBy + " ORDER BY " + orderBy;
        List<SalesRow> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            if (fromMonth == null) {
                ps.setNull(1, Types.DATE);
                ps.setNull(2, Types.DATE);
            } else {
                ps.setDate(1, Date.valueOf(fromMonth));
                ps.setDate(2, Date.valueOf(fromMonth));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int pid = rs.getInt("product_id");
                    Integer productId = rs.wasNull() ? null : pid;
                    list.add(new SalesRow(rs.getObject("month", LocalDate.class), productId, rs.getString("title"),
                            rs.getLong("units_sold"), rs.getBigDecimal("gross_revenue"), rs.getLong("refund_count"),
                            rs.getBigDecimal("refunded_amount"), rs.getBigDecimal("net_revenue"),
                            rs.getLong("discounted_units"), rs.getBigDecimal("discounted_revenue")));
                }
            }
        }
        return list;
    }

    // ------------------------------------------------------------------

    /** Güncellenecek satır bulunamadıysa (başka yayıncının ürünü, RLS) yetki hatası verir. */
    private static void expectOne(int updated) throws SQLException {
        if (updated != 1) {
            throw new SQLException("Kayıt bulunamadı veya bu yayıncıya ait değil", "GS010");
        }
    }

    private static void setText(PreparedStatement ps, int index, String text) throws SQLException {
        if (text == null || text.isBlank()) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, text.strip());
        }
    }

    private static LocalDateTime toLocal(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }
}
