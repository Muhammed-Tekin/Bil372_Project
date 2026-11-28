package tr.edu.etu.bil372.store.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Sipariş fonksiyonları (docs/12, "04_functions.sql"): create_order, purchase_item,
 * finalize_order. Hiçbiri commit yapmaz; transaction'ı PurchaseService yönetir (TK-04).
 * Oyuncu kimliği parametre olarak verilmez; fonksiyonlar onu app_user_id()'den alır.
 */
public class OrderRepository {

    /** Oturumdaki oyuncu için boş sipariş açar. */
    public int createOrder(Connection connection) throws SQLException {
        return queryInt(connection, "SELECT create_order()");
    }

    /**
     * Ürünü siparişe ekler, bakiyeden düşer ve alıcının kütüphanesine yazar.
     * İş kuralı ihlalinde GS001–GS005, GS010 veya GS014 hatası gelir.
     */
    public int purchaseItem(Connection connection, int orderId, int productId, int recipientId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT purchase_item(?, ?, ?)")) {
            ps.setInt(1, orderId);
            ps.setInt(2, productId);
            ps.setInt(3, recipientId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Siparişin toplamını yazar ve tek PURCHASE hareketini ekler; toplamı döndürür. */
    public BigDecimal finalizeOrder(Connection connection, int orderId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT finalize_order(?)")) {
            ps.setInt(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBigDecimal(1);
            }
        }
    }

    private static int queryInt(Connection connection, String sql) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
