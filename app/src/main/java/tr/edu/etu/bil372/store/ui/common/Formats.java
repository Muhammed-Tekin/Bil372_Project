package tr.edu.etu.bil372.store.ui.common;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Ekranda gösterilen para, tarih ve oran biçimleri (docs/14, "Kurallar"). */
public final class Formats {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy", TR);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", TR);

    private Formats() {
    }

    /** 1234.5 → "1.234,50 TL" */
    public static String money(BigDecimal value) {
        if (value == null) {
            return "";
        }
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(TR));
        return format.format(value) + " TL";
    }

    public static String date(LocalDate value) {
        return value == null ? "" : DATE.format(value);
    }

    public static String dateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME.format(value);
    }

    /** 0,856 → "%86" (tavsiye oranı gibi 0–1 arası değerler için) */
    public static String ratioPercent(BigDecimal ratio) {
        return ratio == null ? "" : "%" + ratio.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP);
    }

    /** 12,50 → "%12,5" (zaten yüzde olan değerler için) */
    public static String percent(BigDecimal pct) {
        if (pct == null) {
            return "—";
        }
        DecimalFormat format = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(TR));
        return "%" + format.format(pct);
    }

    /** 0 → "0 dk", 45 → "45 dk", 305 → "5 sa 5 dk" (oynama süresi) */
    public static String minutes(long minutes) {
        if (minutes < 60) {
            return minutes + " dk";
        }
        long rest = minutes % 60;
        return minutes / 60 + " sa" + (rest == 0 ? "" : " " + rest + " dk");
    }

    /** Geçen süre saat:dakika:saniye, ör. "0:05:12" (çalışan oyunun sayacı) */
    public static String clock(java.time.Duration d) {
        long s = Math.max(0, d.toSeconds());
        return String.format("%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60);
    }

    /** 12345 → "12.345" */
    public static String count(Long value) {
        if (value == null) {
            return "";
        }
        return new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(TR)).format(value);
    }

    /** 2026-11-01 → "Kasım 2026" */
    public static String month(LocalDate value) {
        return value == null ? "" : DateTimeFormatter.ofPattern("LLLL yyyy", TR).format(value);
    }
}
