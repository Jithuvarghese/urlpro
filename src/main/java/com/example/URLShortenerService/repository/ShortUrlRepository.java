package com.example.URLShortenerService.repository;

import com.example.URLShortenerService.entity.ShortUrl;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ShortUrlRepository extends JpaRepository<ShortUrl, Long> {
    
    Optional<ShortUrl> findByShortCode(String shortCode);
    
    Optional<ShortUrl> findByOriginalUrl(String originalUrl);
    
    Optional<ShortUrl> findByCustomAlias(String customAlias);
    
    List<ShortUrl> findAllByOrderByCreatedAtDesc();
    
    @Query("SELECT s FROM ShortUrl s WHERE s.expiresAt IS NULL OR s.expiresAt > :now")
    List<ShortUrl> findActiveUrls(@Param("now") LocalDateTime now);
    
    @Query("SELECT s FROM ShortUrl s WHERE s.expiresAt IS NOT NULL AND s.expiresAt <= :now")
    List<ShortUrl> findExpiredUrls(@Param("now") LocalDateTime now);
    
    @Query("SELECT COUNT(s) FROM ShortUrl s WHERE s.createdAt >= :since")
    Long countByCreatedAtAfter(@Param("since") LocalDateTime since);
}

