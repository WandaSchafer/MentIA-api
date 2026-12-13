package com.mentia.attempt;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AttemptProperties.class)
public class AttemptConfig {

    @Bean
    PartialScoreValidator partialScoreValidator(AttemptProperties properties) {
        return new PartialScoreValidator(properties.accuracyTolerance());
    }
}
