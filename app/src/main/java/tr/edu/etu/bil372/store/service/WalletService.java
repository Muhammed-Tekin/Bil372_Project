package tr.edu.etu.bil372.store.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.WalletTx;
import tr.edu.etu.bil372.store.repository.WalletRepository;

/**
 * Cüzdan (FR-05): bakiye, bakiye yükleme ve hareket listesi. Yükleme tek bir deposit()
 * çağrısıdır; bakiye güncellemesi ve DEPOSIT hareketi fonksiyonun içinde birlikte yazılır.
 * Bütün çağrılar Background'ın tek thread'inde çalışmalıdır (K-10).
 */
public class WalletService {

    /** Tek seferde yüklenebilecek en büyük tutar; deposit() aynı sınırı GS012 ile uygular. */
    public static final BigDecimal MAX_DEPOSIT = new BigDecimal("5000");

    private final WalletRepository wallet = new WalletRepository();

    public BigDecimal balance() throws SQLException {
        return wallet.balance(connection());
    }

    /** Tutarı yükler ve yeni bakiyeyi döndürür. */
    public BigDecimal deposit(BigDecimal amount) throws SQLException {
        return wallet.deposit(connection(), amount);
    }

    public List<WalletTx> history() throws SQLException {
        return wallet.history(connection());
    }

    /**
     * Kullanıcının yazdığı tutarı okur: "100", "100,5", "100.50", "1.250" ve "1.250,00" kabul edilir.
     * Geçersizse, 0 veya altındaysa, kuruşu 2 haneden fazlaysa ya da 5.000 TL'yi aşıyorsa
     * IllegalArgumentException (mesajı ekranda gösterilir). Veritabanı aynı kuralı ayrıca
     * denetler (GS012); burası kullanıcıya hızlı geri bildirim içindir.
     */
    public static BigDecimal parseAmount(String text) {
        String s = text == null ? "" : text.trim().replace(" ", "").replace("TL", "").replace("tl", "");
        if (s.isEmpty()) {
            throw new IllegalArgumentException("Yüklenecek tutarı yazın.");
        }
        if (s.contains(",")) {
            // Türkçe yazım: nokta binlik ayırıcı, virgül kuruş ayırıcı
            s = s.replace(".", "").replace(',', '.');
        } else if (s.indexOf('.') != s.lastIndexOf('.') || s.matches("\\d{1,3}\\.\\d{3}")) {
            // "1.250" ya da "1.250.000": Türkçe binlik ayırıcı ("1.250" 1,25 TL değil)
            s = s.replace(".", "");
        }
        BigDecimal amount;
        try {
            amount = new BigDecimal(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Tutar sayı olmalı, ör. 100 veya 49,90.");
        }
        if (amount.scale() > 2 && amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Tutarda en fazla 2 kuruş hanesi olabilir.");
        }
        if (amount.signum() <= 0 || amount.compareTo(MAX_DEPOSIT) > 0) {
            throw new IllegalArgumentException("Yükleme tutarı 0'dan büyük ve en fazla 5.000 TL olmalı.");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static Connection connection() {
        return Session.current().connection();
    }
}
