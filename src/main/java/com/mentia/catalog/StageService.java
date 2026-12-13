package com.mentia.catalog;

import java.util.List;
import java.util.function.IntFunction;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.catalog.domain.Stage;
import com.mentia.catalog.dto.StageResponse;
import com.mentia.engine.EngineProperties;

/**
 * Etapas con nombre (E2-04). La etapa de un nivel sale de {@code mentia.engine.stage-size}; el nombre y la clave visual,
 * de la tabla {@code stages}. Después de la última etapa cargada se repite su nombre con un número ("Abismo 2"), así
 * los niveles no tienen tope y nadie se queda sin etapa.
 */
@Service
public class StageService {

    private final StageRepository repository;
    private final EngineProperties engine;

    public StageService(StageRepository repository, EngineProperties engine) {
        this.repository = repository;
        this.engine = engine;
    }

    /** Las etapas cargadas, en orden. */
    @Transactional(readOnly = true)
    public List<StageResponse> stages() {
        return repository.findAllByOrderByNumberAsc().stream()
                .map(s -> response(s.getNumber(), s.getName(), s.getVisualKey()))
                .toList();
    }

    /** La etapa de un nivel, también más allá de la última etapa cargada. */
    @Transactional(readOnly = true)
    public StageResponse forLevel(int level) {
        return forStage(engine.stage(level), repository.findAllByOrderByNumberAsc());
    }

    /** Igual que {@link #forLevel} para varios niveles, con una sola consulta. */
    @Transactional(readOnly = true)
    public IntFunction<StageResponse> resolver() {
        List<Stage> all = repository.findAllByOrderByNumberAsc();
        return level -> forStage(engine.stage(level), all);
    }

    private StageResponse forStage(int number, List<Stage> all) {
        if (all.isEmpty()) {
            return response(number, "Etapa " + number, "etapa");
        }
        for (Stage stage : all) {
            if (stage.getNumber() == number) {
                return response(number, stage.getName(), stage.getVisualKey());
            }
        }
        Stage last = all.getLast();
        if (number > last.getNumber()) {
            return response(number, last.getName() + " " + (number - last.getNumber() + 1), last.getVisualKey());
        }
        return response(number, "Etapa " + number, "etapa"); // Falta una fila en el medio: error de datos.
    }

    private StageResponse response(int number, String name, String visualKey) {
        int from = (number - 1) * engine.stageSize() + 1;
        return new StageResponse(number, name, visualKey, from, from + engine.stageSize() - 1);
    }
}
