package org.example.roadplanningridematchingspringboot.service;

import org.example.roadplanningridematchingspringboot.dto.RouteResponse;
import org.example.roadplanningridematchingspringboot.model.Edge;
import org.example.roadplanningridematchingspringboot.model.EdgeId;
import org.example.roadplanningridematchingspringboot.model.Node;
import org.example.roadplanningridematchingspringboot.repository.EdgeRepository;
import org.example.roadplanningridematchingspringboot.repository.NodeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class RoutingService {

    private final NodeRepository nodeRepository;
    private final EdgeRepository edgeRepository;

    public RoutingService(NodeRepository nodeRepository, EdgeRepository edgeRepository) {
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
    }

    @Transactional(readOnly = true)
    public RouteResponse findRoute(double startX, double startY, double destX, double destY, String optimize) {
        boolean byTime = "time".equalsIgnoreCase(optimize);
        if (!byTime && !"distance".equalsIgnoreCase(optimize)) {
            throw new IllegalArgumentException("optimize must be 'distance' or 'time'");
        }

        List<Node> nodes = nodeRepository.findAll();
        if (nodes.isEmpty()) {
            throw new IllegalStateException("Map is empty");
        }

        String fromId = findNearestNode(nodes, startX, startY).getId();
        String toId = findNearestNode(nodes, destX, destY).getId();

        return findShortestPath(fromId, toId, edgeRepository.findAll(), byTime);
    }

    public Node findNearestNode(List<Node> nodes, double x, double y) {

        if (nodes.isEmpty()) {
            throw new IllegalStateException("No nodes available");
        }

        Node nearest = nodes.get(0);
        double minDistance = Math.hypot(
                nearest.getX() - x,
                nearest.getY() - y
        );

        for (int i = 1; i < nodes.size(); i++) {
            Node current = nodes.get(i);

            double distance = Math.hypot(
                    current.getX() - x,
                    current.getY() - y
            );

            if (distance < minDistance ||
                    (distance == minDistance &&
                            current.getId().compareTo(nearest.getId()) < 0)) {

                nearest = current;
                minDistance = distance;
            }
        }

        return nearest;
    }

    public RouteResponse findShortestPath(String fromId, String toId, List<Edge> edges, boolean byTime) {
        if (fromId.equals(toId)) {
            return new RouteResponse(fromId, toId, List.of(fromId), 0.0, 0.0);
        }

        // Build adjacency list
        HashMap<String, List<Edge>> adj = new HashMap<>();
        for (Edge e : edges) {
            adj.computeIfAbsent(e.getFromId(), k -> new ArrayList<>()).add(e);
        }

        // Dijkstra
        record NodeCost(String nodeId, double cost) {}

        HashMap<String, Double> bestCost = new HashMap<>();
        HashMap<String, Edge> prevEdge = new HashMap<>();
        PriorityQueue<NodeCost> pq = new PriorityQueue<>(Comparator.comparingDouble(NodeCost::cost));

        bestCost.put(fromId, 0.0);
        pq.add(new NodeCost(fromId, 0.0));

        while (!pq.isEmpty()) {
            NodeCost curr = pq.poll();
            String u = curr.nodeId();
            double cost = curr.cost();

            if (cost > bestCost.getOrDefault(u, Double.POSITIVE_INFINITY)) continue;
            if (u.equals(toId)) break;

            for (Edge e : adj.getOrDefault(u, List.of())) {
                double weight = byTime ? e.travelTimeSec() : e.getDistanceM();
                double newCost = cost + weight;
                if (newCost < bestCost.getOrDefault(e.getToId(), Double.POSITIVE_INFINITY)) {
                    bestCost.put(e.getToId(), newCost);
                    prevEdge.put(e.getToId(), e);
                    pq.add(new NodeCost(e.getToId(), newCost));
                }
            }
        }

        if (!prevEdge.containsKey(toId)) {
            throw new NoSuchElementException("No route found from " + fromId + " to " + toId);
        }

        // Reconstruct path, total distance, and total time
        LinkedList<String> path = new LinkedList<>();
        double totalDist = 0.0;
        double totalTime = 0.0;
        String curr = toId;

        while (!curr.equals(fromId)) {
            path.addFirst(curr);
            Edge e = prevEdge.get(curr);
            totalDist += e.getDistanceM();
            totalTime += e.travelTimeSec();
            curr = e.getFromId();
        }
        path.addFirst(fromId);

        return new RouteResponse(fromId, toId, path, totalDist, totalTime);
    }

    @Transactional
    public Edge updateTrafficFactor(String from, String to, double trafficFactor) {
        if (trafficFactor < 1.0) {
            throw new IllegalArgumentException("trafficFactor must be >= 1.0");
        }
        Edge edge = edgeRepository.findById(new EdgeId(from, to))
                .orElseThrow(() -> new NoSuchElementException("Edge not found: " + from + " -> " + to));
        edge.setTrafficFactor(trafficFactor);
        return edgeRepository.save(edge);
    }
}