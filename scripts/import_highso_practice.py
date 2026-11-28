"""Import details and link to a section using its answer-card ordering.

Usage: script details.json answer_card.json source_chapter_id
Requires PyMySQL and DB_HOST, DB_USER, DB_PASSWORD, DB_NAME environment variables.
"""
import json
import os
import sys

import pymysql


def read_json(path):
    with open(path, encoding="utf-8") as file:
        result = json.load(file)
    if result.get("code") != 200:
        raise ValueError("Unsuccessful source response")
    return result["data"]


def main():
    details, card = read_json(sys.argv[1]), read_json(sys.argv[2])
    order = {}
    for group in card["examTypeQuestionList"]:
        for item in group["examQuestionAnswerList"]:
            qid = item["examQuestionId"]
            if qid in order:
                raise ValueError("Duplicate answer-card question")
            order[qid] = len(order) + 1
    rows = []
    for item in details:
        q = item["examQuestion"]
        if q["examQuestionId"] != item["examQuestionId"] or q["examQuestionId"] not in order:
            raise ValueError("Question does not match answer card")
        rows.append((q["examQuestionId"], q["subjectId"], q["categoryId"],
                     q["examQuestionType"], q["examQuestionTitle"],
                     json.dumps(q.get("options"), ensure_ascii=False),
                     json.dumps(q.get("answers"), ensure_ascii=False),
                     (item.get("examAnalysis") or {}).get("analysis"),
                     q.get("belongMaterialTitle"), q.get("belongMaterialId"),
                     q.get("difficulty"), json.dumps(item, ensure_ascii=False)))
    if not rows or len({r[0] for r in rows}) != len(rows):
        raise ValueError("Empty or duplicate detail set")
    subject, category = rows[0][1:3]
    if any(r[1:3] != (subject, category) for r in rows):
        raise ValueError("Mixed subjects")
    connection = pymysql.connect(
        host=os.environ["DB_HOST"], port=int(os.getenv("DB_PORT", "3306")),
        user=os.environ["DB_USER"], password=os.environ["DB_PASSWORD"],
        database=os.environ["DB_NAME"], charset="utf8mb4", connect_timeout=10,
        read_timeout=30, write_timeout=30,
    )
    columns = ("source_question_id,subject_id,category_id,question_type,title_html,"
               "options_json,answers_json,analysis_html,material_html,source_material_id,difficulty,raw_json")
    try:
        with connection.cursor() as cursor:
            cursor.execute("""SELECT id,chapter_name FROM highso_chapter
                WHERE category_id=%s AND subject_id=%s AND source_chapter_id=%s AND node_type='SECTION'""",
                (category, subject, sys.argv[3]))
            chapter = cursor.fetchone()
            if chapter is None or chapter[1] != card["title"]:
                raise ValueError("Section does not match answer card")
            updates = ",".join(f"{key}=VALUES({key})" for key in columns.split(",")[1:])
            cursor.executemany(f"INSERT INTO highso_practice_question ({columns}) VALUES "
                               f"({','.join(['%s'] * 12)}) ON DUPLICATE KEY UPDATE {updates}", rows)
            cursor.executemany("""INSERT INTO highso_chapter_question
                (chapter_id,source_question_id,sort_order) VALUES (%s,%s,%s)
                ON DUPLICATE KEY UPDATE sort_order=VALUES(sort_order)""",
                [(chapter[0], r[0], order[r[0]]) for r in rows])
            for row in rows:
                cursor.execute("""SELECT q.raw_json,c.sort_order FROM highso_practice_question q
                    JOIN highso_chapter_question c ON c.source_question_id=q.source_question_id
                    WHERE c.chapter_id=%s AND q.source_question_id=%s""", (chapter[0], row[0]))
                stored = cursor.fetchone()
                if json.loads(stored[0]) != json.loads(row[-1]) or stored[1] != order[row[0]]:
                    raise ValueError("Stored detail or ordering mismatch")
        connection.commit()
        print(f"Committed and verified {len(rows)} practice questions and section links")
    except Exception:
        connection.rollback()
        raise
    finally:
        connection.close()


if __name__ == "__main__":
    main()
