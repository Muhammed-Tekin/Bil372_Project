package tr.edu.etu.bil372.store.model;

import java.time.LocalDate;

/** Admin'in açtığı yayıncı hesabı (create_publisher, FR-17). Parola yalnızca bu nesnede taşınır, log'a yazılmaz. */
public record NewPublisher(String username, String email, String password, String country, LocalDate birthDate,
                           String companyName, String taxNo, String website) {

    @Override
    public String toString() {
        return "NewPublisher[" + username + ", " + companyName + "]";
    }
}
