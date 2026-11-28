package tr.edu.etu.bil372.store.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.NewPublisher;
import tr.edu.etu.bil372.store.model.UserRow;
import tr.edu.etu.bil372.store.repository.AdminRepository;

/**
 * Kullanıcı yönetimi (FR-17): arama, hesabı pasife alma / tekrar açma, yayıncı hesabı açma.
 * Yayıncı hesabı users ve publishers'a birlikte yazılır; bu create_publisher() içinde
 * tek ifadedir (atomik). Bütün çağrılar Background'ın tek thread'inde çalışmalıdır (K-10).
 */
public class AdminService {

    private final AdminRepository admin = new AdminRepository();

    public List<UserRow> search(String text, String userType, boolean onlyInactive) throws SQLException {
        return admin.search(connection(), text, userType, onlyInactive);
    }

    /** Hesabı pasife alır ya da açar. Admin kendi hesabını pasife alamaz. */
    public void setActive(UserRow user, boolean active) throws SQLException {
        if (!active && user.userId() == Session.current().userId()) {
            throw new IllegalArgumentException("Kendi hesabınızı pasife alamazsınız.");
        }
        admin.setActive(connection(), user.userId(), active);
    }

    /** Yayıncı hesabı açar; user_id döndürür. */
    public int createPublisher(NewPublisher p) throws SQLException {
        validate(p);
        return admin.createPublisher(connection(), p);
    }

    /**
     * create_publisher ile aynı kurallar; kullanıcıya hangi alanın hatalı olduğunu söylemek
     * için burada da denetlenir (veritabanı yalnızca GS017 verir). Sıra formdaki alan
     * sırasıyla aynıdır; boş formda ilk hata en üstteki alan için çıkar.
     */
    public static void validate(NewPublisher p) {
        String company = p.companyName() == null ? "" : p.companyName().strip();
        if (company.length() < 2 || company.length() > 100) {
            throw new IllegalArgumentException("Şirket adı 2–100 karakter olmalı.");
        }
        if (p.taxNo() == null || !p.taxNo().matches("[0-9]{10}")) {
            throw new IllegalArgumentException("Vergi numarası 10 rakam olmalı.");
        }
        if (p.website() != null && p.website().strip().length() > 200) {
            throw new IllegalArgumentException("Web sitesi en fazla 200 karakter olabilir.");
        }
        if (p.username() == null || !p.username().matches("[A-Za-z0-9_.]{3,30}")) {
            throw new IllegalArgumentException("Kullanıcı adı 3–30 karakter olmalı; harf, rakam, _ ve . kullanılabilir.");
        }
        if (p.email() == null || !p.email().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || p.email().length() > 100) {
            throw new IllegalArgumentException("Geçerli bir e-posta adresi yazın.");
        }
        if (p.password() == null || p.password().length() < 8) {
            throw new IllegalArgumentException("Parola en az 8 karakter olmalı.");
        }
        if (p.country() == null || !p.country().matches("[A-Z]{2}")) {
            throw new IllegalArgumentException("Ülke iki büyük harfli kod olmalı (ör. TR).");
        }
        if (p.birthDate() == null || p.birthDate().isAfter(LocalDate.now().minusYears(18))) {
            throw new IllegalArgumentException("Yetkili kişinin doğum tarihi 18 yaşından büyük olmalı.");
        }
    }

    private static Connection connection() {
        return Session.current().connection();
    }
}
