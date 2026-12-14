package org.example.roadplanningridematchingspringboot.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

@Entity
@Table(name = "edges")
@IdClass(EdgeId.class)
public class Edge {
    @Id
    private String fromId;
    @Id
    private String toId;
    private double distanceM;
    private double baseTimeSec;
    private double trafficFactor;

    protected Edge() {}

    public Edge(String fromId, String toId, double distanceM,
                double baseTimeSec, double trafficFactor) {
        this.fromId = fromId;
        this.toId = toId;
        this.distanceM = distanceM;
        this.baseTimeSec = baseTimeSec;
        this.trafficFactor = trafficFactor;
    }

    public String getFromId() { return fromId; }
    public String getToId() { return toId; }
    public double getDistanceM() { return distanceM; }
    public double getBaseTimeSec() { return baseTimeSec; }
    public double getTrafficFactor() { return trafficFactor; }

    public void setTrafficFactor(double trafficFactor) {
        this.trafficFactor = trafficFactor;
    }

    public double travelTimeSec() {
        return baseTimeSec * trafficFactor;
    }
}