package com.example.URLShortenerService.service;

import com.example.URLShortenerService.entity.ShortUrl;
import com.example.URLShortenerService.repository.ShortUrlRepository;
import com.example.URLShortenerService.util.ShortCodeGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@Transactional
@Slf4j
public class UrlShortenerService {

    private final ShortUrlRepository shortUrlRepository;
    private final ShortCodeGenerator shortCodeGenerator;
    private final int defaultExpirationHours;
    private static final int MAX_COLLISION_RETRIES = 10;

    public UrlShortenerService(ShortUrlRepository shortUrlRepository, 
                              ShortCodeGenerator shortCodeGenerator,
                              @Value("${app.default-expiration-hours:24}") int defaultExpirationHours) {
        this.shortUrlRepository = shortUrlRepository;
        this.shortCodeGenerator = shortCodeGenerator;
        this.defaultExpirationHours = defaultExpirationHours;
    }

    /**
     * Creates a short URL for the given original URL.
     * If the URL already exists, returns the existing ShortUrl.
     * Otherwise, generates a unique short code and saves it to the database.
     * 
     * @param originalUrl The original URL to shorten
     * @param customAlias Optional custom alias for the short code
     * @param expirationHours Optional expiration time in hours
     * @return The ShortUrl entity (existing or newly created)
     */
    @CacheEvict(value = "shortUrls", allEntries = true)
    public ShortUrl createShortUrl(String originalUrl, String customAlias, Integer expirationHours) {
        // Check if URL already exists (and is not expired)
        Optional<ShortUrl> existingUrl = shortUrlRepository.findByOriginalUrl(originalUrl);
        if (existingUrl.isPresent() && !existingUrl.get().isExpired()) {
            return existingUrl.get();
        }

        // Generate or use custom short code
        String shortCode;
        if (customAlias != null && !customAlias.trim().isEmpty()) {
            // Validate custom alias is available
            if (shortUrlRepository.findByCustomAlias(customAlias).isPresent() || 
                shortUrlRepository.findByShortCode(customAlias).isPresent()) {
                throw new IllegalArgumentException("Custom alias already exists");
            }
            shortCode = customAlias.trim();
        } else {
            shortCode = generateUniqueShortCode();
        }

        // Calculate expiration date
        LocalDateTime expiresAt = null;
        int effectiveExpirationHours = (expirationHours != null && expirationHours > 0)
            ? expirationHours
            : defaultExpirationHours;
        expiresAt = LocalDateTime.now().plusHours(effectiveExpirationHours);

        // Create and save new ShortUrl
        ShortUrl shortUrl = new ShortUrl();
        shortUrl.setOriginalUrl(originalUrl);
        shortUrl.setShortCode(shortCode);
        shortUrl.setCustomAlias(customAlias);
        shortUrl.setExpiresAt(expiresAt);
        shortUrl.setIsActive(true);

        ShortUrl saved = shortUrlRepository.save(shortUrl);
        log.info("Created short URL: {} -> {}", shortCode, originalUrl);
        return saved;
    }

    /**
     * Overloaded method for backward compatibility
     */
    public ShortUrl createShortUrl(String originalUrl) {
        return createShortUrl(originalUrl, null, defaultExpirationHours);
    }

    /**
     * Generates a unique short code by handling potential collisions.
     * 
     * @return A unique short code that doesn't exist in the database
     */
    private String generateUniqueShortCode() {
        int attempts = 0;
        String shortCode;

        do {
            shortCode = shortCodeGenerator.generate();
            attempts++;

            if (attempts > MAX_COLLISION_RETRIES) {
                throw new RuntimeException("Failed to generate unique short code after " + 
                    MAX_COLLISION_RETRIES + " attempts");
            }
        } while (shortUrlRepository.findByShortCode(shortCode).isPresent());

        return shortCode;
    }

