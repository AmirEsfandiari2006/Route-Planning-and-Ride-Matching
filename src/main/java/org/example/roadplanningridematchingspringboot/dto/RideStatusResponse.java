package org.example.roadplanningridematchingspringboot.dto;

import java.time.Instant;

public record RideStatusResponse(
        String requestId,
        String riderId,
        String status,
        Instant createdAt,
        Instant deadline,
        String sharedRideId,
        SharedRidePlan sharedRide
) {}