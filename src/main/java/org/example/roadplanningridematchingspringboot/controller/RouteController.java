package org.example.roadplanningridematchingspringboot.controller;

import org.example.roadplanningridematchingspringboot.dto.RouteRequest;
import org.example.roadplanningridematchingspringboot.dto.RouteResponse;
import org.example.roadplanningridematchingspringboot.dto.TrafficUpdateRequest;
import org.example.roadplanningridematchingspringboot.model.Edge;
import org.example.roadplanningridematchingspringboot.service.RoutingService;
import org.springframework.web.bind.annotation.*;

@RestController
public class RouteController {

    private final RoutingService routingService;

    public RouteController(RoutingService routingService) {
        this.routingService = routingService;
    }

    @PostMapping("/routes")
    public RouteResponse getRoute(@RequestBody RouteRequest req) {
        if (req.start() == null || req.start().size() != 2 || req.destination() == null || req.destination().size() != 2) {
            throw new IllegalArgumentException("start and destination must be [x, y] arrays");
        }
        String optimize = (req.optimize() == null) ? "distance" : req.optimize();
        return routingService.findRoute(
                req.start().get(0), req.start().get(1),
                req.destination().get(0), req.destination().get(1),
                optimize
        );
    }

    @PatchMapping("/edges/{from}/{to}")
    public Edge updateTraffic(@PathVariable String from,
                              @PathVariable String to,
                              @RequestBody TrafficUpdateRequest req) {
        return routingService.updateTrafficFactor(from, to, req.trafficFactor());
    }
}