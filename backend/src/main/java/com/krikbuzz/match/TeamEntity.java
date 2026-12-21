package com.krikbuzz.match;

import jakarta.persistence.*;

@Entity
@Table(name = "teams")
public class TeamEntity {
    @Id
    @Column(length = 32)
    private String id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "short_name", nullable = false, length = 8)
    private String shortName;

    @Column(name = "primary_color", nullable = false, length = 16)
    private String primaryColor;

    public TeamEntity() {}

    public String getId() { return id; }
    public String getName() { return name; }
    public String getShortName() { return shortName; }
    public String getPrimaryColor() { return primaryColor; }
}
