-- Padroniza e impoe UPPERCASE nos nomes das tabelas area e origin (banca),
-- corrigindo e consolidando registros existentes com seguranca.

DO $$
DECLARE
    rec RECORD;
    dup_id BIGINT;
BEGIN
    -- 1. Consolida eventuais duplicatas case-insensitive em area
    FOR rec IN
        SELECT UPPER(BTRIM(name)) AS norm_name,
               MIN(id) AS keep_id,
               ARRAY_AGG(id ORDER BY id) AS all_ids
        FROM area
        GROUP BY UPPER(BTRIM(name))
        HAVING COUNT(*) > 1
    LOOP
        FOREACH dup_id IN ARRAY rec.all_ids LOOP
            IF dup_id <> rec.keep_id THEN
                UPDATE test SET area_id = rec.keep_id WHERE area_id = dup_id;
                UPDATE question SET area_id = rec.keep_id WHERE area_id = dup_id;
                UPDATE subject SET area_id = rec.keep_id WHERE area_id = dup_id;
                UPDATE flashcard SET area_id = rec.keep_id WHERE area_id = dup_id;
                UPDATE flashcard_session SET area_id = rec.keep_id WHERE area_id = dup_id;
                UPDATE question_session SET area_id = rec.keep_id WHERE area_id = dup_id;
                UPDATE exam_import_job SET area_id = rec.keep_id WHERE area_id = dup_id;
                DELETE FROM area WHERE id = dup_id;
            END IF;
        END LOOP;
    END LOOP;

    UPDATE area
    SET name = UPPER(BTRIM(name))
    WHERE name <> UPPER(BTRIM(name));

    -- 2. Consolida eventuais duplicatas case-insensitive em origin (banca)
    FOR rec IN
        SELECT UPPER(BTRIM(name)) AS norm_name,
               MIN(id) AS keep_id,
               ARRAY_AGG(id ORDER BY id) AS all_ids
        FROM origin
        GROUP BY UPPER(BTRIM(name))
        HAVING COUNT(*) > 1
    LOOP
        FOREACH dup_id IN ARRAY rec.all_ids LOOP
            IF dup_id <> rec.keep_id THEN
                UPDATE test SET origin_id = rec.keep_id WHERE origin_id = dup_id;
                UPDATE question SET origin_id = rec.keep_id WHERE origin_id = dup_id;
                UPDATE question_session SET origin_id = rec.keep_id WHERE origin_id = dup_id;
                UPDATE exam_import_job SET origin_id = rec.keep_id WHERE origin_id = dup_id;
                DELETE FROM origin WHERE id = dup_id;
            END IF;
        END LOOP;
    END LOOP;

    UPDATE origin
    SET name = UPPER(BTRIM(name))
    WHERE name <> UPPER(BTRIM(name));
END $$;

CREATE OR REPLACE FUNCTION enforce_uppercase_name()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.name IS NOT NULL THEN
        NEW.name := UPPER(BTRIM(NEW.name));
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_area_uppercase_name ON area;
CREATE TRIGGER trg_area_uppercase_name
    BEFORE INSERT OR UPDATE OF name ON area
    FOR EACH ROW
    EXECUTE FUNCTION enforce_uppercase_name();

DROP TRIGGER IF EXISTS trg_origin_uppercase_name ON origin;
CREATE TRIGGER trg_origin_uppercase_name
    BEFORE INSERT OR UPDATE OF name ON origin
    FOR EACH ROW
    EXECUTE FUNCTION enforce_uppercase_name();

ALTER TABLE area DROP CONSTRAINT IF EXISTS chk_area_name_uppercase;
ALTER TABLE area ADD CONSTRAINT chk_area_name_uppercase CHECK (name = UPPER(BTRIM(name)));

ALTER TABLE origin DROP CONSTRAINT IF EXISTS chk_origin_name_uppercase;
ALTER TABLE origin ADD CONSTRAINT chk_origin_name_uppercase CHECK (name = UPPER(BTRIM(name)));
