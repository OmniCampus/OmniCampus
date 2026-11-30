package pt.ua.tqs.omnicampus.domain;

import java.io.Serializable;

/** A terminal near another one, with its free docks: offered when a bike cannot be docked at a full terminal. */
public record NearbyTerminal(String id, String name, int freeDocks, long distanceMeters) implements Serializable {
}
