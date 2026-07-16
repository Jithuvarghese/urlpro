package com.example.URLShortenerService.service;

import com.example.URLShortenerService.entity.ShortUrl;
import com.example.URLShortenerService.repository.ClickAnalyticsRepository;
import com.example.URLShortenerService.repository.ShortUrlRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
public class ExpiredUrlCleanupService {

    private final ShortUrlRepository shortUrlRepository;
    private final ClickAnalyticsRepository clickAnalyticsRepository;

    public ExpiredUrlCleanupService(ShortUrlRepository shortUrlRepository,
                                    ClickAnalyticsRepository clickAnalyticsRepository) {
        this.shortUrlRepository = shortUrlRepository;
        this.clickAnalyticsRepository = clickAnalyticsRepository;
    }

    /**
     * Deletes expired short URLs and their associated analytics once per day at midnight.
     * Clears the full shortUrls cache so no stale entries linger after deletion.
     */
    @Scheduled(cron = "0 0 0 * * *")
    @Transactional
    @CacheEvict(value = "shortUrls", allEntries = true)
    public void deleteExpiredUrls() {
        List<ShortUrl> expired = shortUrlRepository.findExpiredUrls(LocalDateTime.now());
        if (expired.isEmpty()) {
            log.debug("Scheduled cleanup: no expired URLs found");
            return;
        }

        log.info("Scheduled cleanup: deleting {} expired URL(s)", expired.size());
        for (ShortUrl url : expired) {
            clickAnalyticsRepository.deleteByShortUrl(url);
            shortUrlRepository.delete(url);
        }
        log.info("Scheduled cleanup complete");
    }
}
