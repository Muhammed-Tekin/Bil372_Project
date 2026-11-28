package tr.edu.etu.bil372.store.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import tr.edu.etu.bil372.store.model.WalletTx;

/**
 * Cüzdan sorguları (docs/14, "repository"): sepetin ve cüzdan ekranının gösterdiği bakiye,
 * bakiye yükleme (deposit) ve hareket listesi (FR-05).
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

    /**
     * Bakiye yükler; yeni bakiyeyi döndürür. Tutar ve bakiye güncellemesi deposit()
     * fonksiyonundadır (tek çağrı, kendi içinde atomik); geçersiz tutarda GS012 gelir.
     */
    public BigDecimal deposit(Connection connection, BigDecimal amount) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT deposit(?)")) {
            ps.setBigDecimal(1, amount);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBigDecimal(1);
            }
        }
    }

    /**
     * Oturumdaki oyuncunun bütün cüzdan hareketleri, yeniden eskiye. RLS yalnızca kendi
     * satırlarını gösterir; kullanıcı koşulu yine de açıkça yazılır ve
     * ix_wallet_tx_player_created indeksine iner (en kalabalık oyuncuda ~300 satır).
     */
    public List<WalletTx> history(Connection connection) throws SQLException {
        List<WalletTx> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT tx_id, created_at, tx_type, amount, order_id
                  FROM wallet_transactions
                 WHERE player_id = app_user_id()
                 ORDER BY created_at DESC, tx_id DESC
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Timestamp created = rs.getTimestamp("created_at");
                list.add(new WalletTx(rs.getLong("tx_id"), created.toLocalDateTime(), rs.getString("tx_type"),
                        rs.getBigDecimal("amount"), (Integer) rs.getObject("order_id")));
            }
        }
        return list;
    }
}
