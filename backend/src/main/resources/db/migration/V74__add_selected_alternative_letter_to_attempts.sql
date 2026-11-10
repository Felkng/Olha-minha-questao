ALTER TABLE question_attempt ADD COLUMN IF NOT EXISTS selected_alternative_letter VARCHAR(10);

-- Backfill selected_alternative_letter for all existing question attempts that have a selected alternative
UPDATE question_attempt qa
SET selected_alternative_letter = a.identifier
FROM alternative a
WHERE qa.selected_alternative_id = a.id
  AND qa.selected_alternative_letter IS NULL;

ALTER TABLE test_session_item ADD COLUMN IF NOT EXISTS selected_alternative_letter VARCHAR(10);

-- Backfill selected_alternative_letter for all existing test session items that have a selected alternative
UPDATE test_session_item tsi
SET selected_alternative_letter = a.identifier
FROM alternative a
WHERE tsi.selected_alternative_id = a.id
  AND tsi.selected_alternative_letter IS NULL;

ALTER TABLE question_session_item ADD COLUMN IF NOT EXISTS selected_alternative_letter VARCHAR(10);

-- Backfill selected_alternative_letter for all existing question session items that have a selected alternative
UPDATE question_session_item qsi
SET selected_alternative_letter = a.identifier
FROM alternative a
WHERE qsi.selected_alternative_id = a.id
  AND qsi.selected_alternative_letter IS NULL;
