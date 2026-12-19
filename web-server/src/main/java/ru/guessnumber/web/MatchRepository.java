package ru.guessnumber.web;
import org.springframework.data.jpa.repository.JpaRepository;
public interface MatchRepository extends JpaRepository<PlayedMatch,String> {}
