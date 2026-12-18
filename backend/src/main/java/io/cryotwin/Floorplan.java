package io.cryotwin;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "floorplans")
public class Floorplan extends BaseEntity {
    String name;
    int widthCols;
    int heightRows;
    boolean isSandbox;
    Instant createdAt;

    protected Floorplan() {}

    Floorplan(String name, int widthCols, int heightRows, boolean isSandbox,
            Instant createdAt) {
        this.name = name;
        this.widthCols = widthCols;
        this.heightRows = heightRows;
        this.isSandbox = isSandbox;
        this.createdAt = createdAt;
    }
}
