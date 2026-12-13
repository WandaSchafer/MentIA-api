package com.mentia.gamification;

import java.util.UUID;

/**
 * Datos de constancia de una persona que los logros por escalones necesitan (E2-16). La implementa progreso, que es
 * quien calcula la racha y las metas. Si no hay implementación, esos logros no se desbloquean.
 */
public interface TrainingRecordQuery {

    Record record(UUID userId);

    /**
     * @param streakDays      racha vigente, contando hoy si ya cumplió la meta
     * @param goalDaysMet     días con la meta diaria cumplida, seguidos o no
     * @param perfectSessions sesiones de entrenamiento completadas sin ningún error
     */
    record Record(int streakDays, int goalDaysMet, int perfectSessions) {

        public static final Record EMPTY = new Record(0, 0, 0);
    }
}
