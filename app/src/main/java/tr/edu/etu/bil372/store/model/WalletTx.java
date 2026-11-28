package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Cüzdan hareketi (wallet_transactions satırı, FR-05). Yükleme ve iade pozitif, harcama
 * negatif tutardır; satın alma ve iade bir siparişe bağlıdır.
 */
public record WalletTx(long txId, LocalDateTime createdAt, String txType, BigDecimal amount, Integer orderId) {

    public String typeLabel() {
        return switch (txType) {
            case "DEPOSIT" -> "Yükleme";
            case "PURCHASE" -> "Satın alma";
            case "REFUND" -> "İade";
            default -> txType;
        };
    }

    public boolean isIncoming() {
        return amount.signum() > 0;
    }
}
