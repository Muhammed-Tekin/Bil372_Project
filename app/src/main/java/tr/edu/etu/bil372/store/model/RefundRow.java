package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Bir sipariş kalemi ve iade durumu (v_refund_eligibility satırı, FR-08). Oynama süresi
 * her zaman alıcınındır (hediyede de, BR-18).
 */
public record RefundRow(int itemId, int orderId, int productId, String title, String productType,
                        int recipientId, String recipientName, BigDecimal paidAmount,
                        LocalDateTime orderDate, int daysSincePurchase, int playMinutes, boolean owned,
                        Integer refundId, String refundStatus, boolean eligible) {

    /** "İade iste" düğmesi: koşullar sağlanıyor ve daha önce talep edilmemiş. */
    public boolean canRequest() {
        return eligible && refundStatus == null;
    }

    public String typeLabel() {
        return "GAME".equals(productType) ? "Oyun" : "DLC";
    }

    /**
     * İade durumu ya da neden istenemediği. Koşullar view'daki is_eligible ile aynı sırada
     * okunur: sahiplik, 2 saat oynama, 14 gün (docs/12, v_refund_eligibility).
     */
    public String refundLabel() {
        if (refundStatus != null) {
            return switch (refundStatus) {
                case "PENDING" -> "Talep bekliyor";
                case "APPROVED" -> "İade edildi";
                case "REJECTED" -> "Talep reddedildi";
                default -> refundStatus;
            };
        }
        if (eligible) {
            return "İade edilebilir";
        }
        if (!owned) {
            return "Kütüphanede değil";
        }
        if (playMinutes >= 120) {
            return "2 saatten fazla oynandı";
        }
        return "14 gün geçti";
    }
}
