ALTER TABLE question_attempt
    ADD COLUMN IF NOT EXISTS discursive_answer TEXT,
    ADD COLUMN IF NOT EXISTS discursive_score INTEGER,
    ADD COLUMN IF NOT EXISTS discursive_feedback_json TEXT;

ALTER TABLE test_session_item
    ADD COLUMN IF NOT EXISTS discursive_answer TEXT;
