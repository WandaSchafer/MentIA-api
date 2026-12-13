package com.mentia.engine;

import java.util.random.RandomGenerator;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({ EngineProperties.class, AdaptationProperties.class, RotationProperties.class,
        SelectionProperties.class, PaceProperties.class, ModifierProperties.class })
public class EngineConfig {

    @Bean
    RotationPolicy rotationPolicy(RotationProperties properties, RandomGenerator random) {
        return new RotationPolicy(properties, random);
    }

    @Bean
    DifficultyEngine difficultyEngine(AdaptationProperties adaptation, EngineProperties engine) {
        return new DifficultyEngine(adaptation, engine);
    }

    @Bean
    PaceCalibrator paceCalibrator(PaceProperties pace) {
        return new PaceCalibrator(pace);
    }

    @Bean
    SessionPlanner sessionPlanner(SelectionProperties selection, RotationPolicy rotation, RandomGenerator random) {
        return new SessionPlanner(selection, rotation, random);
    }
}
