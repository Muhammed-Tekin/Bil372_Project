package tr.edu.etu.bil372.store.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.CartLine;
import tr.edu.etu.bil372.store.model.CatalogItem;

/**
 * Bellekte tutulan sepet (FR-04; docs/14 "Sepet bellekte tutulur"). Veritabanına hiçbir şey
 * yazmaz; satın alma PurchaseService.checkout ile tek transaction'da yapılır.
 * Mağaza ve ürün detayı ürünü oyuncunun kendisi için ekler; alıcı sepet ekranında
 * arkadaşla değiştirilebilir. Sepet giriş yapan kullanıcıya aittir: başka bir kullanıcı
 * girdiğinde ilk erişimde kendiliğinden boşalır.
 */
public final class Cart {

    public static final String SELF_LABEL = "Kendim";

    private static final List<CartLine> LINES = new ArrayList<>();
    private static int ownerUserId = -1;

    private Cart() {
    }

    /** Sepet başka bir kullanıcıya aitse boşaltır. Her erişimde çağrılır. */
    private static void ensureOwner() {
        int current = Session.current().userId();
        if (current != ownerUserId) {
            LINES.clear();
            ownerUserId = current;
        }
    }

    /** Ürünü oturumdaki oyuncu için ekler. Aynı ürün aynı alıcıya ikinci kez eklenmez. */
    public static synchronized boolean addForSelf(CatalogItem item) {
        ensureOwner();
        int self = Session.current().userId();
        if (contains(item.productId(), self)) {
            return false;
        }
        LINES.add(new CartLine(item, self, SELF_LABEL));
        return true;
    }

    /** Ürün bu alıcı için sepette mi. */
    public static synchronized boolean contains(int productId, int recipientId) {
        ensureOwner();
        return LINES.stream().anyMatch(l -> l.item().productId() == productId && l.recipientId() == recipientId);
    }

    /** Ürün oturumdaki oyuncu için sepette mi. */
    public static synchronized boolean containsForSelf(int productId) {
        return contains(productId, Session.current().userId());
    }

    public static synchronized void replace(int index, CartLine line) {
        ensureOwner();
        LINES.set(index, line);
    }

    public static synchronized void remove(int index) {
        ensureOwner();
        LINES.remove(index);
    }

    public static synchronized void clear() {
        ensureOwner();
        LINES.clear();
    }

    /** Sepetin değiştirilemez bir kopyası. */
    public static synchronized List<CartLine> lines() {
        ensureOwner();
        return Collections.unmodifiableList(new ArrayList<>(LINES));
    }

    public static synchronized int size() {
        ensureOwner();
        return LINES.size();
    }
}