    /**
     * Retrieves the original URL for a given short code with caching.
     * 
     * @param shortCode The short code to lookup
     * @return Optional containing the original URL if found and not expired, empty otherwise
     */
    @Transactional(readOnly = true)
    @Cacheable(value = "shortUrls", key = "#shortCode")
    public String getOriginalUrl(String shortCode) {
        Optional<ShortUrl> shortUrlOpt = shortUrlRepository.findByShortCode(shortCode);
        
        if (shortUrlOpt.isEmpty()) {
            log.debug("Short code not found: {}", shortCode);
            return null;
        }
        
        ShortUrl shortUrl = shortUrlOpt.get();
        
        // Check if URL is expired or inactive
        if (!shortUrl.getIsActive() || shortUrl.isExpired()) {
            log.debug("Short URL is inactive or expired: {}", shortCode);
            return null;
        }
        
        return shortUrl.getOriginalUrl();
    }

    /**
     * Gets the ShortUrl entity for analytics and management purposes.
     */
    @Transactional(readOnly = true)
    public Optional<ShortUrl> getShortUrl(String shortCode) {
        return shortUrlRepository.findByShortCode(shortCode);
    }

    /**
     * Increments click count for a short URL.
     */
    @Transactional
    @CacheEvict(value = "shortUrls", key = "#shortCode")
    public void incrementClickCount(String shortCode) {
        Optional<ShortUrl> shortUrlOpt = shortUrlRepository.findByShortCode(shortCode);
        if (shortUrlOpt.isPresent()) {
            ShortUrl shortUrl = shortUrlOpt.get();
            shortUrl.incrementClickCount();
            shortUrlRepository.save(shortUrl);
        }
    }

    /**
     * Gets all short URLs for dashboard display.
     */
    @Transactional(readOnly = true)
    public List<ShortUrl> getAllShortUrls() {
        return shortUrlRepository.findAllByOrderByCreatedAtDesc();
    }

    /**
     * Gets all active (non-expired) URLs.
     */
    @Transactional(readOnly = true)
    public List<ShortUrl> getActiveUrls() {
        return shortUrlRepository.findActiveUrls(LocalDateTime.now());
    }

    /**
     * Gets all expired URLs.
     */
    @Transactional(readOnly = true)
    public List<ShortUrl> getExpiredUrls() {
        return shortUrlRepository.findExpiredUrls(LocalDateTime.now());
    }

    /**
     * Deletes a short URL.
     */
    @Transactional
    @CacheEvict(value = "shortUrls", key = "#shortCode")
    public boolean deleteShortUrl(String shortCode) {
        Optional<ShortUrl> shortUrlOpt = shortUrlRepository.findByShortCode(shortCode);
        if (shortUrlOpt.isPresent()) {
            shortUrlRepository.delete(shortUrlOpt.get());
            log.info("Deleted short URL: {}", shortCode);
            return true;
        }
        return false;
    }

    /**
     * Toggles active status of a short URL.
     */
    @Transactional
    @CacheEvict(value = "shortUrls", key = "#shortCode")
    public boolean toggleActiveStatus(String shortCode) {
        Optional<ShortUrl> shortUrlOpt = shortUrlRepository.findByShortCode(shortCode);
        if (shortUrlOpt.isPresent()) {
            ShortUrl shortUrl = shortUrlOpt.get();
            shortUrl.setIsActive(!shortUrl.getIsActive());
            shortUrlRepository.save(shortUrl);
            log.info("Toggled active status for short URL: {} to {}", shortCode, shortUrl.getIsActive());
            return true;
        }
        return false;
    }

    /**
     * Gets statistics about URL creation.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getStatistics() {
        Map<String, Object> stats = new HashMap<>();
        
        stats.put("totalUrls", shortUrlRepository.count());
        stats.put("activeUrls", shortUrlRepository.findActiveUrls(LocalDateTime.now()).size());
        stats.put("expiredUrls", shortUrlRepository.findExpiredUrls(LocalDateTime.now()).size());
        
        // URLs created in the last 7 days
        LocalDateTime weekAgo = LocalDateTime.now().minusDays(7);
        stats.put("recentUrls", shortUrlRepository.countByCreatedAtAfter(weekAgo));
        
        return stats;
    }
}

