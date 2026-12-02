package com.rigozdev.pichanguinha_fc.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "competitions")
public class Competition {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 40)
	private String provider;

	@Column(name = "external_id", nullable = false, length = 64)
	private String externalId;

	@Column(nullable = false, unique = true, length = 16)
	private String code;

	@Column(nullable = false, length = 120)
	private String name;

	@Column(name = "area_name", nullable = false, length = 80)
	private String areaName;

	@Column(name = "emblem_url", length = 512)
	private String emblemUrl;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Competition() {}

	public Competition(String provider, String externalId, String code, String name, String areaName, String emblemUrl, Instant updatedAt) {
		this.provider = provider;
		this.externalId = externalId;
		this.code = code;
		this.name = name;
		this.areaName = areaName;
		this.emblemUrl = emblemUrl;
		this.updatedAt = updatedAt;
	}

	public Long getId() { return id; }
	public String getProvider() { return provider; }
	public String getExternalId() { return externalId; }
	public String getCode() { return code; }
	public String getName() { return name; }
	public String getAreaName() { return areaName; }
	public String getEmblemUrl() { return emblemUrl; }
	public Instant getUpdatedAt() { return updatedAt; }

	public void updateDetails(String name, String areaName, String emblemUrl, Instant updatedAt) {
		this.name = name;
		this.areaName = areaName;
		this.emblemUrl = emblemUrl;
		this.updatedAt = updatedAt;
	}

	public void adoptProvider(
			String provider,
			String externalId,
			String name,
			String areaName,
			String emblemUrl,
			Instant updatedAt
	) {
		this.provider = provider;
		this.externalId = externalId;
		this.name = name;
		this.areaName = areaName;
		this.emblemUrl = emblemUrl;
		this.updatedAt = updatedAt;
	}
}
