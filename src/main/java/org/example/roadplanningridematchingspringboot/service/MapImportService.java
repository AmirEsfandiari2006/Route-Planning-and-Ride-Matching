package org.example.roadplanningridematchingspringboot.service;

import tools.jackson.databind.ObjectMapper;
import org.example.roadplanningridematchingspringboot.dto.MapDataDto;
import org.example.roadplanningridematchingspringboot.model.Edge;
import org.example.roadplanningridematchingspringboot.model.EdgeId;
import org.example.roadplanningridematchingspringboot.model.Node;
import org.example.roadplanningridematchingspringboot.repository.EdgeRepository;
import org.example.roadplanningridematchingspringboot.repository.NodeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class MapImportService {

    private final NodeRepository nodeRepository;
    private final EdgeRepository edgeRepository;
    private final ObjectMapper objectMapper;

    // Constructor Injection: Spring automatically provides these beans
    public MapImportService(NodeRepository nodeRepository,
                            EdgeRepository edgeRepository,
                            ObjectMapper objectMapper) {
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void importFromFile(Path filePath) throws IOException {
        MapDataDto data = objectMapper.readValue(filePath.toFile(), MapDataDto.class);
        importMap(data);
    }

    @Transactional
    public void importMap(MapDataDto data) {
        if (data.nodes() == null || data.edges() == null) {
            throw new IllegalArgumentException("Map must contain both 'nodes' and 'edges'.");
        }

        // 1. Validate unique node IDs
        Set<String> nodeIds = new HashSet<>();
        for (var n : data.nodes()) {
            if (n.id() == null || n.id().isBlank()) {
                throw new IllegalArgumentException("Node ID cannot be blank.");
            }
            if (!nodeIds.add(n.id())) {
                throw new IllegalArgumentException("Duplicate node ID: " + n.id());
            }
        }

        // 2. Validate edges
        Set<EdgeId> seenEdges = new HashSet<>();
        for (var e : data.edges()) {
            if (!nodeIds.contains(e.from()) || !nodeIds.contains(e.to())) {
                throw new IllegalArgumentException("Edge references unknown node: " + e.from() + " -> " + e.to());
            }
            if (!seenEdges.add(new EdgeId(e.from(), e.to()))) {
                throw new IllegalArgumentException("Duplicate edge: " + e.from() + " -> " + e.to());
            }
            if (e.distanceM() <= 0 || e.baseTimeSec() <= 0) {
                throw new IllegalArgumentException("Distance and baseTimeSec must be positive for edge: " + e.from() + " -> " + e.to());
            }
            if (e.trafficFactor() < 1.0) {
                throw new IllegalArgumentException("trafficFactor must be >= 1.0 for edge: " + e.from() + " -> " + e.to());
            }
        }

        // 3. Persist (saveAll performs upsert because IDs are explicitly assigned)
        List<Node> nodes = data.nodes().stream()
                .map(n -> new Node(n.id(), n.x(), n.y()))
                .toList();

        List<Edge> edges = data.edges().stream()
                .map(e -> new Edge(e.from(), e.to(), e.distanceM(), e.baseTimeSec(), e.trafficFactor()))
                .toList();

        nodeRepository.saveAll(nodes);
        edgeRepository.saveAll(edges);
    }
}