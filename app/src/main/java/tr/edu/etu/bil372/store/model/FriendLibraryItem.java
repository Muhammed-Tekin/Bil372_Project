package tr.edu.etu.bil372.store.model;

import java.time.LocalDateTime;

/** Arkadaşın kütüphanesindeki bir ürün (friend_library, FR-09). */
public record FriendLibraryItem(int productId, String title, String productType, LocalDateTime acquiredAt,
                                long playMinutes) {

    public boolean isGame() {
        return "GAME".equals(productType);
    }
}
