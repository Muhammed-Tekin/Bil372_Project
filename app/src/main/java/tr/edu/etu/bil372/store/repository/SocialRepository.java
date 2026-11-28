package tr.edu.etu.bil372.store.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import tr.edu.etu.bil372.store.model.Friend;

/**
 * Arkadaşlık, istek listesi ve değerlendirme sorguları (docs/14, "repository").
 * Şimdilik yalnızca sepetin hediye alıcısı seçimi için kabul edilmiş arkadaşlar var;
 * arkadaşlar ekranı (FR-09) ve diğer sosyal ekranlar bu sınıfa eklenir.
 */
public class SocialRepository {

    /**
     * Oturumdaki oyuncunun kabul edilmiş arkadaşları, kullanıcı adına göre sıralı.
     * friendships RLS'i oyuncuya yalnızca kendi arkadaşlıklarını gösterir; kullanıcı koşulu
     * yine de açıkça yazılır (docs/14, "Kurallar"). Adlar v_player_directory'den gelir.
     */
    public List<Friend> acceptedFriends(Connection connection) throws SQLException {
        List<Friend> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT d.player_id, d.username
                  FROM friendships f
                  JOIN v_player_directory d
                    ON d.player_id = CASE WHEN f.user_a = app_user_id() THEN f.user_b ELSE f.user_a END
                 WHERE f.status = 'ACCEPTED'
                   AND app_user_id() IN (f.user_a, f.user_b)
                 ORDER BY d.username
                """);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Friend(rs.getInt("player_id"), rs.getString("username")));
            }
        }
        return list;
    }
}
