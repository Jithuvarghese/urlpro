package com.example.URLShortenerService.controller;

import com.example.URLShortenerService.entity.ShortUrl;
import com.example.URLShortenerService.model.ShortenUrlRequest;
import com.example.URLShortenerService.model.ShortenUrlResponse;
import com.example.URLShortenerService.service.AnalyticsService;
import com.example.URLShortenerService.service.QRCodeService;
import com.example.URLShortenerService.service.RateLimiterService;
import com.example.URLShortenerService.service.UrlShortenerService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Controller
@Slf4j
public class HomeController {

    private final UrlShortenerService urlShortenerService;
    private final QRCodeService qrCodeService;
    private final AnalyticsService analyticsService;
    private final RateLimiterService rateLimiterService;
    private final int defaultExpirationHours;
    private final String publicBaseUrl;

    public HomeController(UrlShortenerService urlShortenerService,
                          QRCodeService qrCodeService,
                          AnalyticsService analyticsService,
                          RateLimiterService rateLimiterService,
                          @Value("${app.default-expiration-hours:24}") int defaultExpirationHours,
                          @Value("${app.public-base-url:}") String publicBaseUrl) {
        this.urlShortenerService = urlShortenerService;
        this.qrCodeService = qrCodeService;
        this.analyticsService = analyticsService;
        this.rateLimiterService = rateLimiterService;
        this.defaultExpirationHours = defaultExpirationHours;
        this.publicBaseUrl = publicBaseUrl;
    }

    @GetMapping("/")
    public String showForm(Model model) {
        ShortenUrlRequest request = new ShortenUrlRequest();
        request.setExpirationHours(defaultExpirationHours);
        model.addAttribute("request", request);
        return "index";
    }

    @PostMapping("/shorten")
    public String shortenUrl(@Valid ShortenUrlRequest request,
                             BindingResult bindingResult,
                             Model model,
                             HttpServletRequest httpRequest) {
        if (bindingResult.hasErrors()) {
            return "index";
        }

        String clientIp = getClientIp(httpRequest);
        if (!rateLimiterService.tryConsume(clientIp)) {
            model.addAttribute("error", "Too many requests. Please wait a moment before shortening another URL.");
            ShortenUrlRequest resetRequest = new ShortenUrlRequest();
            resetRequest.setExpirationHours(defaultExpirationHours);
            model.addAttribute("request", resetRequest);
            return "index";
        }

        try {
            ShortUrl shortUrl = urlShortenerService.createShortUrl(
                request.getUrl(),
                request.getCustomAlias(),
                request.getExpirationHours()
            );

            String baseUrl = getBaseUrl(httpRequest);
            String shortUrlString = baseUrl + "/" + shortUrl.getShortCode();
            String qrCodeDataUrl = qrCodeService.generateQRCodeDataUrl(shortUrlString);

            ShortenUrlResponse response = new ShortenUrlResponse();
            response.setShortCode(shortUrl.getShortCode());
            response.setShortUrl(shortUrlString);
            response.setOriginalUrl(shortUrl.getOriginalUrl());
            response.setCreatedAt(shortUrl.getCreatedAt());
            response.setExpiresAt(shortUrl.getExpiresAt());
            response.setQrCodeDataUrl(qrCodeDataUrl);
            response.setClickCount(shortUrl.getClickCount());
            response.setCustomAlias(shortUrl.getCustomAlias());
            response.setIsActive(shortUrl.getIsActive());

            model.addAttribute("response", response);
            ShortenUrlRequest resetRequest = new ShortenUrlRequest();
            resetRequest.setExpirationHours(defaultExpirationHours);
            model.addAttribute("request", resetRequest);
            log.info("Successfully created short URL: {}", shortUrl.getShortCode());
            return "index";
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            return "index";
        } catch (Exception e) {
            log.error("Error creating short URL", e);
            model.addAttribute("error", "An error occurred while creating the short URL. Please try again.");
            return "index";
        }
    }

