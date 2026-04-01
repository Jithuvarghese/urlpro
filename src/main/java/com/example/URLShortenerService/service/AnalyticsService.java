package com.example.URLShortenerService.service;

import com.example.URLShortenerService.entity.ClickAnalytics;
import com.example.URLShortenerService.entity.ShortUrl;
import com.example.URLShortenerService.repository.ClickAnalyticsRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
@Slf4j
public class AnalyticsService {

    private final ClickAnalyticsRepository clickAnalyticsRepository;

    public AnalyticsService(ClickAnalyticsRepository clickAnalyticsRepository) {
        this.clickAnalyticsRepository = clickAnalyticsRepository;
    }

    /**
     * Records a click event for analytics tracking.
     */
    public void recordClick(ShortUrl shortUrl, HttpServletRequest request) {
        try {
            ClickAnalytics analytics = new ClickAnalytics();
            analytics.setShortUrl(shortUrl);
            analytics.setIpAddress(getClientIpAddress(request));
            analytics.setUserAgent(request.getHeader("User-Agent"));
            analytics.setReferer(request.getHeader("Referer"));
            
            // For now, we'll set country/city as null. 
            // In a production environment, you'd use a geolocation service
            analytics.setCountry(null);
            analytics.setCity(null);
            
            clickAnalyticsRepository.save(analytics);
            
            log.debug("Recorded click for short URL: {}", shortUrl.getShortCode());
        } catch (Exception e) {
            log.error("Failed to record click analytics for short URL: {}", shortUrl.getShortCode(), e);
        }
    }

    /**
     * Gets analytics data for a specific short URL.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getAnalytics(ShortUrl shortUrl) {
        Map<String, Object> analytics = new HashMap<>();
        
        Long totalClicks = clickAnalyticsRepository.countByShortUrl(shortUrl);
        analytics.put("totalClicks", totalClicks);
        
        // Clicks in the last 7 days
        LocalDateTime weekAgo = LocalDateTime.now().minusDays(7);
        Long recentClicks = clickAnalyticsRepository.countByShortUrlAndClickedAtAfter(shortUrl, weekAgo);
        analytics.put("recentClicks", recentClicks);
        
        // Daily clicks for the last 30 days
        LocalDateTime monthAgo = LocalDateTime.now().minusDays(30);
        List<Object[]> dailyClicks = clickAnalyticsRepository.findClicksByDateForShortUrl(shortUrl, monthAgo);
        analytics.put("dailyClicks", dailyClicks);
        
        // Country breakdown
        List<Object[]> countryClicks = clickAnalyticsRepository.findClicksByCountryForShortUrl(shortUrl);
        analytics.put("countryClicks", countryClicks);
        
        // Recent click events (last 50)
        List<ClickAnalytics> recentClickEvents = clickAnalyticsRepository
                .findByShortUrlOrderByClickedAtDesc(shortUrl)
                .stream()
                .limit(50)
                .toList();
        analytics.put("recentClickEvents", recentClickEvents);
        
        return analytics;
    }

    /**
     * Gets the client's IP address from the request.
     */
    private String getClientIpAddress(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isEmpty()) {
            return xForwardedFor.split(",")[0].trim();
        }
        
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isEmpty()) {
            return xRealIp;
        }
        
        return request.getRemoteAddr();
    }

    /**
     * Gets global analytics for the dashboard.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getGlobalAnalytics() {
        Map<String, Object> analytics = new HashMap<>();
        
        // Total clicks across all URLs
        Long totalClicks = clickAnalyticsRepository.count();
        analytics.put("totalClicks", totalClicks);
        
        // Recent clicks (last 7 days)
        LocalDateTime weekAgo = LocalDateTime.now().minusDays(7);
        // Note: This would need a different query for global recent clicks
        analytics.put("recentClicks", 0L); // Placeholder
        
        return analytics;
    }
}
