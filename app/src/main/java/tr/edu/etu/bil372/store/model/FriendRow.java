package tr.edu.etu.bil372.store.model;

import java.time.LocalDateTime;

/**
 * Arkadaşlar ekranındaki bir satır (FR-09): kabul edilmiş arkadaş, gelen istek ya da
 * gönderilen istek. username pasif hesaplarda null'dır (v_player_directory yalnızca aktif
 * oyuncuları gösterir).
 */
public record FriendRow(int playerId, String username, String country, Relation relation, LocalDateTime since) {

    public enum Relation {
        FRIEND("Arkadaş"), INCOMING("Gelen istek"), OUTGOING("Gönderilen istek"), NONE("");

        private final String label;

        Relation(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public String displayName() {
        return username == null ? "Pasif hesap #" + playerId : username;
    }
}
