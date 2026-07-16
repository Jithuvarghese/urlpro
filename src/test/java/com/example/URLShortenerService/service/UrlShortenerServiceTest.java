package com.example.URLShortenerService.service;

import com.example.URLShortenerService.entity.ShortUrl;
import com.example.URLShortenerService.repository.ShortUrlRepository;
import com.example.URLShortenerService.util.ShortCodeGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UrlShortenerServiceTest {

    @Mock
    private ShortUrlRepository shortUrlRepository;

    @Mock
    private ShortCodeGenerator shortCodeGenerator;

    @InjectMocks
    private UrlShortenerService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "defaultExpirationHours", 24);
    }

    // --- createShortUrl: returns existing non-expired URL ---

    @Test
    void createShortUrl_returnsExistingActiveUrl() {
        ShortUrl existing = activeUrl("abc123", "https://example.com");
        when(shortUrlRepository.findByOriginalUrl("https://example.com"))
                .thenReturn(Optional.of(existing));

        ShortUrl result = service.createShortUrl("https://example.com", null, null);

        assertThat(result).isSameAs(existing);
        verify(shortUrlRepository, never()).save(any());
    }

    @Test
    void createShortUrl_createsNewUrlWhenExistingIsExpired() {
        ShortUrl expired = expiredUrl("old123", "https://example.com");
        when(shortUrlRepository.findByOriginalUrl("https://example.com"))
                .thenReturn(Optional.of(expired));
        when(shortCodeGenerator.generate()).thenReturn("new456");
        when(shortUrlRepository.findByShortCode("new456")).thenReturn(Optional.empty());
        when(shortUrlRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ShortUrl result = service.createShortUrl("https://example.com", null, null);

        assertThat(result.getShortCode()).isEqualTo("new456");
        verify(shortUrlRepository).save(any());
    }

    // --- generateUniqueShortCode: collision retry ---

    @Test
    void createShortUrl_retriesOnCollision() {
        when(shortUrlRepository.findByOriginalUrl(anyString())).thenReturn(Optional.empty());
        // First two codes collide; third is free.
        when(shortCodeGenerator.generate()).thenReturn("aaaaaa", "bbbbbb", "cccccc");
        when(shortUrlRepository.findByShortCode("aaaaaa")).thenReturn(Optional.of(activeUrl("aaaaaa", "other")));
        when(shortUrlRepository.findByShortCode("bbbbbb")).thenReturn(Optional.of(activeUrl("bbbbbb", "other2")));
        when(shortUrlRepository.findByShortCode("cccccc")).thenReturn(Optional.empty());
        when(shortUrlRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ShortUrl result = service.createShortUrl("https://example.com", null, null);

        assertThat(result.getShortCode()).isEqualTo("cccccc");
        verify(shortCodeGenerator, times(3)).generate();
    }

    @Test
    void createShortUrl_throwsAfterMaxCollisionRetries() {
        when(shortUrlRepository.findByOriginalUrl(anyString())).thenReturn(Optional.empty());
        when(shortCodeGenerator.generate()).thenReturn("zzzzzz");
        when(shortUrlRepository.findByShortCode("zzzzzz"))
                .thenReturn(Optional.of(activeUrl("zzzzzz", "other")));

        assertThatThrownBy(() -> service.createShortUrl("https://example.com", null, null))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Failed to generate unique short code");
    }

    // --- createShortUrl: custom alias ---

    @Test
    void createShortUrl_usesCustomAlias() {
        when(shortUrlRepository.findByOriginalUrl(anyString())).thenReturn(Optional.empty());
        when(shortUrlRepository.findByCustomAlias("myalias")).thenReturn(Optional.empty());
        when(shortUrlRepository.findByShortCode("myalias")).thenReturn(Optional.empty());
        when(shortUrlRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ShortUrl result = service.createShortUrl("https://example.com", "myalias", null);

        assertThat(result.getShortCode()).isEqualTo("myalias");
        verify(shortCodeGenerator, never()).generate();
    }

    @Test
    void createShortUrl_throwsWhenCustomAliasAlreadyExists() {
        when(shortUrlRepository.findByOriginalUrl(anyString())).thenReturn(Optional.empty());
        when(shortUrlRepository.findByCustomAlias("taken"))
                .thenReturn(Optional.of(activeUrl("taken", "other")));

        assertThatThrownBy(() -> service.createShortUrl("https://example.com", "taken", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Custom alias already exists");
    }

    // --- getOriginalUrl ---

    @Test
    void getOriginalUrl_returnsUrlForActiveNonExpiredCode() {
        ShortUrl shortUrl = activeUrl("abc123", "https://example.com");
        when(shortUrlRepository.findByShortCode("abc123")).thenReturn(Optional.of(shortUrl));

        String result = service.getOriginalUrl("abc123");

        assertThat(result).isEqualTo("https://example.com");
    }

    @Test
    void getOriginalUrl_returnsNullForExpiredCode() {
        ShortUrl expired = expiredUrl("abc123", "https://example.com");
        when(shortUrlRepository.findByShortCode("abc123")).thenReturn(Optional.of(expired));

        String result = service.getOriginalUrl("abc123");

        assertThat(result).isNull();
    }

    @Test
    void getOriginalUrl_returnsNullForInactiveCode() {
        ShortUrl inactive = activeUrl("abc123", "https://example.com");
        inactive.setIsActive(false);
        when(shortUrlRepository.findByShortCode("abc123")).thenReturn(Optional.of(inactive));

        String result = service.getOriginalUrl("abc123");

        assertThat(result).isNull();
    }

    @Test
    void getOriginalUrl_returnsNullForUnknownCode() {
        when(shortUrlRepository.findByShortCode("nope")).thenReturn(Optional.empty());

        String result = service.getOriginalUrl("nope");

        assertThat(result).isNull();
    }

    // --- helpers ---

    private ShortUrl activeUrl(String code, String originalUrl) {
        ShortUrl url = new ShortUrl();
        url.setShortCode(code);
        url.setOriginalUrl(originalUrl);
        url.setIsActive(true);
        url.setExpiresAt(LocalDateTime.now().plusHours(24));
        url.setClickCount(0L);
        return url;
    }

    private ShortUrl expiredUrl(String code, String originalUrl) {
        ShortUrl url = activeUrl(code, originalUrl);
        url.setExpiresAt(LocalDateTime.now().minusHours(1));
        return url;
    }
}
