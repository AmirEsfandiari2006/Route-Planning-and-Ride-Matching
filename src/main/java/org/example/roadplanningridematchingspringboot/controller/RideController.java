package org.example.roadplanningridematchingspringboot.controller;

import org.example.roadplanningridematchingspringboot.dto.RideCreateRequest;
import org.example.roadplanningridematchingspringboot.dto.RideStatusResponse;
import org.example.roadplanningridematchingspringboot.service.RideQueueService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/rides")
public class RideController {

    private final RideQueueService rideQueueService;

    public RideController(RideQueueService rideQueueService) {
        this.rideQueueService = rideQueueService;
    }

    @PostMapping
    public RideStatusResponse createRide(@RequestBody RideCreateRequest req) {
        return rideQueueService.submitRide(req);
    }

    @GetMapping("/{id}")
    public RideStatusResponse getRide(@PathVariable String id) {
        return rideQueueService.getRideStatus(id);
    }
}