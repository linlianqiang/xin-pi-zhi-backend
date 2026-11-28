-- Chapter practice tables in the existing xin-pi-zhi database.
CREATE TABLE IF NOT EXISTS highso_chapter (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    subject_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    source_chapter_id VARCHAR(128) NOT NULL,
    parent_id BIGINT UNSIGNED NULL,
    chapter_name VARCHAR(512) NOT NULL,
    sort_order INT NULL,
    raw_json JSON NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_chapter_source (category_id, subject_id, source_chapter_id),
    CONSTRAINT fk_chapter_parent FOREIGN KEY (parent_id) REFERENCES highso_chapter(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS highso_practice_question (
    source_question_id BIGINT NOT NULL PRIMARY KEY,
    subject_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    question_type VARCHAR(64) NOT NULL,
    title_html LONGTEXT NOT NULL,
    options_json JSON NULL,
    answers_json JSON NULL,
    analysis_html LONGTEXT NULL,
    material_html LONGTEXT NULL,
    source_material_id BIGINT NULL,
    difficulty VARCHAR(64) NULL,
    raw_json JSON NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_practice_subject (category_id, subject_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS highso_chapter_question (
    chapter_id BIGINT UNSIGNED NOT NULL,
    source_question_id BIGINT NOT NULL,
    sort_order INT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (chapter_id, source_question_id),
    CONSTRAINT fk_practice_chapter FOREIGN KEY (chapter_id) REFERENCES highso_chapter(id),
    CONSTRAINT fk_practice_question FOREIGN KEY (source_question_id)
        REFERENCES highso_practice_question(source_question_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
