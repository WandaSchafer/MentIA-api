package com.mentia.catalog;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mentia.catalog.domain.Stage;

public interface StageRepository extends JpaRepository<Stage, Integer> {

    List<Stage> findAllByOrderByNumberAsc();
}
