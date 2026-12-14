package org.example.roadplanningridematchingspringboot.model;

import java.io.Serializable;

public record EdgeId(String fromId, String toId) implements Serializable {

}