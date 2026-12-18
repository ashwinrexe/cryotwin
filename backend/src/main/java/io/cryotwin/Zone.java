package io.cryotwin;

import jakarta.persistence.*;

@Entity
@Table(name = "zones")
public class Zone extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "floorplan_id")
    Floorplan floorplan;
    String name;
    @Enumerated(EnumType.STRING)
    ZoneType zoneType;
    @Column(name = "grid_x")
    int gridX;
    @Column(name = "grid_y")
    int gridY;
    @Column(name = "grid_w")
    int gridW;
    @Column(name = "grid_h")
    int gridH;
    @Column(name = "target_temp_c")
    double targetTempC;

    protected Zone() {}

    Zone(Floorplan floorplan, String name, ZoneType zoneType, int gridX,
            int gridY, int gridW, int gridH, double targetTempC) {
        this.floorplan = floorplan;
        this.name = name;
        this.zoneType = zoneType;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridW = gridW;
        this.gridH = gridH;
        this.targetTempC = targetTempC;
    }
}
