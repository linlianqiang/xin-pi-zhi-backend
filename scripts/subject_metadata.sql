-- Run once after chapter_hierarchy.sql.
ALTER TABLE highso_subject
    ADD COLUMN subject_short_name VARCHAR(255) NULL,
    ADD COLUMN sort_order INT NULL;
