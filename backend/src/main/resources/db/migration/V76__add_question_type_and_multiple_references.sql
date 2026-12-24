ALTER TABLE question
    ADD COLUMN question_type VARCHAR(20) NOT NULL DEFAULT 'OBJECTIVE';

CREATE INDEX idx_question_type ON question(question_type);

CREATE TABLE question_textual_reference (
    question_id BIGINT NOT NULL REFERENCES question(id) ON DELETE CASCADE,
    textual_reference_id BIGINT NOT NULL REFERENCES textual_reference(id) ON DELETE CASCADE,
    display_order INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (question_id, textual_reference_id)
);

CREATE INDEX idx_qtr_question_id ON question_textual_reference(question_id);
CREATE INDEX idx_qtr_ref_id ON question_textual_reference(textual_reference_id);

INSERT INTO question_textual_reference (question_id, textual_reference_id, display_order)
SELECT id, textual_reference_id, 0
FROM question
WHERE textual_reference_id IS NOT NULL
ON CONFLICT DO NOTHING;
