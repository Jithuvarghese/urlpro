package com.example.URLShortenerService.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ShortCodeGeneratorTest {

    private ShortCodeGenerator generator;

    @BeforeEach
    void setUp() {
        generator = new ShortCodeGenerator();
    }

    @Test
    void generate_returnsCodeOfLengthSix() {
        String code = generator.generate();
        assertThat(code).hasSize(6);
    }

    @Test
    void generate_onlyUsesBase62Characters() {
        for (int i = 0; i < 100; i++) {
            String code = generator.generate();
            assertThat(code).matches("[0-9a-zA-Z]{6}");
        }
    }

    @Test
    void generate_producesUniqueCodesAcrossLargeSample() {
        Set<String> codes = new HashSet<>();
        int sampleSize = 10_000;
        for (int i = 0; i < sampleSize; i++) {
            codes.add(generator.generate());
        }
        // Collision probability for 10k draws from 56.8B possibilities is negligible
        assertThat(codes).hasSizeGreaterThan((int) (sampleSize * 0.999));
    }

    @Test
    void generate_neverReturnsNullOrBlank() {
        for (int i = 0; i < 50; i++) {
            String code = generator.generate();
            assertThat(code).isNotNull().isNotBlank();
        }
    }
}
