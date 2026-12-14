package org.example.roadplanningridematchingspringboot.dto;

import java.util.List;

public record MapDataDto(List<NodeDto> nodes, List<EdgeDto> edges) {
    public record NodeDto(String id, double x, double y) {}
    public record EdgeDto(String from, String to, double distanceM, double baseTimeSec, double trafficFactor) {}
}