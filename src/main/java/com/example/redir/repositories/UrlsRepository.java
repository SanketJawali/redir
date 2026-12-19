package com.example.redir.repositories;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.redir.models.Url;
import com.example.redir.models.User;

import java.util.List;
import java.util.Optional;

public interface UrlsRepository extends JpaRepository<Url, Long> {

    Optional<Url> findByShortUrl(String shortCode);

    List<Url> findAllByCreator(User creator);
}
