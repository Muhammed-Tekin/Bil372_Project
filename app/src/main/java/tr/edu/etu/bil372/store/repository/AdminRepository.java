package tr.edu.etu.bil372.store.repository;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import tr.edu.etu.bil372.store.model.NewPublisher;
import tr.edu.etu.bil372.store.model.UserRow;

/**
 * Kullanıcı yönetimi (docs/14, "repository"; FR-17). admin_role bütün tabloları okur,
 * users'ta yalnızca is_active sütununu değiştirebilir; yayıncı hesabı create_publisher()
 * ile açılır (parola veritabanında hash'lenir).
 */
public class AdminRepository {

    public static final int SEARCH_LIMIT = 200;

    /**
     * Kullanıcı arama: kullanıcı adı, e-posta veya şirket adında geçen metin (büyük/küçük
     * harf duyarsız); userType null ise bütün türler. En fazla 200 sonuç.
     */
    public List<UserRow> search(Connection connection, String text, String userType, boolean onlyInactive)
            throws SQLException {
        List<UserRow> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT u.user_id, u.username, u.email, u.user_type, u.country, u.created_at, u.is_active,
                       pb.company_name
                  FROM users u
                  LEFT JOIN publishers pb ON pb.user_id = u.user_id
                 WHERE (CAST(? AS text) IS NULL OR u.user_type = CAST(? AS text))
                   AND (NOT ? OR NOT u.is_active)
                   AND (lower(u.username) LIKE ? ESCAPE '\\'
                        OR lower(u.email) LIKE ? ESCAPE '\\'
                        OR lower(pb.company_name) LIKE ? ESCAPE '\\')
                 ORDER BY u.username
                 LIMIT ?
                """)) {
            String pattern = "%" + escapeLike(text == null ? "" : text.strip().toLowerCase(Locale.forLanguageTag("tr")))
                    + "%";
            if (userType == null) {
                ps.setNull(1, Types.VARCHAR);
                ps.setNull(2, Types.VARCHAR);
            } else {
                ps.setString(1, userType);
                ps.setString(2, userType);
            }
            ps.setBoolean(3, onlyInactive);
            ps.setString(4, pattern);
            ps.setString(5, pattern);
            ps.setString(6, pattern);
            ps.setInt(7, SEARCH_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new UserRow(rs.getInt("user_id"), rs.getString("username"), rs.getString("email"),
                            rs.getString("user_type"), rs.getString("country"),
                            rs.getTimestamp("created_at").toLocalDateTime(), rs.getBoolean("is_active"),
                            rs.getString("company_name")));
                }
            }
        }
        return list;
    }

    /** Hesabı aktif/pasif yapar. Pasif hesap giriş yapamaz (authenticate GS011). */
    public boolean setActive(Connection connection, int userId, boolean active) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("UPDATE users SET is_active = ? WHERE user_id = ?")) {
            ps.setBoolean(1, active);
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        }
    }

    /** Yayıncı hesabı açar; user_id döndürür (GS016 kullanılıyor, GS017 geçersiz bilgi). */
    public int createPublisher(Connection connection, NewPublisher p) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT create_publisher(?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, p.username());
            ps.setString(2, p.email());
            ps.setString(3, p.password());
            ps.setString(4, p.country());
            ps.setDate(5, Date.valueOf(p.birthDate()));
            ps.setString(6, p.companyName());
            ps.setString(7, p.taxNo());
            if (p.website() == null || p.website().isBlank()) {
                ps.setNull(8, Types.VARCHAR);
            } else {
                ps.setString(8, p.website().strip());
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
