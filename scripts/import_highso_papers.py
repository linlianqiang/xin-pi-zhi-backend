"""Import paper-list response; requires PyMySQL and DB_* environment variables.

Usage: python import_highso_papers.py response.json
Apply papers.sql first. Missing fields stay NULL; no questions are fabricated.
"""
import hashlib
import json
import os
import sys
from decimal import Decimal

import pymysql


def main():
    with open(sys.argv[1], encoding="utf-8") as source:
        response = json.load(source)
    if response.get("code") != 200 or not isinstance(response.get("data"), list):
        raise ValueError("Expected successful paper-list response")
    rows, seen = [], set()
    for paper in response["data"]:
        pid = paper["paperId"]
        if pid in seen:
            raise ValueError("Duplicate paper ID in source")
        seen.add(pid)
        # Classification is supported by both source type and this list's titles.
        kind = "PAST_PAPER" if paper["type"] == 1023 and "真题" in paper["title"] else "OTHER"
        score = Decimal(str(paper["score"])) if paper.get("score") is not None else None
        rows.append((pid, paper["categoryId"], paper["subjectId"], paper["type"],
                     kind, paper["title"], paper.get("displayTitle"), paper.get("year"),
                     score, paper.get("questionCount"), paper.get("mockExam")))
    raw = json.dumps(response, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    digest = hashlib.sha256(raw.encode()).hexdigest()
    connection = pymysql.connect(
        host=os.environ["DB_HOST"], port=int(os.getenv("DB_PORT", "3306")),
        user=os.environ["DB_USER"], password=os.environ["DB_PASSWORD"],
        database=os.environ["DB_NAME"], charset="utf8mb4", connect_timeout=10,
        read_timeout=30, write_timeout=30,
    )
    columns = ("source_paper_id,category_id,subject_id,source_type,paper_kind,title,"
               "display_title,paper_year,total_score,reported_question_count,source_mock_exam")
    updates = ",".join(f"{name}=VALUES({name})" for name in columns.split(",")[1:])
    try:
        with connection.cursor() as cursor:
            cursor.executemany(f"INSERT INTO highso_paper ({columns}) VALUES "
                               f"({','.join(['%s'] * 11)}) ON DUPLICATE KEY UPDATE {updates}", rows)
            cursor.execute("""INSERT INTO highso_paper_list_snapshot (content_sha256,response_json)
                VALUES (%s,%s) ON DUPLICATE KEY UPDATE content_sha256=VALUES(content_sha256)""",
                (digest, raw))
            for row in rows:
                cursor.execute(f"SELECT {columns} FROM highso_paper WHERE source_paper_id=%s", (row[0],))
                if cursor.fetchone() != row:
                    raise ValueError("Stored paper verification failed")
            cursor.execute("SELECT response_json FROM highso_paper_list_snapshot WHERE content_sha256=%s", (digest,))
            if json.loads(cursor.fetchone()[0]) != response:
                raise ValueError("Stored snapshot verification failed")
        connection.commit()
        print(f"Committed and verified {len(rows)} papers and original snapshot")
    except Exception:
        connection.rollback()
        raise
    finally:
        connection.close()


if __name__ == "__main__":
    main()
