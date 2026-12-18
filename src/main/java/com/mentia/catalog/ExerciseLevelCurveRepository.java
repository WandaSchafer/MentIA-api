package com.mentia.catalog;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mentia.catalog.domain.ExerciseLevelCurve;

interface ExerciseLevelCurveRepository extends JpaRepository<ExerciseLevelCurve, ExerciseLevelCurve.Key> {

    Optional<ExerciseLevelCurve> findByExerciseIdAndAudience(UUID exerciseId, String audience);
}
