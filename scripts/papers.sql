CREATE TABLE IF NOT EXISTS highso_paper (
    source_paper_id BIGINT NOT NULL PRIMARY KEY,
    category_id BIGINT NOT NULL,
    subject_id BIGINT NOT NULL,
    source_type INT NOT NULL,
    paper_kind ENUM('PAST_PAPER','OTHER') NOT NULL,
    title VARCHAR(512) NOT NULL,
    display_title VARCHAR(512) NULL,
    paper_year SMALLINT UNSIGNED NULL,
    total_score DECIMAL(10,2) NULL,
    reported_question_count INT UNSIGNED NULL,
    source_mock_exam BOOLEAN NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_paper_subject_year (category_id, subject_id, paper_kind, paper_year),
    CONSTRAINT fk_paper_subject FOREIGN KEY (category_id, subject_id)
        REFERENCES highso_subject(category_id, subject_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS highso_paper_question (
    source_paper_id BIGINT NOT NULL,
    source_question_id BIGINT NOT NULL,
    sort_order INT UNSIGNED NULL,
    question_score DECIMAL(10,2) NULL,
    PRIMARY KEY (source_paper_id, source_question_id),
    CONSTRAINT fk_paper_question_paper FOREIGN KEY (source_paper_id)
        REFERENCES highso_paper(source_paper_id),
    CONSTRAINT fk_paper_question_question FOREIGN KEY (source_question_id)
        REFERENCES highso_question(source_question_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Original responses, including account-specific progress, are kept separately
-- from public paper metadata. These snapshots are not an attempt-history table.
CREATE TABLE IF NOT EXISTS highso_paper_list_snapshot (
    content_sha256 CHAR(64) NOT NULL PRIMARY KEY,
    response_json JSON NOT NULL,
    imported_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
