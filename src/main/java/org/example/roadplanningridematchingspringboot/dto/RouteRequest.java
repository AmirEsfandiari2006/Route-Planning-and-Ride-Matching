package org.example.roadplanningridematchingspringboot.dto;

import java.util.List;

public record RouteRequest(List<Double> start, List<Double> destination, String optimize) {}