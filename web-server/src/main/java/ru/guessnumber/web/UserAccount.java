package ru.guessnumber.web;

import jakarta.persistence.*;

@Entity
@Table(name="accounts")
public class UserAccount {
    @Id public String username;
    @Column(nullable=false) public String passwordHash;
    public int rating;
    public int games;
    public int wins;

    protected UserAccount() {}
    public UserAccount(String username, String passwordHash) {
        this.username = username; this.passwordHash = passwordHash;
    }
}
