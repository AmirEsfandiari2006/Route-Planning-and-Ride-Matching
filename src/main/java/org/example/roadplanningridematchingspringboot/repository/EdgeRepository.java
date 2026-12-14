package org.example.roadplanningridematchingspringboot.repository;

import org.example.roadplanningridematchingspringboot.model.Edge;
import org.example.roadplanningridematchingspringboot.model.EdgeId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EdgeRepository extends JpaRepository<Edge, EdgeId> {
}