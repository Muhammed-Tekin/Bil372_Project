package tr.edu.etu.bil372.store.repository;

import tr.edu.etu.bil372.store.db.Role;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Kimlik doğrulama: store.authenticate() fonksiyonunu çağırır. */
public class AuthRepository {

    /** Doğrulanmış kullanıcının kimliği ve rolü. */
    public record AuthResult(int userId, Role role) {
    }

    /**
     * Kullanıcı adı ve parolayı doğrular. Hatalıysa veritabanı GS011 hatası verir;
     * bu metot hatayı olduğu gibi iletir.
     */
    public AuthResult authenticate(Connection connection, String username, String password) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT user_id, user_type FROM authenticate(?, ?)")) {
            ps.setString(1, username);
            ps.setString(2, password);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("authenticate() satır döndürmedi", "GS011");
                }
                return new AuthResult(rs.getInt("user_id"), Role.fromUserType(rs.getString("user_type")));
            }
        }
    }
}
