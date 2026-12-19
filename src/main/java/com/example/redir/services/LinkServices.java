package com.example.redir.services;

import com.example.redir.dtos.NewLinkReqDto;
import com.example.redir.dtos.NewLinkResDto;
import com.example.redir.models.Url;
import com.example.redir.models.User;
import com.example.redir.repositories.UrlsRepository;
import com.example.redir.repositories.UserRepository;
import io.jsonwebtoken.JwtException;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URI;
import java.time.Duration;
import java.util.List;

@Service
public class LinkServices {
    private final ShortCodeGeneratorService codeGenerator;
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final UrlsRepository urlsRepository;
    private final CacheService cacheService;
    private final Duration cacheTtl;

    public LinkServices(
            ShortCodeGeneratorService codeGenerator,
            JwtService jwtService,
            UserRepository userRepository,
            UrlsRepository urlsRepository,
            CacheService cacheService,
            @Value("${app.cache.ttl-seconds}") long cacheTtlSeconds) {
        if (cacheTtlSeconds <= 0) {
            throw new IllegalArgumentException("Cache TTL must be greater than zero");
        }
        this.codeGenerator = codeGenerator;
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.urlsRepository = urlsRepository;
        this.cacheService = cacheService;
        this.cacheTtl = Duration.ofSeconds(cacheTtlSeconds);
    }

    public User getUserFromRequest(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing bearer token");
        }

        String token = authorization.substring(7).trim();
        if (token.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing bearer token");
        }

        String email;
        try {
            email = jwtService.getSubject(token);
        } catch (JwtException | IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid bearer token", exception);
        }

        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid bearer token");
        }

        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "User associated with bearer token was not found"));
    }

    public NewLinkResDto createNewShortLink(HttpServletRequest request, NewLinkReqDto newLinkReq) {
        User user = getUserFromRequest(request);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found");
        }
        Url newUrl = new Url();
        newUrl.setLongUrl(newLinkReq.getLongUrl());
        newUrl.setShortUrl(codeGenerator.generateRandomCode());
        newUrl.setCreator(user);
        urlsRepository.save(newUrl);

        NewLinkResDto newLinkRes = new NewLinkResDto();
        newLinkRes.setShortUrl(newUrl.getShortUrl());
        newLinkRes.setLongUrl(newUrl.getLongUrl());

        return newLinkRes;
    }

    public List<NewLinkResDto> getUserShortLinks(HttpServletRequest request) {
        User user = getUserFromRequest(request);
        return urlsRepository.findAllByCreator(user).stream()
                .map(url -> {
                    NewLinkResDto link = new NewLinkResDto();
                    link.setShortUrl(url.getShortUrl());
                    link.setLongUrl(url.getLongUrl());
                    return link;
                })
                .toList();
    }

    public URI getLongUrl(String shortCode) {
        String cachedLongUrl = cacheService.get(shortCode);
        if (cachedLongUrl != null) {
            return URI.create(cachedLongUrl);
        }

        Url url = urlsRepository.findByShortUrl(shortCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "URL not found"));
        cacheService.set(shortCode, url.getLongUrl(), cacheTtl);
        return URI.create(url.getLongUrl());
    }
}
