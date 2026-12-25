-- Optional MySQL catalog for QDATA_AI_CATALOG_ENABLED. No grants by default.
CREATE TABLE IF NOT EXISTS ai_analysis_dataset (
    id BIGINT PRIMARY KEY,
    project_id BIGINT NOT NULL,
    datasource_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    definition JSON NOT NULL,
    valid_flag TINYINT NOT NULL DEFAULT 0,
    KEY idx_analysis_project(project_id,datasource_id)
);
CREATE TABLE IF NOT EXISTS ai_analysis_role (
    dataset_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (dataset_id,role_id)
);
