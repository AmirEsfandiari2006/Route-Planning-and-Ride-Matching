package org.example.roadplanningridematchingspringboot.repository;

import org.example.roadplanningridematchingspringboot.model.Node;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NodeRepository extends JpaRepository<Node, String> {
}