ALTER TABLE exam_import_job
    ADD COLUMN IF NOT EXISTS batches_json TEXT,
    ADD COLUMN IF NOT EXISTS answer_key_status VARCHAR(32) NOT NULL DEFAULT 'NONE',
    ADD COLUMN IF NOT EXISTS answer_key_error TEXT,
    ADD COLUMN IF NOT EXISTS user_friendly_error TEXT;
