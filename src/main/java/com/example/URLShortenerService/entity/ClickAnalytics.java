package com.example.URLShortenerService.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "click_analytics")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ClickAnalytics {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "short_url_id", nullable = false)
    private ShortUrl shortUrl;

    @Column(nullable = false)
    private String ipAddress;

    @Column(nullable = true)
    private String userAgent;

    @Column(nullable = true)
    private String referer;

    @Column(nullable = false)
    private LocalDateTime clickedAt;

    @Column(nullable = true)
    private String country;

    @Column(nullable = true)
    private String city;

    @PrePersist
    protected void onCreate() {
        clickedAt = LocalDateTime.now();
    }
}
