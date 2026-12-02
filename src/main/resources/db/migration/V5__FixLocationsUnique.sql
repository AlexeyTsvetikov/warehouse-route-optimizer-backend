ALTER TABLE locations DROP CONSTRAINT IF EXISTS locations_code_key;
CREATE UNIQUE INDEX ux_locations_code_lower ON locations (lower(code));