package tr.edu.etu.bil372.store.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Kullanıcının yazdığı TL tutarını okur (cüzdan yüklemesi, ürün fiyatı). Türkçe ve İngilizce
 * yazım kabul edilir: "100", "49,90", "100.50", "1.250", "1.250,75", "5000 TL". Sonuç 2
 * ondalık hanelidir; aralık kontrolü çağıranındır.
 */
public final class Amounts {

    private Amounts() {
    }

    /**
     * @param emptyMessage metin boşsa gösterilecek mesaj
     * @throws IllegalArgumentException sayı değilse ya da kuruşu 2 haneden fazlaysa (mesajı ekranda gösterilir)
     */
    public static BigDecimal parse(String text, String emptyMessage) {
        String s = text == null ? "" : text.trim().replace(" ", "").replace("TL", "").replace("tl", "");
        if (s.isEmpty()) {
            throw new IllegalArgumentException(emptyMessage);
        }
        if (s.contains(",")) {
            // Türkçe yazım: nokta binlik ayırıcı, virgül kuruş ayırıcı
            s = s.replace(".", "").replace(',', '.');
        } else if (s.indexOf('.') != s.lastIndexOf('.') || s.matches("\\d{1,3}\\.\\d{3}")) {
            // "1.250" ya da "1.250.000": Türkçe binlik ayırıcı ("1.250" 1,25 TL değil)
            s = s.replace(".", "");
        }
        BigDecimal amount;
        try {
            amount = new BigDecimal(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Tutar sayı olmalı, ör. 100 veya 49,90.");
        }
        if (amount.scale() > 2 && amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Tutarda en fazla 2 kuruş hanesi olabilir.");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
}
