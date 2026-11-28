package tr.edu.etu.bil372.store.service;

import tr.edu.etu.bil372.store.db.Database;
import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.repository.AuthRepository;
import tr.edu.etu.bil372.store.repository.AuthRepository.AuthResult;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Giriş ve çıkış (FR-01). Giriş iki adımlıdır (TK-06):
 * 1. app_auth ile bağlanıp authenticate() çağrılır, bağlantı kapatılır.
 * 2. Kullanıcının rolüne ait giriş rolüyle yeni bağlantı açılır ve oturum başlar.
 */
public class AuthService {

    private final AuthRepository authRepository = new AuthRepository();

    public Session login(String username, String password) throws SQLException {
        AuthResult result;
        try (Connection auth = Database.openAuth()) {
            result = authRepository.authenticate(auth, username, password);
        }
        Connection connection = Database.openFor(result.role(), result.userId());
        return Session.start(result.userId(), username, result.role(), connection);
    }

    public void logout() {
        Session.end();
    }

    /**
     * Oturumdaki kullanıcının parolasını değiştirir (Ayarlar, FR-21). Yeni parola ve tekrarı
     * burada karşılaştırılır; kurallar (en az 8 karakter, mevcuttan farklı) veritabanında da
     * denetlenir (GS019); mevcut parola yanlışsa GS018. Background'ın thread'inde çağrılmalıdır.
     */
    public void changePassword(String oldPassword, String newPassword, String repeat) throws SQLException {
        if (oldPassword == null || oldPassword.isEmpty()) {
            throw new IllegalArgumentException("Mevcut parolanızı yazın.");
        }
        if (newPassword == null || newPassword.length() < 8) {
            throw new IllegalArgumentException("Yeni parola en az 8 karakter olmalı.");
        }
        if (!newPassword.equals(repeat)) {
            throw new IllegalArgumentException("Yeni parola ile tekrarı aynı değil.");
        }
        if (newPassword.equals(oldPassword)) {
            throw new IllegalArgumentException("Yeni parola mevcut paroladan farklı olmalı.");
        }
        authRepository.changePassword(Session.current().connection(), oldPassword, newPassword);
    }
}
