package pt.ua.tqs.omnicampus.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "terminals")
public class Terminal {

    @Id
    private String id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int docks;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    // Bikes are not an entity yet: the count stands in for the bikes docked here.
    @Column(name = "bike_count", nullable = false)
    private int bikeCount;

    @Column(nullable = false)
    private boolean active = true;

    public Terminal() {
    }

    public Terminal(String id, String name, int docks, double latitude, double longitude) {
        this.id = id;
        this.name = name;
        this.docks = docks;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getDocks() {
        return docks;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public int getBikeCount() {
        return bikeCount;
    }

    public void setBikeCount(int bikeCount) {
        this.bikeCount = bikeCount;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
