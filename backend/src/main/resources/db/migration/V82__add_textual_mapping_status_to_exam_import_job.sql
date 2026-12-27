ALTER TABLE exam_import_job
    ADD COLUMN IF NOT EXISTS textual_mapping_status VARCHAR(32) NOT NULL DEFAULT 'NONE',
    ADD COLUMN IF NOT EXISTS textual_mapping_error TEXT;
