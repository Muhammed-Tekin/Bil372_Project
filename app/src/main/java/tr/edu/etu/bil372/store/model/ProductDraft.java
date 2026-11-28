package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Ürün ekleme ve düzenleme formu (FR-13). productId yeni üründe null. Oyunlara özgü alanlar
 * (geliştirici, RAM, depolama, türler, diller) DLC'de kullanılmaz; DLC'nin ana oyunu
 * (baseGameId) yalnızca eklerken seçilir.
 */
public record ProductDraft(Integer productId, String productType, String title, String description,
                           BigDecimal basePrice, LocalDate releaseDate, int ageRating, boolean listed,
                           Integer baseGameId, String developer, int minRamGb, int storageGb,
                           List<Integer> genreIds, List<String> languages) {

    public boolean isGame() {
        return "GAME".equals(productType);
    }

    public boolean isNew() {
        return productId == null;
    }
}
