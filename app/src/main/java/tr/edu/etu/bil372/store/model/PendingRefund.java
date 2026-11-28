package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Admin iade ekranında bekleyen bir talep ve onay anındaki uygunluğu (FR-18).
 * {@code canApprove} process_refund'ın kuralıyla aynıdır: ürün alıcının kütüphanesinde,
 * 2 saatten az oynanmış ve talep satın alımdan sonraki 14 gün içinde açılmış (K-04).
 */
public record PendingRefund(
        int refundId,
        LocalDateTime requestedAt,
        String reason,
        BigDecimal amount,
        int itemId,
        int orderId,
        LocalDateTime orderDate,
        String title,
        String productType,
        String buyerName,
        int buyerId,
        String recipientName,
        int recipientId,
        int playMinutes,
        boolean owned,
        boolean canApprove) {

    public boolean isGift() {
        return buyerId != recipientId;
    }

    public String typeLabel() {
        return "GAME".equals(productType) ? "Oyun" : "DLC";
    }

    /** Talep satın alımdan kaç gün sonra açıldı. */
    public long requestDay() {
        return java.time.Duration.between(orderDate, requestedAt).toDays();
    }

    /** Onaylanamıyorsa nedeni; onaylanabiliyorsa boş metin. */
    public String blockReason() {
        if (canApprove) {
            return "";
        }
        if (!owned) {
            return "Ürün artık alıcının kütüphanesinde değil";
        }
        if (playMinutes >= 120) {
            return "2 saatten fazla oynanmış";
        }
        return "Talep 14 günden sonra açılmış";
    }
}
