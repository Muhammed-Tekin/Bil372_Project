package tr.edu.etu.bil372.store.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.AchievementStat;
import tr.edu.etu.bil372.store.model.CatalogItem;
import tr.edu.etu.bil372.store.model.Genre;
import tr.edu.etu.bil372.store.model.ProductReview;
import tr.edu.etu.bil372.store.model.Review;
import tr.edu.etu.bil372.store.repository.CatalogRepository;
import tr.edu.etu.bil372.store.repository.CatalogRepository.Filter;
import tr.edu.etu.bil372.store.repository.CatalogRepository.Page;
import tr.edu.etu.bil372.store.repository.LibraryRepository;
import tr.edu.etu.bil372.store.repository.SocialRepository;

/**
 * Mağaza ve ürün detayı (FR-02, FR-03). Yalnızca okuma yapar; oturumun bağlantısını kullanır.
 * Ürün detayı oyuncunun istek listesi ve değerlendirme durumunu da getirir (FR-10, FR-11);
 * bunları değiştirmek SocialService'tedir.
 */
public class CatalogService {

    /** Ürün detayı ekranının ihtiyaç duyduğu her şey. */
    public record ProductDetail(
            CatalogItem item,
            boolean owned,
            CatalogItem baseGame,              // DLC ise ana oyun (mağazadan kaldırılmışsa null)
            boolean baseGameOwned,             // DLC ise oyuncu ana oyuna sahip mi
            List<CatalogItem> dlcs,            // oyunsa DLC'leri
            List<AchievementStat> achievements,
            List<ProductReview> reviews,
            boolean wishlisted,                // ürün istek listesinde mi (FR-10)
            Review myReview,                   // oyuncunun bu oyundaki değerlendirmesi, yoksa null (FR-11)
            Long myPlayMinutes) {              // oyuncunun bu oyundaki süresi; oyuna sahip değilse null

        /** Değerlendirme ve başarımların ait olduğu oyun: oyunsa kendisi, DLC ise ana oyunu. */
        public int gameId() {
            return item.isDlc() ? item.baseGameId() : item.productId();
        }
    }

    private static final int REVIEW_LIMIT = 20;

    private final CatalogRepository repository = new CatalogRepository();
    private final SocialRepository social = new SocialRepository();
    private final LibraryRepository library = new LibraryRepository();

    public Page search(Filter filter, int pageNo) throws SQLException {
        return repository.search(connection(), filter, pageNo);
    }

    public List<Genre> genres() throws SQLException {
        return repository.genres(connection());
    }

    public List<String> publisherNames() throws SQLException {
        return repository.publisherNames(connection());
    }

    /** Ürün detayı; ürün mağazada yoksa boş döner. */
    public Optional<ProductDetail> detail(int productId) throws SQLException {
        Connection c = connection();
        Optional<CatalogItem> found = repository.find(c, productId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        CatalogItem item = found.get();
        boolean owned = repository.ownedByCurrentUser(c, productId);

        // DLC'nin başarımı, değerlendirmesi ve DLC'si yoktur; bunlar ana oyuna aittir
        int gameId = item.isDlc() ? item.baseGameId() : item.productId();
        CatalogItem baseGame = null;
        boolean baseGameOwned = false;
        List<CatalogItem> dlcs = List.of();
        if (item.isDlc()) {
            baseGame = repository.find(c, gameId).orElse(null);
            baseGameOwned = repository.ownedByCurrentUser(c, gameId);
        } else {
            dlcs = repository.dlcsOf(c, gameId);
        }
        return Optional.of(new ProductDetail(
                item, owned, baseGame, baseGameOwned, dlcs,
                repository.achievements(c, gameId),
                repository.latestReviews(c, gameId, REVIEW_LIMIT),
                social.inWishlist(c, productId),
                social.myReview(c, gameId).orElse(null),
                library.playMinutes(c, gameId)));
    }

    private static Connection connection() {
        return Session.current().connection();
    }
}
