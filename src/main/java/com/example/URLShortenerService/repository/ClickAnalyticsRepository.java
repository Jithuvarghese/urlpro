package com.example.URLShortenerService.repository;

import com.example.URLShortenerService.entity.ClickAnalytics;
import com.example.URLShortenerService.entity.ShortUrl;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface ClickAnalyticsRepository extends JpaRepository<ClickAnalytics, Long> {

    List<ClickAnalytics> findByShortUrlOrderByClickedAtDesc(ShortUrl shortUrl);

    @Query("SELECT COUNT(c) FROM ClickAnalytics c WHERE c.shortUrl = :shortUrl")
    Long countByShortUrl(@Param("shortUrl") ShortUrl shortUrl);

    @Query("SELECT COUNT(c) FROM ClickAnalytics c WHERE c.shortUrl = :shortUrl AND c.clickedAt >= :since")
    Long countByShortUrlAndClickedAtAfter(@Param("shortUrl") ShortUrl shortUrl, @Param("since") LocalDateTime since);

    @Query("SELECT DATE(c.clickedAt) as date, COUNT(c) as count FROM ClickAnalytics c WHERE c.shortUrl = :shortUrl AND c.clickedAt >= :since GROUP BY DATE(c.clickedAt) ORDER BY date")
    List<Object[]> findClicksByDateForShortUrl(@Param("shortUrl") ShortUrl shortUrl, @Param("since") LocalDateTime since);

    @Query("SELECT c.country, COUNT(c) as count FROM ClickAnalytics c WHERE c.shortUrl = :shortUrl AND c.country IS NOT NULL GROUP BY c.country ORDER BY count DESC")
    List<Object[]> findClicksByCountryForShortUrl(@Param("shortUrl") ShortUrl shortUrl);

    void deleteByShortUrl(ShortUrl shortUrl);
}
