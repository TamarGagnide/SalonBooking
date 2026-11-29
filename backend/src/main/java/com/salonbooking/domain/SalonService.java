package com.salonbooking.domain;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
@Table(name = "services")
public class SalonService {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "name_ka")
    private String nameKa;

    @Column(nullable = false)
    private int durationMinutes;

    @Column(nullable = false)
    private BigDecimal price;

    protected SalonService() {
    }

    public SalonService(String name, int durationMinutes, BigDecimal price) {
        this.name = name;
        this.durationMinutes = durationMinutes;
        this.price = price;
    }

    public SalonService(String name, String nameKa, int durationMinutes, BigDecimal price) {
        this(name, durationMinutes, price);
        this.nameKa = nameKa;
    }

    public void update(String name, String nameKa, int durationMinutes, BigDecimal price) {
        this.name = name;
        this.nameKa = nameKa;
        this.durationMinutes = durationMinutes;
        this.price = price;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getNameKa() {
        return nameKa;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public BigDecimal getPrice() {
        return price;
    }
}
