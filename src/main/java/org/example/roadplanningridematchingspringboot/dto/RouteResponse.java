package org.example.roadplanningridematchingspringboot.dto;

import java.util.List;

public record RouteResponse(String from, String to, List<String> path, double distanceM, double timeSec) {}