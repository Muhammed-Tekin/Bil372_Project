package tr.edu.etu.bil372.store.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.FriendLibraryItem;
import tr.edu.etu.bil372.store.model.FriendRow;
import tr.edu.etu.bil372.store.model.PlayerProfile;
import tr.edu.etu.bil372.store.model.Review;
import tr.edu.etu.bil372.store.model.WishlistItem;
import tr.edu.etu.bil372.store.repository.SocialRepository;

/**
 * Arkadaşlar, istek listesi, değerlendirme ve profil (FR-09–FR-12). Hepsi tek tablolu
 * işlemlerdir (docs/14); kurallar RLS politikalarında ve değerlendirme trigger'ındadır.
 * Bütün çağrılar Background'ın tek thread'inde çalışmalıdır (K-10).
 */
public class SocialService {

    /** Değerlendirme metninin ekranda izin verilen uzunluğu (sütun TEXT; makul bir sınır). */
    public static final int MAX_REVIEW_LENGTH = 2000;
    /** Oyuncu aramasında en az bu kadar karakter yazılmalı. */
    public static final int MIN_SEARCH_LENGTH = 2;

    private final SocialRepository social = new SocialRepository();

    // Arkadaşlar --------------------------------------------------------

    public List<FriendRow> friendships() throws SQLException {
        return social.friendships(connection());
    }

    public List<FriendRow> searchPlayers(String text) throws SQLException {
        if (text == null || text.strip().length() < MIN_SEARCH_LENGTH) {
            throw new IllegalArgumentException("Aramak için en az " + MIN_SEARCH_LENGTH + " karakter yazın.");
        }
        return social.searchPlayers(connection(), text);
    }

    public void sendRequest(int otherId) throws SQLException {
        social.sendRequest(connection(), otherId);
    }

    /** Gelen isteği kabul eder; istek bu arada geri çekildiyse IllegalStateException. */
    public void accept(int otherId) throws SQLException {
        if (!social.accept(connection(), otherId)) {
            throw new IllegalStateException("Bu istek artık yok; liste yenilendi.");
        }
    }

    public void remove(int otherId) throws SQLException {
        social.remove(connection(), otherId);
    }

    public List<FriendLibraryItem> friendLibrary(int friendId) throws SQLException {
        return social.friendLibrary(connection(), friendId);
    }

    // İstek listesi -----------------------------------------------------

    public List<WishlistItem> wishlist() throws SQLException {
        return social.wishlist(connection());
    }

    public boolean inWishlist(int productId) throws SQLException {
        return social.inWishlist(connection(), productId);
    }

    public void addToWishlist(int productId) throws SQLException {
        social.addToWishlist(connection(), productId);
    }

    public void removeFromWishlist(int productId) throws SQLException {
        social.removeFromWishlist(connection(), productId);
    }

    // Değerlendirmeler ve profil -----------------------------------------

    public Optional<Review> myReview(int gameId) throws SQLException {
        return social.myReview(connection(), gameId);
    }

    public List<Review> myReviews() throws SQLException {
        return social.myReviews(connection());
    }

    /**
     * Değerlendirmeyi kaydeder: reviewId null ise yeni, değilse günceller. Metin isteğe
     * bağlıdır ve en fazla 2.000 karakterdir.
     */
    public void saveReview(Integer reviewId, int gameId, boolean recommended, String body) throws SQLException {
        if (body != null && body.strip().length() > MAX_REVIEW_LENGTH) {
            throw new IllegalArgumentException("Değerlendirme en fazla " + MAX_REVIEW_LENGTH + " karakter olabilir.");
        }
        if (reviewId == null) {
            social.addReview(connection(), gameId, recommended, body);
        } else if (!social.updateReview(connection(), reviewId, recommended, body)) {
            throw new IllegalStateException("Değerlendirme bulunamadı; liste yenilendi.");
        }
    }

    public void deleteReview(int reviewId) throws SQLException {
        social.deleteReview(connection(), reviewId);
    }

    public Optional<PlayerProfile> profile() throws SQLException {
        return social.profile(connection());
    }

    private static Connection connection() {
        return Session.current().connection();
    }
}
