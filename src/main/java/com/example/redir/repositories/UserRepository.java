package com.example.redir.repositories;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.redir.models.User;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    boolean existsByEmail(String email);

    Optional<User> findByEmail(String email);
}