    @GetMapping("/{shortCode}")
    public String redirectToOriginalUrl(@PathVariable String shortCode, HttpServletRequest request) {
        String originalUrl = urlShortenerService.getOriginalUrl(shortCode);

        if (originalUrl == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Short code not found or expired");
        }

        Optional<ShortUrl> shortUrlOpt = urlShortenerService.getShortUrl(shortCode);
        if (shortUrlOpt.isPresent()) {
            ShortUrl shortUrl = shortUrlOpt.get();
            analyticsService.recordClick(shortUrl, request);
            urlShortenerService.incrementClickCount(shortCode);
        }

        log.info("Redirecting {} to {}", shortCode, originalUrl);
        return "redirect:" + originalUrl;
    }

    @GetMapping("/dashboard")
    public String showDashboard(Model model) {
        List<ShortUrl> allUrls = urlShortenerService.getAllShortUrls();
        Map<String, Object> statistics = urlShortenerService.getStatistics();

        model.addAttribute("urls", allUrls);
        model.addAttribute("statistics", statistics);
        return "dashboard";
    }

    @GetMapping("/analytics/{shortCode}")
    public String showAnalytics(@PathVariable String shortCode, Model model, HttpServletRequest request) {
        Optional<ShortUrl> shortUrlOpt = urlShortenerService.getShortUrl(shortCode);

        if (shortUrlOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Short code not found");
        }

        ShortUrl shortUrl = shortUrlOpt.get();
        Map<String, Object> analytics = analyticsService.getAnalytics(shortUrl);
        String shortPublicUrl = getBaseUrl(request) + "/" + shortUrl.getShortCode();
        String qrCodeDataUrl = qrCodeService.generateQRCodeDataUrl(shortPublicUrl);

        model.addAttribute("shortUrl", shortUrl);
        model.addAttribute("analytics", analytics);
        model.addAttribute("shortPublicUrl", shortPublicUrl);
        model.addAttribute("qrCodeDataUrl", qrCodeDataUrl);
        return "analytics";
    }

    @PostMapping("/toggle/{shortCode}")
    public String toggleActiveStatus(@PathVariable String shortCode) {
        urlShortenerService.toggleActiveStatus(shortCode);
        return "redirect:/dashboard";
    }

    @PostMapping("/delete/{shortCode}")
    public String deleteShortUrl(@PathVariable String shortCode) {
        urlShortenerService.deleteShortUrl(shortCode);
        return "redirect:/dashboard";
    }

    private String getClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp;
        }
        return request.getRemoteAddr();
    }

    private String getBaseUrl(HttpServletRequest request) {
        // Use a configured public base URL for shareable links/QRs (for tunnels or deployments).
        if (publicBaseUrl != null && !publicBaseUrl.isBlank()) {
            String normalized = publicBaseUrl.trim();
            return normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
        }

        String scheme = request.getScheme();
        String serverName = request.getServerName();
        int serverPort = request.getServerPort();
        String contextPath = request.getContextPath();

        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        String forwardedHost = request.getHeader("X-Forwarded-Host");
        String forwardedPort = request.getHeader("X-Forwarded-Port");

        if (forwardedProto != null && !forwardedProto.isBlank()) {
            scheme = forwardedProto.split(",")[0].trim();
        }
        if (forwardedHost != null && !forwardedHost.isBlank()) {
            String hostPort = forwardedHost.split(",")[0].trim();
            String[] parts = hostPort.split(":");
            serverName = parts[0];
            if (parts.length > 1) {
                try {
                    serverPort = Integer.parseInt(parts[1]);
                } catch (NumberFormatException ignored) {
                    // Keep request-derived port.
                }
            }
        }
        if (forwardedPort != null && !forwardedPort.isBlank()) {
            try {
                serverPort = Integer.parseInt(forwardedPort.split(",")[0].trim());
            } catch (NumberFormatException ignored) {
                // Keep current port.
            }
        }

        StringBuilder baseUrl = new StringBuilder();
        baseUrl.append(scheme).append("://").append(serverName);

        if ((scheme.equals("http") && serverPort != 80) ||
            (scheme.equals("https") && serverPort != 443)) {
            baseUrl.append(":").append(serverPort);
        }

        baseUrl.append(contextPath);
        return baseUrl.toString();
    }
}
