ALTER TABLE test
    ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN source_file_hash VARCHAR(64),
    ADD COLUMN exam_code VARCHAR(120),
    ADD COLUMN fingerprint_title TEXT,
    ADD COLUMN fingerprint_banca VARCHAR(120),
    ADD COLUMN fingerprint_text_signature TEXT,
    ADD COLUMN source_test_id BIGINT REFERENCES test(id) ON DELETE SET NULL;

CREATE INDEX idx_test_deleted ON test(deleted);
CREATE INDEX idx_test_source_file_hash ON test(source_file_hash);

ALTER TABLE question
    ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX idx_question_deleted ON question(deleted);
