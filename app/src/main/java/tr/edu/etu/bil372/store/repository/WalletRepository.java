package tr.edu.etu.bil372.store.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Cüzdan sorguları (docs/14, "repository"). Şimdilik sepetin gösterdiği bakiye var;
 * cüzdan ekranı (FR-05: yükleme ve hareketler) bu sınıfa eklenir.
 */
public class WalletRepository {

    /**
     * Oturumdaki oyuncunun bakiyesi. Oyuncu players tablosunu doğrudan okuyamaz; bakiye
     * v_player_profile'dan gelir ve kullanıcı koşulu açıkça yazılır (docs/14, "Kurallar").
     */
    public BigDecimal balance(Connection connection) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT wallet_balance FROM v_player_profile WHERE player_id = app_user_id()");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
        }
    }
}
