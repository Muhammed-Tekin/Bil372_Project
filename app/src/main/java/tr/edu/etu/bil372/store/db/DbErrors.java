package tr.edu.etu.bil372.store.db;

import java.sql.SQLException;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Hataları kullanıcıya gösterilecek Türkçe mesajlara çevirir (docs/14, "DbErrors eşlemesi").
 * İş kuralı hataları veritabanından GS0xx SQLSTATE kodlarıyla gelir (docs/12, "Hata kodları").
 * Teknik ayrıntı kullanıcıya gösterilmez, log'a yazılır.
 */
public final class DbErrors {

    private static final Logger LOG = Logger.getLogger(DbErrors.class.getName());

    private static final Map<String, String> MESSAGES = Map.ofEntries(
            Map.entry("GS001", "Bakiyeniz yetersiz."),
            Map.entry("GS002", "Bu ürün zaten kütüphanenizde (veya alıcının kütüphanesinde)."),
            Map.entry("GS003", "Bu DLC için önce ana oyuna sahip olmalısınız."),
            Map.entry("GS004", "Bu ürün artık satışta değil."),
            Map.entry("GS005", "Hediye yalnızca arkadaşlarınıza gönderilebilir."),
            Map.entry("GS006", "Sepetiniz boş."),
            Map.entry("GS007", "Bu satın alma iade koşullarını sağlamıyor (2 saat / 14 gün)."),
            Map.entry("GS008", "Bu talep zaten sonuçlandırılmış."),
            Map.entry("GS009", "Değerlendirme yazmak için oyunu en az 1 saat oynamış olmalısınız."),
            Map.entry("GS010", "Bu işlem için yetkiniz yok."),
            Map.entry("GS011", "Kullanıcı adı veya parola hatalı."),
            Map.entry("GS012", "Yükleme tutarı 0'dan büyük ve en fazla 5.000 TL olmalı."),
            Map.entry("GS013", "Bu ürün için zaten bekleyen bir iade talebiniz var."),
            Map.entry("GS014", "Sipariş zaman aşımına uğradı; lütfen sepeti tekrar onaylayın."),
            Map.entry("GS015", "Oturum zamanı geçersiz; gelecek tarihli veya oyunu edinmeden önceki bir oturum kaydedilemez."),
            Map.entry("GS016", "Bu kullanıcı adı, e-posta, şirket adı veya vergi numarası zaten kullanılıyor."),
            Map.entry("GS017", "Yayıncı bilgileri geçersiz; alanları kontrol edin."),
            Map.entry("GS018", "Mevcut parolanız hatalı."),
            Map.entry("GS019", "Yeni parola en az 8 karakter olmalı ve mevcut paroladan farklı olmalı."),
            // Kısıt ihlalleri: kural ekranda da denetlenir, buraya nadiren düşer
            Map.entry("23P01", "Bu ürünün bu tarihlerle çakışan bir indirimi zaten var."),
            Map.entry("23505", "Bu kayıt zaten var (ör. aynı adla bir ürün, başarım ya da arkadaşlık isteği)."),
            Map.entry("42501", "Bu işlem için yetkiniz yok."));

    private DbErrors() {
    }

    /** Kullanıcıya gösterilecek mesaj. Beklenmeyen hatalar ayrıntısıyla log'a yazılır. */
    public static String message(Throwable error) {
        SQLException sql = findSqlException(error);
        if (sql != null) {
            String state = sql.getSQLState() == null ? "" : sql.getSQLState();
            String known = MESSAGES.get(state);
            if (known != null) {
                LOG.log(Level.FINE, "İş kuralı hatası " + state + ": " + sql.getMessage());
                return known;
            }
            LOG.log(Level.WARNING, "Veritabanı hatası " + state, sql);
            if (state.startsWith("08")) {
                return "Veritabanına bağlanılamadı. Sunucunun çalıştığını ve db.properties ayarlarını kontrol edin.";
            }
            if (state.startsWith("28")) {
                return "Veritabanı giriş bilgileri hatalı. db.properties dosyasını kontrol edin.";
            }
            if (state.startsWith("23")) {
                return "Kaydedilemedi: girilen bilgiler kurallara uymuyor.";
            }
            return "Beklenmeyen bir veritabanı hatası oluştu.";
        }
        if (error instanceof IllegalStateException) {
            // Yapılandırma hataları (ör. db.properties eksik): mesajı zaten kullanıcıya yönelik
            return error.getMessage();
        }
        LOG.log(Level.SEVERE, "Beklenmeyen hata", error);
        return "Beklenmeyen bir hata oluştu.";
    }

    private static SQLException findSqlException(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                return sql;
            }
        }
        return null;
    }
}
