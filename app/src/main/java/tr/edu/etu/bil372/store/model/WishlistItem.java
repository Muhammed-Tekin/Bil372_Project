package tr.edu.etu.bil372.store.model;

import java.time.LocalDateTime;

/**
 * İstek listesindeki bir ürün (FR-10). item mağazadan kaldırılmış ürünlerde null'dır;
 * oyuncu products tablosunu okuyamadığı için o durumda ad bilinmez.
 */
public record WishlistItem(int productId, LocalDateTime addedAt, CatalogItem item) {

    public boolean available() {
        return item != null;
    }

    public boolean discounted() {
        return item != null && item.isDiscounted();
    }
}
