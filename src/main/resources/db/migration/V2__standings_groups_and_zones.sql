ALTER TABLE standings ADD COLUMN group_name VARCHAR(64);
ALTER TABLE standings ADD COLUMN group_order INTEGER NOT NULL DEFAULT 0;
ALTER TABLE standings ADD COLUMN zone_code VARCHAR(32);
ALTER TABLE standings ADD COLUMN zone_label VARCHAR(120);

CREATE INDEX idx_standings_season_group_position
    ON standings(season_id, group_order, position);
