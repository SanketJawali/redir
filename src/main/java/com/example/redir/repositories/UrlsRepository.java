package com.example.redir.repositories;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.redir.models.Url;

public interface UrlsRepository extends JpaRepository<Url, Long> {
    
}
