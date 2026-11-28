package tr.edu.etu.bil372.store.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import tr.edu.etu.bil372.store.model.OrderSummary;
import tr.edu.etu.bil372.store.model.PendingRefund;
import tr.edu.etu.bil372.store.model.RefundRow;

/**
 * Sipariş geçmişi ve iade talepleri (docs/14, "repository"). Oyuncu tarafı (FR-08):
 * siparişlerim, sipariş kalemleri ve iade talebi. Admin tarafı (FR-18): bekleyen talepler
 * ve process_refund.
 */
public class RefundRepository {

    /**
     * Oturumdaki oyuncunun ödediği siparişler, yeniden eskiye. Kullanıcı koşulu açıkça
     * yazılır ve ix_orders_buyer_date indeksine iner (en kalabalık oyuncuda ~200 sipariş).
     */
    public List<OrderSummary> myOrders(Connection connection) throws SQLException {
        List<OrderSummary> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT o.order_id, o.order_date, o.total_amount, o.status,
                       count(oi.item_id)                                              AS item_count,
                       count(oi.item_id) FILTER (WHERE oi.recipient_id <> o.buyer_id) AS gift_count
                  FROM orders o
                  LEFT JOIN order_items oi ON oi.order_id = o.order_id
                 WHERE o.buyer_id = app_user_id()
                 GROUP BY o.order_id
                 ORDER BY o.order_date DESC, o.order_id DESC
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new OrderSummary(
                        rs.getInt("order_id"),
                        rs.getTimestamp("order_date").toLocalDateTime(),
                        rs.getBigDecimal("total_amount"),
                        rs.getString("status"),
                        rs.getInt("item_count"),
                        rs.getInt("gift_count")));
            }
        }
        return list;
    }

    /**
     * Bir siparişin kalemleri ve iade durumları. v_refund_eligibility filtreli bir view;
     * kullanıcı koşulu açıkça yazılır (docs/14, "Kurallar": koşulsuz 456 ms, koşulla
     * 0,07 ms). Alıcının adı v_player_directory'den gelir.
     */
    public List<RefundRow> orderItems(Connection connection, int orderId) throws SQLException {
        List<RefundRow> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT e.item_id, e.order_id, e.product_id, e.title, e.product_type,
                       e.recipient_id, d.username AS recipient_name, e.paid_amount, e.order_date,
                       e.days_since_purchase, e.play_minutes, e.owned, e.refund_id,
                       e.refund_status, e.is_eligible
                  FROM v_refund_eligibility e
                  LEFT JOIN v_player_directory d ON d.player_id = e.recipient_id
                 WHERE e.buyer_id = app_user_id()
                   AND e.order_id = ?
                 ORDER BY e.item_id
                """)) {
            ps.setInt(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new RefundRow(
                            rs.getInt("item_id"),
                            rs.getInt("order_id"),
                            rs.getInt("product_id"),
                            rs.getString("title"),
                            rs.getString("product_type"),
                            rs.getInt("recipient_id"),
                            rs.getString("recipient_name"),
                            rs.getBigDecimal("paid_amount"),
                            rs.getTimestamp("order_date").toLocalDateTime(),
                            rs.getInt("days_since_purchase"),
                            rs.getInt("play_minutes"),
                            rs.getBoolean("owned"),
                            (Integer) rs.getObject("refund_id"),
                            rs.getString("refund_status"),
                            rs.getBoolean("is_eligible")));
                }
            }
        }
        return list;
    }

    /**
     * İade talebi açar; refund_id döndürür. Kurallar request_refund'dadır: yalnızca ödeyen
     * isteyebilir (GS010), bekleyen talep varsa GS013, koşullar sağlanmıyorsa GS007.
     */
    public int requestRefund(Connection connection, int itemId, String reason) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT request_refund(?, ?)")) {
            ps.setInt(1, itemId);
            ps.setString(2, reason);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    // ------------------------------------------------------------------
    // Admin (FR-18)

    /**
     * Bekleyen bütün talepler, en eskisi önce. Uygunluk v_refund_eligibility'den gelir (admin
     * bütün satırları görür) ama process_refund'ın kuralıyla hesaplanır: view'daki is_eligible
     * 14 günü bugüne göre sayar, onay ise talebin açıldığı ana göre (K-04). Tam veride 413
     * talep, ~0,4 sn (her satırda alıcının oynama süresi indeksle aranır).
     */
    public List<PendingRefund> pending(Connection connection) throws SQLException {
        List<PendingRefund> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT r.refund_id, r.requested_at, r.reason, r.amount,
                       e.item_id, e.order_id, e.order_date, e.title, e.product_type,
                       e.buyer_id, ub.username AS buyer_name,
                       e.recipient_id, ur.username AS recipient_name,
                       e.play_minutes, e.owned,
                       (e.owned AND e.play_minutes < 120
                        AND r.requested_at <= e.order_date + interval '14 days') AS can_approve
                  FROM refunds r
                  JOIN v_refund_eligibility e ON e.item_id = r.item_id
                  JOIN users ub ON ub.user_id = e.buyer_id
                  JOIN users ur ON ur.user_id = e.recipient_id
                 WHERE r.status = 'PENDING'
                 ORDER BY r.requested_at, r.refund_id
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new PendingRefund(
                        rs.getInt("refund_id"),
                        rs.getTimestamp("requested_at").toLocalDateTime(),
                        rs.getString("reason"),
                        rs.getBigDecimal("amount"),
                        rs.getInt("item_id"),
                        rs.getInt("order_id"),
                        rs.getTimestamp("order_date").toLocalDateTime(),
                        rs.getString("title"),
                        rs.getString("product_type"),
                        rs.getString("buyer_name"),
                        rs.getInt("buyer_id"),
                        rs.getString("recipient_name"),
                        rs.getInt("recipient_id"),
                        rs.getInt("play_minutes"),
                        rs.getBoolean("owned"),
                        rs.getBoolean("can_approve")));
            }
        }
        return list;
    }

    /**
     * Talebi onaylar veya reddeder. Onayda process_refund uygunluğu tekrar kontrol eder
     * (GS007), talebi APPROVED yapar, ödeyenin cüzdanına REFUND yazar, ürünü (ve oyunsa
     * ona bağlı DLC'leri) alıcının kütüphanesinden siler ve siparişin durumunu günceller.
     * Zaten sonuçlanmış talepte GS008. Admin kimliği app.user_id'den alınır.
     */
    public void processRefund(Connection connection, int refundId, boolean approve) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT process_refund(?, ?)")) {
            ps.setInt(1, refundId);
            ps.setBoolean(2, approve);
            ps.execute();
        }
    }
}
