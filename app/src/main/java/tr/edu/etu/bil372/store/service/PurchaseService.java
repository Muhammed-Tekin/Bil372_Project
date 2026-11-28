package tr.edu.etu.bil372.store.service;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.db.Tx;
import tr.edu.etu.bil372.store.model.CartLine;
import tr.edu.etu.bil372.store.model.CatalogItem;
import tr.edu.etu.bil372.store.model.Friend;
import tr.edu.etu.bil372.store.repository.CatalogRepository;
import tr.edu.etu.bil372.store.repository.OrderRepository;
import tr.edu.etu.bil372.store.repository.SocialRepository;
import tr.edu.etu.bil372.store.repository.WalletRepository;

/**
 * Sepet ve satın alma (FR-04). Sepetin tamamı tek transaction'dır (TK-04):
 *
 * <pre>
 * BEGIN
 *   create_order()                      → order_id
 *   purchase_item(order_id, ürün, alıcı)  (sepetteki her satır için)
 *   finalize_order(order_id)            → toplam
 * COMMIT     — hata yoksa
 * ROLLBACK   — herhangi bir satır hata verirse: sipariş, kalemler, kütüphane ve bakiye
 *              hiç değişmemiş olur
 * </pre>
 *
 * Bütün çağrılar Background'ın tek thread'inde çalışmalıdır (K-10).
 */
public class PurchaseService {

    private static final Logger LOG = Logger.getLogger(PurchaseService.class.getName());

    /** Tamamlanan satın almanın özeti. */
    public record Receipt(int orderId, int itemCount, BigDecimal total, BigDecimal newBalance) {
    }

    /**
     * Sepetteki bir satır veritabanında reddedildi; transaction geri alındı.
     * Nedeni (GS0xx) cause'daki SQLException'dadır; DbErrors onu Türkçe mesaja çevirir.
     */
    public static class CheckoutException extends Exception {
        private final CartLine line;

        public CheckoutException(CartLine line, SQLException cause) {
            super("Satın alma geri alındı: " + line.item().title(), cause);
            this.line = line;
        }

        /** Reddedilen satır; sipariş açılırken ya da kapanırken çıkan hatalarda null. */
        public CartLine line() {
            return line;
        }
    }

    private final OrderRepository orders = new OrderRepository();
    private final WalletRepository wallet = new WalletRepository();
    private final SocialRepository social = new SocialRepository();
    private final CatalogRepository catalog = new CatalogRepository();

    /** Sepeti tek transaction'da satın alır. Sepet boşsa veritabanı GS006 verir. */
    public Receipt checkout(List<CartLine> lines) throws CheckoutException, SQLException {
        Connection c = connection();
        int[] orderId = new int[1];
        BigDecimal total;
        try {
            total = Tx.inTransaction(c, conn -> {
                orderId[0] = orders.createOrder(conn);
                for (CartLine line : lines) {
                    try {
                        orders.purchaseItem(conn, orderId[0], line.item().productId(), line.recipientId());
                    } catch (SQLException e) {
                        // Tx bu hatayı yakalayıp ROLLBACK yapar; satır bilgisi ekranda gösterilir
                        throw new LineFailure(line, e);
                    }
                }
                return orders.finalizeOrder(conn, orderId[0]);
            });
        } catch (LineFailure f) {
            LOG.info(() -> "Satın alma geri alındı (" + f.line.item().title() + "): " + f.sql.getSQLState());
            throw new CheckoutException(f.line, f.sql);
        }
        LOG.info(() -> "Sipariş " + orderId[0] + " tamamlandı: " + lines.size() + " kalem, " + total + " TL");
        return new Receipt(orderId[0], lines.size(), total, wallet.balance(c));
    }

    /** Oturumdaki oyuncunun bakiyesi. */
    public BigDecimal balance() throws SQLException {
        return wallet.balance(connection());
    }

    /** Hediye alıcısı olarak seçilebilecek kabul edilmiş arkadaşlar. */
    public List<Friend> friends() throws SQLException {
        return social.acceptedFriends(connection());
    }

    /**
     * Sepetteki ürünlerin güncel fiyatları. Sepete eklendikten sonra indirim başlamış ya da
     * bitmiş olabilir; ödenen tutarı veritabanı belirler, ekran bunu gösterir.
     * Mağazadan kaldırılmış ürün boş döner (satın alınırsa GS004 verir).
     */
    public List<Optional<CatalogItem>> currentItems(List<CartLine> lines) throws SQLException {
        Connection c = connection();
        List<Optional<CatalogItem>> items = new ArrayList<>();
        for (CartLine line : lines) {
            items.add(catalog.find(c, line.item().productId()));
        }
        return items;
    }

    private static Connection connection() {
        return Session.current().connection();
    }

    /**
     * Satır hatasını Tx'ten geçirmek için: Tx SQLException ve RuntimeException'da ROLLBACK
     * yapar; satır bilgisini taşıyabilmek için RuntimeException olarak fırlatılır.
     */
    private static final class LineFailure extends RuntimeException {
        private final CartLine line;
        private final SQLException sql;

        LineFailure(CartLine line, SQLException cause) {
            super(cause);
            this.line = line;
            this.sql = cause;
        }
    }
}
