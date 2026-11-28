package tr.edu.etu.bil372.store.service;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.db.Tx;
import tr.edu.etu.bil372.store.model.DiscountRow;
import tr.edu.etu.bil372.store.model.Genre;
import tr.edu.etu.bil372.store.model.ProductDraft;
import tr.edu.etu.bil372.store.model.PublisherAchievement;
import tr.edu.etu.bil372.store.model.PublisherProduct;
import tr.edu.etu.bil372.store.model.SalesRow;
import tr.edu.etu.bil372.store.repository.PublisherRepository;

/**
 * Yayıncı işlemleri (FR-13–FR-16). Ürün ekleme ve düzenleme birden fazla tabloyu değiştirir
 * (products + games/dlcs + game_genres + game_languages) ve tek transaction'dır (TK-04):
 * herhangi bir adım hata verirse hiçbir şey kalmaz. Diğer işlemler tek ifadedir.
 *
 * <p>Girdiler burada kullanıcıya hızlı geri bildirim için denetlenir (IllegalArgumentException,
 * mesajı ekranda gösterilir); aynı kurallar veritabanında CHECK, EXCLUDE ve RLS olarak da vardır.
 * Bütün çağrılar Background'ın tek thread'inde çalışmalıdır (K-10).
 */
public class PublisherService {

    public static final List<Integer> AGE_RATINGS = List.of(3, 7, 12, 16, 18);
    public static final BigDecimal MAX_PRICE = new BigDecimal("999999.99");

    private final PublisherRepository repo = new PublisherRepository();

    // Ürünler -----------------------------------------------------------

    public List<PublisherProduct> products() throws SQLException {
        return repo.products(connection());
    }

    public Optional<ProductDraft> draft(int productId) throws SQLException {
        return repo.draft(connection(), productId);
    }

    public List<Genre> genres() throws SQLException {
        return repo.genres(connection());
    }

    /** Ürünü ekler ya da günceller; product_id döndürür. */
    public int save(ProductDraft input) throws SQLException {
        ProductDraft d = validate(input);
        return Tx.inTransaction(connection(), c -> {
            if (d.isNew()) {
                int id = repo.insertProduct(c, d);
                if (d.isGame()) {
                    repo.insertGame(c, id, d);
                    repo.replaceGenres(c, id, d.genreIds());
                    repo.replaceLanguages(c, id, d.languages());
                } else {
                    repo.insertDlc(c, id, d.baseGameId());
                }
                return id;
            }
            repo.updateProduct(c, d);
            if (d.isGame()) {
                repo.updateGame(c, d);
                repo.replaceGenres(c, d.productId(), d.genreIds());
                repo.replaceLanguages(c, d.productId(), d.languages());
            }
            return d.productId();
        });
    }

    public void setListed(int productId, boolean listed) throws SQLException {
        repo.setListed(connection(), productId, listed);
    }

    public void setPrice(int productId, BigDecimal price) throws SQLException {
        repo.setPrice(connection(), productId, checkPrice(price));
    }

    // İndirimler --------------------------------------------------------

    public List<DiscountRow> discounts(int productId) throws SQLException {
        return repo.discounts(connection(), productId);
    }

