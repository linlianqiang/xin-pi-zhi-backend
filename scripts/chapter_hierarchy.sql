-- Run once after chapter_practice.sql. Unknown source values remain NULL.
ALTER TABLE highso_chapter
    ADD COLUMN node_type ENUM('PART','CHAPTER','SECTION','KNOWLEDGE_POINT') NULL
        COMMENT '篇、章、节、知识点；待源数据确认后填写',
    ADD COLUMN knowledge_html LONGTEXT NULL COMMENT '平台提供的知识介绍',
    ADD COLUMN reported_child_count INT UNSIGNED NULL COMMENT '平台显示的直接子节点数',
    ADD COLUMN reported_question_count INT UNSIGNED NULL COMMENT '平台显示的题量',
    ADD COLUMN children_complete BOOLEAN NOT NULL DEFAULT FALSE
        COMMENT '是否已核验直接子节点完整',
    ADD COLUMN source_synced_at DATETIME NULL,
    ADD KEY idx_chapter_type (category_id, subject_id, node_type);

CREATE TABLE IF NOT EXISTS highso_subject (
    category_id BIGINT NOT NULL,
    subject_id BIGINT NOT NULL,
    category_name VARCHAR(255) NULL,
    subject_name VARCHAR(255) NULL,
    raw_json JSON NULL,
    PRIMARY KEY (category_id, subject_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Counts below describe imported data, not the unverified platform totals.
CREATE VIEW highso_chapter_stats AS
SELECT c.id, c.parent_id, c.category_id, c.subject_id, c.source_chapter_id,
       c.chapter_name, c.node_type, c.sort_order, c.knowledge_html,
       c.reported_child_count, c.reported_question_count, c.children_complete,
       COALESCE(n.child_count, 0) AS imported_child_count,
       COALESCE(n.chapter_count, 0) AS imported_direct_chapter_count,
       COALESCE(n.section_count, 0) AS imported_direct_section_count,
       COALESCE(q.question_count, 0) AS imported_direct_question_count
FROM highso_chapter c
LEFT JOIN (
    SELECT parent_id, COUNT(*) AS child_count,
           SUM(node_type = 'CHAPTER') AS chapter_count,
           SUM(node_type = 'SECTION') AS section_count
    FROM highso_chapter GROUP BY parent_id
) n ON n.parent_id = c.id
LEFT JOIN (
    SELECT chapter_id, COUNT(*) AS question_count
    FROM highso_chapter_question GROUP BY chapter_id
) q ON q.chapter_id = c.id;
