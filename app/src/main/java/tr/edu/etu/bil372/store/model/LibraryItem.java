package tr.edu.etu.bil372.store.model;

import java.time.LocalDateTime;

/**
 * Kütüphanedeki bir ürün (v_library satırı, FR-06). Mağazadan kaldırılmış ürünler de
 * gelir (listed = false). Oynama süresi ve son oynama yalnızca oyunlarda dolar.
 */
public record LibraryItem(int productId, String title, String productType, String baseGameTitle,
                          LocalDateTime acquiredAt, String source, boolean listed, long playMinutes,
                          LocalDateTime lastPlayed) {

    /** Yalnızca oyunlar başlatılabilir; DLC ana oyunla birlikte oynanır. */
    public boolean isGame() {
        return "GAME".equals(productType);
    }

    public String typeLabel() {
        return isGame() ? "Oyun" : "DLC";
    }

    public String sourceLabel() {
        return switch (source) {
            case "PURCHASE" -> "Satın alma";
            case "GIFT" -> "Hediye";
            case "FREE" -> "Ücretsiz";
            default -> source;
        };
    }
}
