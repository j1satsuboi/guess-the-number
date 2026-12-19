package ru.guessnumber.web;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface UserRepository extends JpaRepository<UserAccount,String> {
    List<UserAccount> findTop50ByOrderByRatingDescWinsDescUsernameAsc();
}
