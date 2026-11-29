package com.salonbooking.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "stylists")
public class Stylist {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "name_ka")
    private String nameKa;

    @Column(name = "account_id")
    private Long accountId;

    protected Stylist() {
    }

    public Stylist(String name) {
        this.name = name;
    }

    public Stylist(String name, String nameKa) {
        this.name = name;
        this.nameKa = nameKa;
    }

    public void update(String name, String nameKa) {
        this.name = name;
        this.nameKa = nameKa;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Long getAccountId() {
        return accountId;
    }

    public void linkAccount(Long customerId) {
        this.accountId = customerId;
    }

    public String getNameKa() {
        return nameKa;
    }
}
