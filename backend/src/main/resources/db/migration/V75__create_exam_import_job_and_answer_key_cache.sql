CREATE TABLE exam_import_job (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT REFERENCES app_user(id) ON DELETE SET NULL,
    test_name VARCHAR(255) NOT NULL,
    year INTEGER NOT NULL,
    origin_id BIGINT REFERENCES origin(id) ON DELETE SET NULL,
    area_id BIGINT REFERENCES area(id) ON DELETE SET NULL,
    description TEXT,
    is_public BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    priority INTEGER NOT NULL DEFAULT 5,
    progress_percent INTEGER NOT NULL DEFAULT 0,
    completed_batches INTEGER NOT NULL DEFAULT 0,
    total_batches INTEGER NOT NULL DEFAULT 0,
    total_pages INTEGER NOT NULL DEFAULT 0,
    extraction_engine VARCHAR(32),
    extraction_model VARCHAR(120),
    fallback_reason TEXT,
    exam_pdf_path TEXT NOT NULL,
    answer_key_pdf_path TEXT,
    exam_file_name VARCHAR(255),
    answer_key_file_name VARCHAR(255),
    fingerprint_json TEXT,
    partial_result_json TEXT,
    answer_key_json TEXT,
    error_message TEXT,
    created_test_id BIGINT REFERENCES test(id) ON DELETE SET NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_exam_import_job_user_status ON exam_import_job(user_id, status);
CREATE INDEX idx_exam_import_job_queue_order ON exam_import_job(status, priority DESC, created_at ASC);

CREATE TABLE answer_key_cache (
    id BIGSERIAL PRIMARY KEY,
    file_hash VARCHAR(64) NOT NULL UNIQUE,
    payload_json TEXT NOT NULL,
    extraction_engine VARCHAR(32),
    extraction_model VARCHAR(120),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
