package com.rigozdev.pichanguinha_fc.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "teams")
public class Team {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 40)
	private String provider;

	@Column(name = "external_id", nullable = false, length = 64)
	private String externalId;

	@Column(nullable = false, length = 120)
	private String name;

	@Column(name = "short_name", nullable = false, length = 80)
	private String shortName;

	@Column(length = 10)
	private String tla;

	@Column(name = "crest_url", length = 512)
	private String crestUrl;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Team() {}

	public Team(String provider, String externalId, String name, String shortName, String tla, String crestUrl, Instant updatedAt) {
		this.provider = provider;
		this.externalId = externalId;
		this.name = name;
		this.shortName = shortName;
		this.tla = tla;
		this.crestUrl = crestUrl;
		this.updatedAt = updatedAt;
	}

	public Long getId() { return id; }
	public String getProvider() { return provider; }
	public String getExternalId() { return externalId; }
	public String getName() { return name; }
	public String getShortName() { return shortName; }
	public String getTla() { return tla; }
	public String getCrestUrl() { return crestUrl; }
	public Instant getUpdatedAt() { return updatedAt; }

	public void updateDetails(String name, String shortName, String tla, String crestUrl, Instant updatedAt) {
		this.name = name;
		this.shortName = shortName;
		this.tla = tla;
		this.crestUrl = crestUrl;
		this.updatedAt = updatedAt;
	}
}
