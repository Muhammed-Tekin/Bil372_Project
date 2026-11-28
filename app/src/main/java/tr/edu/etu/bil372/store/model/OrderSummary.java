package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Siparişlerim ekranındaki bir sipariş (FR-08): kalem ve hediye sayısıyla birlikte. */
public record OrderSummary(int orderId, LocalDateTime orderDate, BigDecimal total, String status,
                           int itemCount, int giftCount) {

    public String statusLabel() {
        return switch (status) {
            case "COMPLETED" -> "Tamamlandı";
            case "PARTIALLY_REFUNDED" -> "Kısmen iade edildi";
            case "REFUNDED" -> "İade edildi";
            default -> status;
        };
    }

    /** "3" ya da "3 (1 hediye)" */
    public String itemsLabel() {
        return giftCount == 0 ? String.valueOf(itemCount) : itemCount + " (" + giftCount + " hediye)";
    }
}
