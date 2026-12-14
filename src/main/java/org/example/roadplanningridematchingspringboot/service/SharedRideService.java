package org.example.roadplanningridematchingspringboot.service;

import org.example.roadplanningridematchingspringboot.dto.RouteResponse;
import org.example.roadplanningridematchingspringboot.dto.SharedRidePlan;
import org.example.roadplanningridematchingspringboot.model.Edge;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

@Service
public class SharedRideService {

    private final RoutingService routingService;

    public SharedRideService(RoutingService routingService) {
        this.routingService = routingService;
    }

    public record RiderSpec(
            String riderId,
            String pickupNode,
            String dropoffNode,
            double maxDetourPct
    ) {}

    public Optional<SharedRidePlan> findBestSharedPlan(RiderSpec r1, RiderSpec r2, List<Edge> edgesSnapshot) {
        if (r1.riderId().equals(r2.riderId())) {
            return Optional.empty();
        }

        // Compute solo fastest times using the same traffic snapshot
        double solo1 = fastestPath(r1.pickupNode(), r1.dropoffNode(), edgesSnapshot).timeSec();
        double solo2 = fastestPath(r2.pickupNode(), r2.dropoffNode(), edgesSnapshot).timeSec();

        // Evaluate all 4 valid pickup/dropoff orders
        List<Optional<SharedRidePlan>> candidates = List.of(
                evaluateOrder(r1, r2, solo1, solo2, true, true, edgesSnapshot),   // P1 -> P2 -> D1 -> D2
                evaluateOrder(r1, r2, solo1, solo2, true, false, edgesSnapshot),  // P1 -> P2 -> D2 -> D1
                evaluateOrder(r1, r2, solo1, solo2, false, true, edgesSnapshot),  // P2 -> P1 -> D1 -> D2
                evaluateOrder(r1, r2, solo1, solo2, false, false, edgesSnapshot)  // P2 -> P1 -> D2 -> D1
        );

        return candidates.stream()
                .flatMap(Optional::stream)
                .max((a, b) -> Double.compare(a.score(), b.score()));
    }

    private Optional<SharedRidePlan> evaluateOrder(
            RiderSpec r1, RiderSpec r2,
            double solo1, double solo2,
            boolean r1FirstPickup, boolean r1FirstDropoff,
            List<Edge> edges
    ) {
        String s1 = r1FirstPickup ? r1.pickupNode() : r2.pickupNode();
        String s2 = r1FirstPickup ? r2.pickupNode() : r1.pickupNode();
        String s3 = r1FirstDropoff ? r1.dropoffNode() : r2.dropoffNode();
        String s4 = r1FirstDropoff ? r2.dropoffNode() : r1.dropoffNode();

        RouteResponse leg1, leg2, leg3;
        try {
            leg1 = fastestPath(s1, s2, edges);
            leg2 = fastestPath(s2, s3, edges); // Shared segment where both riders are in the car
            leg3 = fastestPath(s3, s4, edges);
        } catch (NoSuchElementException e) {
            return Optional.empty(); // Unreachable stop in this order
        }

        // Both riders must share at least one edge together
        if (leg2.path().size() < 2) {
            return Optional.empty();
        }

        double totalDrivingTime = leg1.timeSec() + leg2.timeSec() + leg3.timeSec();
        double savedTime = (solo1 + solo2) - totalDrivingTime;
        if (savedTime <= 0) {
            return Optional.empty();
        }

        // Calculate in-car time for each rider
        double inCar1 = (r1FirstPickup ? leg1.timeSec() : 0.0) + leg2.timeSec() + (r1FirstDropoff ? 0.0 : leg3.timeSec());
        double inCar2 = (r1FirstPickup ? 0.0 : leg1.timeSec()) + leg2.timeSec() + (r1FirstDropoff ? leg3.timeSec() : 0.0);

        double maxAllowed1 = solo1 * (1.0 + r1.maxDetourPct() / 100.0);
        double maxAllowed2 = solo2 * (1.0 + r2.maxDetourPct() / 100.0);

        // Use small epsilon to avoid floating-point precision issues
        if (inCar1 > maxAllowed1 + 1e-9 || inCar2 > maxAllowed2 + 1e-9) {
            return Optional.empty();
        }

        double score = savedTime;
        return Optional.of(new SharedRidePlan(
                List.of(s1, s2, s3, s4),
                totalDrivingTime,
                savedTime,
                score,
                new SharedRidePlan.RiderTripInfo(r1.riderId(), solo1, inCar1),
                new SharedRidePlan.RiderTripInfo(r2.riderId(), solo2, inCar2)
        ));
    }

    private RouteResponse fastestPath(String from, String to, List<Edge> edges) {
        return routingService.findShortestPath(from, to, edges, true);
    }
}