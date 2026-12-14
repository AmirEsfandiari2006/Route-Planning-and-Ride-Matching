package org.example.roadplanningridematchingspringboot.dto;

import java.util.List;

public record SharedRidePlan(
        List<String> stops,
        double totalDrivingTimeSec,
        double savedTimeSec,
        double score,
        RiderTripInfo firstRider,
        RiderTripInfo secondRider
) {
    public record RiderTripInfo(String riderId, double soloTimeSec, double sharedTimeSec) {}
}