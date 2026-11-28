"""Import a captured listV2 JSON response. Requires PyMySQL and DB_* env vars."""
import json
import os
import sys

import pymysql


def main():
    with open(sys.argv[1], encoding="utf-8") as source:
        response = json.load(source)
    if response.get("code") != 200 or not isinstance(response.get("data"), list):
        raise ValueError("Expected successful listV2 response")
    rows = []
    for item in response["data"]:
        q = item["examQuestion"]
        if item["examQuestionId"] != q["examQuestionId"]:
            raise ValueError("Question ID mismatch")
        rows.append((q["examQuestionId"], q["subjectId"], q["categoryId"],
                     q.get("pastPaperNo"), q["examQuestionType"], q["examQuestionTitle"],
                     json.dumps(q.get("options"), ensure_ascii=False),
                     json.dumps(q.get("answers"), ensure_ascii=False),
                     (item.get("examAnalysis") or {}).get("analysis"),
                     json.dumps(item, ensure_ascii=False)))
    connection = pymysql.connect(
        host=os.environ["DB_HOST"], port=int(os.getenv("DB_PORT", "3306")),
        user=os.environ["DB_USER"], password=os.environ["DB_PASSWORD"],
        database=os.environ["DB_NAME"], charset="utf8mb4", connect_timeout=10,
        read_timeout=30, write_timeout=30,
    )
    try:
        with connection.cursor() as cursor:
            cursor.execute("""CREATE TABLE IF NOT EXISTS highso_question (
                source_question_id BIGINT PRIMARY KEY,
                subject_id BIGINT NOT NULL,
                category_id BIGINT NOT NULL,
                paper_year VARCHAR(32),
                question_type VARCHAR(64) NOT NULL,
                title_html LONGTEXT NOT NULL,
                options_json JSON,
                answers_json JSON,
                analysis_html LONGTEXT,
                raw_json JSON NOT NULL,
                imported_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4""")
            cursor.executemany("""INSERT INTO highso_question
                (source_question_id, subject_id, category_id, paper_year, question_type,
                 title_html, options_json, answers_json, analysis_html, raw_json)
                VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
                ON DUPLICATE KEY UPDATE subject_id=VALUES(subject_id),
                 category_id=VALUES(category_id), paper_year=VALUES(paper_year),
                 question_type=VALUES(question_type), title_html=VALUES(title_html),
                 options_json=VALUES(options_json), answers_json=VALUES(answers_json),
                 analysis_html=VALUES(analysis_html), raw_json=VALUES(raw_json)""", rows)
            for row in rows:
                cursor.execute("SELECT raw_json FROM highso_question WHERE source_question_id=%s", (row[0],))
                if json.loads(cursor.fetchone()[0]) != json.loads(row[-1]):
                    raise ValueError("Stored question verification failed")
        connection.commit()
        print(f"Committed and verified {len(rows)} questions")
    except Exception:
        connection.rollback()
        raise
    finally:
        connection.close()


if __name__ == "__main__":
    main()
