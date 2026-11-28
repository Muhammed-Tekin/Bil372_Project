package tr.edu.etu.bil372.store.model;

/**
 * Sepetteki bir satır: ürün ve onu alacak oyuncu (kendisi veya bir arkadaşı, FR-04).
 *
 * @param recipientId   alıcının kullanıcı kimliği
 * @param recipientName ekranda gösterilecek ad ("Kendim" veya arkadaşın kullanıcı adı)
 */
public record CartLine(CatalogItem item, int recipientId, String recipientName) {

    public CartLine withRecipient(int newRecipientId, String newRecipientName) {
        return new CartLine(item, newRecipientId, newRecipientName);
    }
}
