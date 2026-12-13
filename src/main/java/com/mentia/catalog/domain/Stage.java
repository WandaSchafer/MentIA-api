package com.mentia.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Etapa con nombre (E2-04): agrupa {@code mentia.engine.stage-size} niveles de un área. */
@Entity
@Table(name = "stages")
public class Stage {

    @Id
    @Column(name = "number")
    private int number;

    @Column(name = "name", nullable = false, length = 40)
    private String name;

    @Column(name = "visual_key", nullable = false, length = 40)
    private String visualKey;

    protected Stage() {
    }

    public int getNumber() {
        return number;
    }

    public String getName() {
        return name;
    }

    public String getVisualKey() {
        return visualKey;
    }
}
