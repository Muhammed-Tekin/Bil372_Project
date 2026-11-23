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
}
