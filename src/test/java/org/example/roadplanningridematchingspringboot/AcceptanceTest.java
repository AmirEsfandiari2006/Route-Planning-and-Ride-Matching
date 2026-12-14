package org.example.roadplanningridematchingspringboot;

import org.example.roadplanningridematchingspringboot.dto.RideCreateRequest;
import org.example.roadplanningridematchingspringboot.dto.RideStatusResponse;
import org.example.roadplanningridematchingspringboot.dto.RouteResponse;
import org.example.roadplanningridematchingspringboot.repository.EdgeRepository;
import org.example.roadplanningridematchingspringboot.repository.NodeRepository;
import org.example.roadplanningridematchingspringboot.service.MapImportService;
import org.example.roadplanningridematchingspringboot.service.RideQueueService;
import org.example.roadplanningridematchingspringboot.service.RoutingService;
import org.example.roadplanningridematchingspringboot.service.SharedRideService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class AcceptanceTests {

    // Controllable Clock for testing time-based queue logic
    static class MutableClock extends Clock {
        private Instant current = Instant.parse("2026-01-01T00:00:00Z");

        public void reset() { current = Instant.parse("2026-01-01T00:00:00Z"); }
        public void advanceSeconds(long sec) { current = current.plusSeconds(sec); }

        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return current; }
    }

    @TestConfiguration
    static class TestClockConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    @Autowired MapImportService mapImportService;
    @Autowired NodeRepository nodeRepository;
    @Autowired EdgeRepository edgeRepository;
    @Autowired RoutingService routingService;
    @Autowired SharedRideService sharedRideService;
    @Autowired RideQueueService rideQueueService;
    @Autowired MutableClock clock;

    @BeforeEach
    void setUp() throws Exception {
        clock.reset();
        rideQueueService.clearQueue();
        mapImportService.importFromFile(Path.of("sample-map.json"));
    }

    // --- 1. Map & Routing Tests ---

    @Test
    void reImportIsIdempotent() throws Exception {
        long nodesBefore = nodeRepository.count();
        long edgesBefore = edgeRepository.count();

        mapImportService.importFromFile(Path.of("sample-map.json"));

        assertEquals(nodesBefore, nodeRepository.count());
        assertEquals(edgesBefore, edgeRepository.count());
    }

    @Test
    void routingTieBreakerUnreachableAndTraffic() {
        // Midpoint of A(0,0) and B(100,0) -> (50,0) must pick A alphabetically
        RouteResponse mid = routingService.findRoute(50, 0, 300, 0, "distance");
        assertEquals("A", mid.from());
        assertEquals(380.0, mid.distanceM());

        // D -> A has no path
        assertThrows(NoSuchElementException.class,
                () -> routingService.findRoute(300, 0, 0, 0, "distance"));

        // Update B -> C trafficFactor to 3
        routingService.updateTrafficFactor("B", "C", 3.0);

        RouteResponse byTime = routingService.findRoute(8, 3, 297, 4, "time");
        assertEquals(List.of("A", "B", "E", "C", "D"), byTime.path());
        assertEquals(450.0, byTime.distanceM());
        assertEquals(220.0, byTime.timeSec());

        RouteResponse byDist = routingService.findRoute(8, 3, 297, 4, "distance");
        assertEquals(List.of("A", "B", "C", "D"), byDist.path());
        assertEquals(380.0, byDist.distanceM());
        assertEquals(300.0, byDist.timeSec());
    }

    // --- 2. Shared Ride Detour Limits (25% vs 20%) ---

    @Test
    void sharedRideDetourLimit25Allowed20Rejected() {
        var edges = edgeRepository.findAll();
        var r2 = new SharedRideService.RiderSpec("r2", "E", "D", 25.0);

        var allowed = sharedRideService.findBestSharedPlan(
                new SharedRideService.RiderSpec("r1", "A", "D", 25.0), r2, edges);
        assertTrue(allowed.isPresent());
        assertEquals(70.0, allowed.get().savedTimeSec());

        var rejected = sharedRideService.findBestSharedPlan(
                new SharedRideService.RiderSpec("r1", "A", "D", 20.0), r2, edges);
        assertTrue(rejected.isEmpty());
    }

    // --- 3. Queue Scenario 1 (Maryam, Navid, Sara) ---

    @Test
    void queueScenarioWithSara() {
        // t = 0s: Maryam A -> D
        RideStatusResponse maryam = rideQueueService.submitRide(
                new RideCreateRequest("maryam", List.of(0.0, 0.0), List.of(300.0, 0.0), 25.0, 30));
        assertEquals("WAITING", maryam.status());

        // t = 5s: Navid C -> D (60s saved -> both wait)
        clock.advanceSeconds(5);
        RideStatusResponse navid = rideQueueService.submitRide(
                new RideCreateRequest("navid", List.of(200.0, 0.0), List.of(300.0, 0.0), 25.0, 30));
        assertEquals("WAITING", navid.status());
        assertEquals("WAITING", rideQueueService.getRideStatus(maryam.requestId()).status());

        // t = 15s: Sara A -> D (180s saved -> immediate match with Maryam)
        clock.advanceSeconds(10);
        RideStatusResponse sara = rideQueueService.submitRide(
                new RideCreateRequest("sara", List.of(0.0, 0.0), List.of(300.0, 0.0), 25.0, 30));
        RideStatusResponse maryamAfter = rideQueueService.getRideStatus(maryam.requestId());

        assertEquals("MATCHED", sara.status());
        assertEquals("MATCHED", maryamAfter.status());
        assertEquals(sara.sharedRideId(), maryamAfter.sharedRideId());
        assertEquals(180.0, sara.sharedRide().savedTimeSec());

        // t = 35s: Navid expires exactly at deadline (5 + 30)
        clock.advanceSeconds(20);
        rideQueueService.processQueue();
        assertEquals("EXPIRED", rideQueueService.getRideStatus(navid.requestId()).status());
    }

    // --- 4. Queue Scenario 2 (Without Sara) ---

    @Test
    void queueScenarioWithoutSaraMatchesBeforeDeadline() {
        // t = 0s: Maryam A -> D
        RideStatusResponse maryam = rideQueueService.submitRide(
                new RideCreateRequest("maryam", List.of(0.0, 0.0), List.of(300.0, 0.0), 25.0, 30));

        // t = 5s: Navid C -> D
        clock.advanceSeconds(5);
        RideStatusResponse navid = rideQueueService.submitRide(
                new RideCreateRequest("navid", List.of(200.0, 0.0), List.of(300.0, 0.0), 25.0, 30));

        // t = 15s: Still waiting
        clock.advanceSeconds(10);
        rideQueueService.processQueue();
        assertEquals("WAITING", rideQueueService.getRideStatus(maryam.requestId()).status());

        // t = 20s: Remaining time for Maryam is 10s -> fallback match triggers
        clock.advanceSeconds(5);
        rideQueueService.processQueue();

        RideStatusResponse mStatus = rideQueueService.getRideStatus(maryam.requestId());
        RideStatusResponse nStatus = rideQueueService.getRideStatus(navid.requestId());
        assertEquals("MATCHED", mStatus.status());
        assertEquals("MATCHED", nStatus.status());
        assertEquals(mStatus.sharedRideId(), nStatus.sharedRideId());
    }

    // --- 5. Concurrency Test ---

    @Test
    void concurrentImmediateMatchesOnlyPairTwoRiders() throws Exception {
        // Maryam is waiting in queue
        RideStatusResponse maryam = rideQueueService.submitRide(
                new RideCreateRequest("maryam", List.of(0.0, 0.0), List.of(300.0, 0.0), 25.0, 30));

        // Two riders arrive concurrently, both eligible for immediate match with Maryam
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        Callable<RideStatusResponse> task1 = () -> {
            startLatch.await();
            return rideQueueService.submitRide(
                    new RideCreateRequest("sara", List.of(0.0, 0.0), List.of(300.0, 0.0), 25.0, 30));
        };
        Callable<RideStatusResponse> task2 = () -> {
            startLatch.await();
            return rideQueueService.submitRide(
                    new RideCreateRequest("ali", List.of(0.0, 0.0), List.of(300.0, 0.0), 25.0, 30));
        };

        Future<RideStatusResponse> f1 = pool.submit(task1);
        Future<RideStatusResponse> f2 = pool.submit(task2);
        startLatch.countDown();

        RideStatusResponse r1 = rideQueueService.getRideStatus(f1.get().requestId());
        RideStatusResponse r2 = rideQueueService.getRideStatus(f2.get().requestId());
        RideStatusResponse m = rideQueueService.getRideStatus(maryam.requestId());
        pool.shutdown();

        long matchedCount = List.of(m, r1, r2).stream().filter(r -> "MATCHED".equals(r.status())).count();
        long waitingCount = List.of(m, r1, r2).stream().filter(r -> "WAITING".equals(r.status())).count();

        assertEquals(2, matchedCount);
        assertEquals(1, waitingCount);
    }
}