    /**
     * İndirim ekler. Başlangıç geçmişte olamaz (geçmiş satışların indirim bilgisi değişmesin
     * diye); çakışma veritabanında EXCLUDE ile engellenir (23P01).
     */
    public void addDiscount(int productId, int percent, LocalDateTime start, LocalDateTime end) throws SQLException {
        if (percent < 1 || percent > 90) {
            throw new IllegalArgumentException("İndirim yüzdesi 1 ile 90 arasında olmalı.");
        }
        if (start == null || end == null) {
            throw new IllegalArgumentException("Başlangıç ve bitiş tarihini seçin.");
        }
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("Bitiş başlangıçtan sonra olmalı.");
        }
        if (start.isBefore(LocalDateTime.now().minusMinutes(1))) {
            throw new IllegalArgumentException("Başlangıç geçmişte olamaz.");
        }
        repo.addDiscount(connection(), productId, percent, start, end);
    }

    /** Başlamamış indirimi siler, geçerli olanı şimdi bitirir; bitmiş indirim değişmez. */
    public void cancelDiscount(DiscountRow d) throws SQLException {
        boolean done = switch (d.status()) {
            case UPCOMING -> repo.deleteUpcomingDiscount(connection(), d.discountId());
            case ACTIVE -> repo.endActiveDiscount(connection(), d.discountId());
            case PAST -> false;
        };
        if (!done) {
            throw new IllegalStateException("Bu indirim değiştirilemez (bitmiş ya da durumu değişmiş); liste yenilendi.");
        }
    }

    // Başarımlar ---------------------------------------------------------

    public List<PublisherAchievement> achievements(int gameId) throws SQLException {
        return repo.achievements(connection(), gameId);
    }

    /** achNo null ise yeni başarım ekler, değilse günceller. */
    public void saveAchievement(int gameId, Integer achNo, String name, String description, int points)
            throws SQLException {
        String n = name == null ? "" : name.strip();
        if (n.isEmpty() || n.length() > 100) {
            throw new IllegalArgumentException("Başarım adı 1–100 karakter olmalı.");
        }
        if (description != null && description.strip().length() > 300) {
            throw new IllegalArgumentException("Açıklama en fazla 300 karakter olabilir.");
        }
        if (points < 5 || points > 100) {
            throw new IllegalArgumentException("Puan 5 ile 100 arasında olmalı.");
        }
        if (achNo == null) {
            repo.addAchievement(connection(), gameId, n, description, points);
        } else {
            repo.updateAchievement(connection(), gameId, achNo, n, description, points);
        }
    }

    // Satış raporları ----------------------------------------------------

    /** months: son kaç ay (bu ay dahil); null ise bütün zamanlar. */
    public List<SalesRow> monthly(Integer months) throws SQLException {
        return repo.monthly(connection(), fromMonth(months));
    }

    public List<SalesRow> byProduct(Integer months) throws SQLException {
        return repo.byProduct(connection(), fromMonth(months));
    }

    // ------------------------------------------------------------------

    /** Formu denetler ve temizlenmiş bir kopyasını döndürür. */
    static ProductDraft validate(ProductDraft d) {
        String title = d.title() == null ? "" : d.title().strip();
        if (title.isEmpty() || title.length() > 150) {
            throw new IllegalArgumentException("Başlık 1–150 karakter olmalı.");
        }
        if (d.releaseDate() == null) {
            throw new IllegalArgumentException("Çıkış tarihini seçin.");
        }
        if (!AGE_RATINGS.contains(d.ageRating())) {
            throw new IllegalArgumentException("Yaş sınırı 3, 7, 12, 16 veya 18 olmalı.");
        }
        BigDecimal price = d.isNew() ? checkPrice(d.basePrice()) : d.basePrice();
        String developer = d.developer();
        List<Integer> genres = d.genreIds() == null ? List.of() : d.genreIds();
        List<String> languages = List.of();
        if (d.isGame()) {
            developer = developer == null ? "" : developer.strip();
            if (developer.isEmpty() || developer.length() > 100) {
                throw new IllegalArgumentException("Geliştirici 1–100 karakter olmalı.");
            }
            if (d.minRamGb() < 1 || d.minRamGb() > 512) {
                throw new IllegalArgumentException("En az RAM 1–512 GB olmalı.");
            }
            if (d.storageGb() < 1 || d.storageGb() > 2000) {
                throw new IllegalArgumentException("Depolama 1–2000 GB olmalı.");
            }
            if (genres.isEmpty()) {
                throw new IllegalArgumentException("En az bir tür seçin.");
            }
            languages = parseLanguages(d.languages());
        } else if (d.isNew() && d.baseGameId() == null) {
            throw new IllegalArgumentException("DLC'nin ana oyununu seçin.");
        }
        return new ProductDraft(d.productId(), d.productType(), title, d.description(), price, d.releaseDate(),
                d.ageRating(), d.listed(), d.baseGameId(), developer, d.minRamGb(), d.storageGb(),
                List.copyOf(new LinkedHashSet<>(genres)), languages);
    }

    /** "tr, en ,DE" → [tr, en, de]; en az bir dil, her biri iki harf (ISO 639-1). */
    static List<String> parseLanguages(List<String> raw) {
        Set<String> codes = new LinkedHashSet<>();
        if (raw != null) {
            for (String part : raw) {
                for (String code : part.split("[,\\s]+")) {
                    String c = code.strip().toLowerCase(Locale.ROOT);
                    if (c.isEmpty()) {
                        continue;
                    }
                    if (!c.matches("[a-z]{2}")) {
                        throw new IllegalArgumentException("Dil kodları iki harf olmalı (ör. tr, en): \"" + code + "\"");
                    }
                    codes.add(c);
                }
            }
        }
        if (codes.isEmpty()) {
            throw new IllegalArgumentException("En az bir dil yazın (ör. tr, en).");
        }
        return new ArrayList<>(codes);
    }

    static BigDecimal checkPrice(BigDecimal price) {
        if (price == null || price.signum() < 0 || price.compareTo(MAX_PRICE) > 0) {
            throw new IllegalArgumentException("Fiyat 0 ile 999.999,99 TL arasında olmalı.");
        }
        if (price.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Fiyatta en fazla 2 kuruş hanesi olabilir.");
        }
        return price.setScale(2, java.math.RoundingMode.UNNECESSARY);
    }

    private static LocalDate fromMonth(Integer months) {
        return months == null ? null : LocalDate.now().withDayOfMonth(1).minusMonths(months - 1L);
    }

    private static Connection connection() {
        return Session.current().connection();
    }
}
