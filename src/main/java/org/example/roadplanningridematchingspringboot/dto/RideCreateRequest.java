package org.example.roadplanningridematchingspringboot.dto;

import java.util.List;

public record RideCreateRequest(
        String riderId,
        List<Double> start,
        List<Double> destination,
        Double maxDetourPct,
        Integer maxWaitSec
) {}