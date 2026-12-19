package ru.guessnumber.web;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface ParticipationRepository extends JpaRepository<MatchParticipation,Long> {
    List<MatchParticipation> findTop30ByUsernameOrderByIdDesc(String username);
}
