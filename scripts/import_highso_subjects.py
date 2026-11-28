"""Import header response: script response.json category_id category_name.

Category context is explicit because the platform can return null categoryId.
Requires PyMySQL, DB_HOST, DB_USER, DB_PASSWORD, DB_NAME; optional DB_PORT.
Apply subject_metadata.sql first.
"""
import json
import os
import sys

import pymysql


def main():
    with open(sys.argv[1], encoding="utf-8") as source:
        response = json.load(source)
    category_id, category_name = int(sys.argv[2]), sys.argv[3]
    if response.get("code") != 200:
        raise ValueError("Unsuccessful header response")
    rows = []
    for subject in response["data"]["subjects"]:
        if subject.get("categoryId") not in (None, category_id):
            raise ValueError("Category conflicts with import context")
        rows.append((category_id, subject["id"], category_name,
                     subject["subjectName"], subject.get("subjectShortName"),
                     subject.get("sequence"), json.dumps(subject, ensure_ascii=False)))
    connection = pymysql.connect(
        host=os.environ["DB_HOST"], port=int(os.getenv("DB_PORT", "3306")),
        user=os.environ["DB_USER"], password=os.environ["DB_PASSWORD"],
        database=os.environ["DB_NAME"], charset="utf8mb4", connect_timeout=10,
        read_timeout=30, write_timeout=30,
    )
    try:
        with connection.cursor() as cursor:
            cursor.executemany("""INSERT INTO highso_subject
                (category_id,subject_id,category_name,subject_name,subject_short_name,sort_order,raw_json)
                VALUES (%s,%s,%s,%s,%s,%s,%s)
                ON DUPLICATE KEY UPDATE category_name=VALUES(category_name),
                subject_name=VALUES(subject_name),subject_short_name=VALUES(subject_short_name),
                sort_order=VALUES(sort_order),raw_json=VALUES(raw_json)""", rows)
            for row in rows:
                cursor.execute("""SELECT category_id,subject_id,category_name,subject_name,
                    subject_short_name,sort_order,raw_json FROM highso_subject
                    WHERE category_id=%s AND subject_id=%s""", row[:2])
                stored = cursor.fetchone()
                if stored[:6] != row[:6] or json.loads(stored[6]) != json.loads(row[6]):
                    raise ValueError("Stored subject verification failed")
        connection.commit()
        print(f"Committed and verified {len(rows)} subjects")
    except Exception:
        connection.rollback()
        raise
    finally:
        connection.close()


if __name__ == "__main__":
    main()
