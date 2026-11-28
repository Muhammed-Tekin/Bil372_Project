package tr.edu.etu.bil372.store.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.db.Tx;
import tr.edu.etu.bil372.store.model.OrderSummary;
import tr.edu.etu.bil372.store.model.PendingRefund;
import tr.edu.etu.bil372.store.model.RefundRow;
import tr.edu.etu.bil372.store.repository.RefundRepository;

/**
 * Siparişlerim ve iade talebi (FR-08). Talep tek bir request_refund() çağrısıdır; parayı
 * cüzdana döndüren onay adımı admin tarafındadır (FR-18, process_refund transaction'ı).
 * Bütün çağrılar Background'ın tek thread'inde çalışmalıdır (K-10).
 */
public class RefundService {

    /** refunds.reason sütununun uzunluğu (VARCHAR(300)). */
    public static final int MAX_REASON_LENGTH = 300;

    private final RefundRepository refunds = new RefundRepository();

    public List<OrderSummary> myOrders() throws SQLException {
        return refunds.myOrders(connection());
    }

    public List<RefundRow> orderItems(int orderId) throws SQLException {
        return refunds.orderItems(connection(), orderId);
    }

    /**
     * İade talebi açar; refund_id döndürür. Boş gerekçe NULL olarak yazılır, uzun gerekçe
     * sütun sınırına kısaltılır.
     */
    public int request(int itemId, String reason) throws SQLException {
        String r = reason == null ? "" : reason.strip();
        if (r.length() > MAX_REASON_LENGTH) {
            r = r.substring(0, MAX_REASON_LENGTH);
        }
        return refunds.requestRefund(connection(), itemId, r.isEmpty() ? null : r);
    }

    // ------------------------------------------------------------------
    // Admin (FR-18)

    /** Bekleyen talepler, en eskisi önce, onay anındaki uygunlukla. */
    public List<PendingRefund> pending() throws SQLException {
        return refunds.pending(connection());
    }

    /**
     * Talebi onaylar ya da reddeder. process_refund tek çağrıdır ama birden fazla tabloyu
     * değiştirir (refunds, wallet_transactions, players, library, orders); açık bir
     * transaction içinde çalıştırılır (TK-04): hata olursa hiçbir değişiklik kalmaz.
     */
    public void decide(int refundId, boolean approve) throws SQLException {
        Tx.inTransaction(connection(), c -> {
            refunds.processRefund(c, refundId, approve);
            return null;
        });
    }

    private static Connection connection() {
        return Session.current().connection();
    }
}
