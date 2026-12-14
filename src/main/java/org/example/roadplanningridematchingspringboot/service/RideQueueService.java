package org.example.roadplanningridematchingspringboot.service;

import org.example.roadplanningridematchingspringboot.dto.RideCreateRequest;
import org.example.roadplanningridematchingspringboot.dto.RideStatusResponse;
import org.example.roadplanningridematchingspringboot.dto.RouteResponse;
import org.example.roadplanningridematchingspringboot.dto.SharedRidePlan;
import org.example.roadplanningridematchingspringboot.model.Edge;
import org.example.roadplanningridematchingspringboot.model.Node;
import org.example.roadplanningridematchingspringboot.repository.EdgeRepository;
import org.example.roadplanningridematchingspringboot.repository.NodeRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RideQueueService {

    private static final double IMMEDIATE_MATCH_SCORE = 120.0;
    private static final long FALLBACK_REMAINING_SEC = 10;

    private final NodeRepository nodeRepository;
    private final EdgeRepository edgeRepository;
    private final RoutingService routingService;
    private final SharedRideService sharedRideService;
    private final Clock clock;

    private final Map<String, RideEntry> requests = new ConcurrentHashMap<>();
    private final Object queueLock = new Object();

    public RideQueueService(NodeRepository nodeRepository,
                            EdgeRepository edgeRepository,
                            RoutingService routingService,
                            SharedRideService sharedRideService,
                            Clock clock) {
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.routingService = routingService;
        this.sharedRideService = sharedRideService;
        this.clock = clock;
    }

    public enum Status { WAITING, MATCHED, EXPIRED }

    private static class RideEntry {
        final String requestId;
        final String riderId;
        final String pickupNode;
        final String dropoffNode;
        final double maxDetourPct;
        final Instant createdAt;
        final Instant deadline;
        Status status = Status.WAITING;
        String sharedRideId;
        SharedRidePlan sharedRidePlan;

        RideEntry(String requestId, String riderId, String pickupNode, String dropoffNode,
                  double maxDetourPct, Instant createdAt, Instant deadline) {
            this.requestId = requestId;
            this.riderId = riderId;
            this.pickupNode = pickupNode;
            this.dropoffNode = dropoffNode;
            this.maxDetourPct = maxDetourPct;
            this.createdAt = createdAt;
            this.deadline = deadline;
        }
    }

    public RideStatusResponse submitRide(RideCreateRequest req) {
        if (req.riderId() == null || req.riderId().isBlank()) {
            throw new IllegalArgumentException("riderId is required");
        }
        if (req.start() == null || req.start().size() != 2 || req.destination() == null || req.destination().size() != 2) {
            throw new IllegalArgumentException("start and destination must be [x, y] arrays");
        }
        double maxDetourPct = (req.maxDetourPct() == null) ? 25.0 : req.maxDetourPct();
        if (maxDetourPct < 0) {
            throw new IllegalArgumentException("maxDetourPct must be non-negative");
        }
        if (req.maxWaitSec() == null || req.maxWaitSec() <= 0) {
            throw new IllegalArgumentException("maxWaitSec must be positive");
        }

        List<Node> nodes = nodeRepository.findAll();
        List<Edge> edges = edgeRepository.findAll();
        String pickup = routingService.findNearestNode(nodes, req.start().get(0), req.start().get(1)).getId();
        String dropoff = routingService.findNearestNode(nodes, req.destination().get(0), req.destination().get(1)).getId();

        // Validate reachability and non-zero solo travel time
        RouteResponse solo = routingService.findShortestPath(pickup, dropoff, edges, true);
        if (solo.timeSec() <= 0) {
            throw new IllegalArgumentException("Solo travel time must be greater than zero");
        }

        synchronized (queueLock) {
            Instant now = clock.instant();
            String requestId = UUID.randomUUID().toString();
            RideEntry entry = new RideEntry(
                    requestId, req.riderId(), pickup, dropoff, maxDetourPct,
                    now, now.plusSeconds(req.maxWaitSec())
            );
            requests.put(requestId, entry);

            // Re-evaluate queue immediately on new request
            processQueueInternal(now, edges);
            return toResponse(entry);
        }
    }

    public RideStatusResponse getRideStatus(String requestId) {
        synchronized (queueLock) {
            processQueueInternal(clock.instant(), edgeRepository.findAll());
            RideEntry entry = requests.get(requestId);
            if (entry == null) {
                throw new NoSuchElementException("Ride request not found: " + requestId);
            }
            return toResponse(entry);
        }
    }

    // Runs automatically every second in the background
    @Scheduled(fixedRate = 1000)
    public void processQueue() {
        synchronized (queueLock) {
            processQueueInternal(clock.instant(), edgeRepository.findAll());
        }
    }

    private void processQueueInternal(Instant now, List<Edge> edgesSnapshot) {
        // 1. Expire timed-out requests
        for (RideEntry entry : requests.values()) {
            if (entry.status == Status.WAITING && !now.isBefore(entry.deadline)) {
                entry.status = Status.EXPIRED;
            }
        }

        // 2. Greedily match best eligible pairs
        record Candidate(RideEntry a, RideEntry b, SharedRidePlan plan) {}

        while (true) {
            List<RideEntry> waiting = requests.values().stream()
                    .filter(e -> e.status == Status.WAITING)
                    .toList();

            Candidate best = null;
            for (int i = 0; i < waiting.size(); i++) {
                for (int j = i + 1; j < waiting.size(); j++) {
                    RideEntry a = waiting.get(i);
                    RideEntry b = waiting.get(j);

                    Optional<SharedRidePlan> planOpt = sharedRideService.findBestSharedPlan(
                            new SharedRideService.RiderSpec(a.riderId, a.pickupNode, a.dropoffNode, a.maxDetourPct),
                            new SharedRideService.RiderSpec(b.riderId, b.pickupNode, b.dropoffNode, b.maxDetourPct),
                            edgesSnapshot
                    );

                    if (planOpt.isEmpty()) continue;
                    SharedRidePlan plan = planOpt.get();

                    long remA = Duration.between(now, a.deadline).getSeconds();
                    long remB = Duration.between(now, b.deadline).getSeconds();
                    boolean immediate = plan.score() >= IMMEDIATE_MATCH_SCORE;
                    boolean urgent = remA <= FALLBACK_REMAINING_SEC || remB <= FALLBACK_REMAINING_SEC;

                    if (immediate || urgent) {
                        if (best == null || plan.score() > best.plan().score()) {
                            best = new Candidate(a, b, plan);
                        }
                    }
                }
            }

            if (best == null) break;

            // Atomically mark both requests as MATCHED with the same sharedRideId
            String sharedRideId = UUID.randomUUID().toString();
            best.a().status = Status.MATCHED;
            best.a().sharedRideId = sharedRideId;
            best.a().sharedRidePlan = best.plan();

            best.b().status = Status.MATCHED;
            best.b().sharedRideId = sharedRideId;
            best.b().sharedRidePlan = best.plan();
        }
    }

    private RideStatusResponse toResponse(RideEntry e) {
        return new RideStatusResponse(
                e.requestId, e.riderId, e.status.name(),
                e.createdAt, e.deadline, e.sharedRideId, e.sharedRidePlan
        );
    }

    public void clearQueue() {
        synchronized (queueLock) {
            requests.clear();
        }
    }
}