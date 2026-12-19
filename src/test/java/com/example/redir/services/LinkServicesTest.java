package com.example.redir.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import com.example.redir.dtos.NewLinkResDto;
import com.example.redir.models.User;
import com.example.redir.repositories.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import com.example.redir.models.Url;
import com.example.redir.repositories.UrlsRepository;

class LinkServicesTest {

    private final UrlsRepository urlsRepository = mock(UrlsRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final JwtService jwtService = mock(JwtService.class);
    private final CacheService cacheService = mock(CacheService.class);
    private final LinkServices linkServices = new LinkServices(
            mock(ShortCodeGeneratorService.class),
            jwtService,
            userRepository,
            urlsRepository,
            cacheService,
            60);

    @Test
    void returnsCachedUrlWithoutLookingItUpInDatabase() {
        when(cacheService.get("abc1234")).thenReturn("https://example.com");

        assertThat(linkServices.getLongUrl("abc1234")).isEqualTo(URI.create("https://example.com"));

        verifyNoInteractions(urlsRepository);
    }

    @Test
    void loadsAndCachesDatabaseUrlWithConfiguredTtl() {
        Url url = new Url();
        url.setLongUrl("https://example.com");
        when(urlsRepository.findByShortUrl("abc1234")).thenReturn(Optional.of(url));

        assertThat(linkServices.getLongUrl("abc1234")).isEqualTo(URI.create("https://example.com"));

        verify(cacheService).set("abc1234", "https://example.com", Duration.ofSeconds(60));
    }

    @Test
    void returnsOnlyLinksOwnedByAuthenticatedUser() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        User user = new User();
        Url url = new Url();
        url.setShortUrl("abc1234");
        url.setLongUrl("https://example.com");
        when(request.getHeader("Authorization")).thenReturn("Bearer token");
        when(jwtService.getSubject("token")).thenReturn("user@example.com");
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(urlsRepository.findAllByCreator(user)).thenReturn(List.of(url));

        List<NewLinkResDto> links = linkServices.getUserShortLinks(request);

        assertThat(links).hasSize(1);
        assertThat(links.getFirst().getShortUrl()).isEqualTo("abc1234");
        assertThat(links.getFirst().getLongUrl()).isEqualTo("https://example.com");
        verify(urlsRepository).findAllByCreator(user);
    }
}
