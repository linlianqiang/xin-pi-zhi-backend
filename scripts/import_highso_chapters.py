"""Import directory JSON with explicit category_id and subject_id arguments.

Requires PyMySQL and DB_HOST, DB_USER, DB_PASSWORD, DB_NAME environment variables.
Only imports metadata; source question totals are not imported question counts.
"""
import json
import os
import sys

import pymysql


def main():
    with open(sys.argv[1], encoding="utf-8") as file:
        response = json.load(file)
    category, subject = int(sys.argv[2]), int(sys.argv[3])
    if response.get("code") != 200:
        raise ValueError("Unsuccessful response")
    rows, seen = [], set()
    kinds = ("PART", "CHAPTER", "SECTION", "KNOWLEDGE_POINT")

    def walk(node, parent, depth, order):
        source_id = str(node["id"])
        if source_id in seen or node["id"] is None or depth >= len(kinds):
            raise ValueError("Duplicate ID or unsupported hierarchy")
        seen.add(source_id)
        if node.get("categoryId") not in (None, category) or node.get("subjectId") not in (None, subject):
            raise ValueError("Import context conflicts with source")
        if parent is not None and str(node["parentId"]) != parent:
            raise ValueError("Source parent mismatch")
        total = (node.get("examSummery") or {}).get("totalCount")
        if total is not None and (not isinstance(total, int) or total < 0):
            raise ValueError("Invalid source question count")
        rows.append((source_id, parent, node["name"], kinds[depth], order,
                     total, json.dumps(node, ensure_ascii=False)))
        for index, child in enumerate(node.get("children") or [], 1):
            walk(child, source_id, depth + 1, index)

    for index, node in enumerate(response["data"]["children"], 1):
        walk(node, None, 0, index)
    connection = pymysql.connect(
        host=os.environ["DB_HOST"], port=int(os.getenv("DB_PORT", "3306")),
        user=os.environ["DB_USER"], password=os.environ["DB_PASSWORD"],
        database=os.environ["DB_NAME"], charset="utf8mb4", connect_timeout=10,
        read_timeout=60, write_timeout=60,
    )
    try:
        with connection.cursor() as cursor:
            cursor.execute("SELECT subject_name FROM highso_subject WHERE category_id=%s AND subject_id=%s", (category, subject))
            if not cursor.fetchone():
                raise ValueError("Import subject does not exist")
            mapping = {}
            for source_id, parent, name, kind, order, total, raw in rows:
                parent_id = mapping[parent] if parent else None
                cursor.execute("""INSERT INTO highso_chapter
                    (category_id,subject_id,source_chapter_id,parent_id,chapter_name,
                     node_type,sort_order,reported_question_count,raw_json,source_synced_at)
                    VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,NOW())
                    ON DUPLICATE KEY UPDATE parent_id=VALUES(parent_id),
                    chapter_name=VALUES(chapter_name),node_type=VALUES(node_type),
                    sort_order=VALUES(sort_order),reported_question_count=VALUES(reported_question_count),
                    raw_json=VALUES(raw_json),source_synced_at=NOW()""",
                    (category, subject, source_id, parent_id, name, kind, order, total, raw))
                cursor.execute("""SELECT id,parent_id,chapter_name,node_type,sort_order,
                    reported_question_count,raw_json FROM highso_chapter
                    WHERE category_id=%s AND subject_id=%s AND source_chapter_id=%s""",
                    (category, subject, source_id))
                stored = cursor.fetchone()
                if stored[1:6] != (parent_id, name, kind, order, total) or json.loads(stored[6]) != json.loads(raw):
                    raise ValueError("Stored node verification failed")
                mapping[source_id] = stored[0]
        connection.commit()
        print(f"Committed and verified {len(rows)} directory nodes")
    except Exception:
        connection.rollback()
        raise
    finally:
        connection.close()


if __name__ == "__main__":
    main()
