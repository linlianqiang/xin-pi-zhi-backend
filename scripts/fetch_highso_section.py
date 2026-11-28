"""Fetch one section using authorized session and signed URLs from environment.

Usage: script section_id expected_title expected_count output_directory
Environment: HIGHSO_COOKIE, HIGHSO_CARD_URL, HIGHSO_DETAIL_URL,
HIGHSO_RECORD_ID (optional), HIGHSO_SUBJECT_ID, HIGHSO_CATEGORY_ID.
Does not submit answers or import to the database. URLs must target highsostudy.
"""
import json
import os
import sys
import urllib.parse
import urllib.request
from pathlib import Path


def fetch(url, payload):
    parsed = urllib.parse.urlsplit(url)
    if parsed.scheme != "https" or parsed.hostname != "www.highsostudy.cn":
        raise ValueError("Unexpected credential destination")
    headers = {
        "Accept": "application/json",
        "Content-Type": "application/json;charset=UTF-8",
        "Cookie": os.environ["HIGHSO_COOKIE"].encode("utf-8").decode("latin1"),
        "Origin": "https://www.highsostudy.cn",
        "User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/157.0.0.0 Safari/537.36",
        "x-app-info": "haixue_fe-antd-mainsite_web_1.0.0_" + os.environ["HIGHSO_CATEGORY_ID"],
    }
    request = urllib.request.Request(url, headers=headers,
        data=json.dumps(payload, separators=(",", ":")).encode())
    with urllib.request.urlopen(request, timeout=30) as response:
        result = json.load(response)
    if result.get("code") != 200:
        raise RuntimeError(f"Platform code={result.get('code')}: {result.get('msg')}")
    return result


def main():
    section_id, title, expected, output = sys.argv[1:5]
    expected = int(expected)
    base = dict(subjectId=os.environ["HIGHSO_SUBJECT_ID"],
                categoryId=os.environ["HIGHSO_CATEGORY_ID"], stageCode=None,
                businessType=101, businessId=section_id, pdu="HAIXUE", terminalType="WEB")
    card_request = dict(base, questionRanges=[], reportModeFlag=False)
    record = os.getenv("HIGHSO_RECORD_ID")
    if record:
        card_request["recordId"] = record
    card = fetch(os.environ["HIGHSO_CARD_URL"], card_request)
    if card["data"].get("title") != title and record:
        print("Existing record refers to another section; requesting target without recordId", flush=True)
        card_request.pop("recordId")
        card = fetch(os.environ["HIGHSO_CARD_URL"], card_request)
    data = card["data"]
    if data.get("title") != title or data.get("hasNextGroupFlag") is True:
        raise ValueError("Wrong section or incomplete answer-card group")
    ids = []
    for group in data["examTypeQuestionList"]:
        questions = group["examQuestionAnswerList"]
        if group.get("baseExamQuestionNum") != len(questions):
            raise ValueError("Answer-card group count mismatch")
        ids.extend(str(q["examQuestionId"]) for q in questions)
        print(group["typeName"], len(questions), flush=True)
    if len(ids) != expected or len(set(ids)) != expected:
        raise ValueError("Unexpected total or duplicate question ID")
    folder = Path(output)
    folder.mkdir(parents=True, exist_ok=True)
    (folder / f"{section_id}-card.json").write_text(json.dumps(card, ensure_ascii=False), encoding="utf-8")
    details = []
    for start in range(0, len(ids), 20):
        batch = ids[start:start + 20]
        payload = dict(base, recordId=data.get("recordId"), examQuestionIds=batch)
        result = fetch(os.environ["HIGHSO_DETAIL_URL"], payload)
        received = result["data"]
        actual = [str(q["examQuestionId"]) for q in received]
        if set(actual) != set(batch) or len(actual) != len(batch):
            raise ValueError("Returned detail IDs do not match requested batch")
        details.extend(received)
        print(f"Verified details: {len(details)}/{expected}", flush=True)
    (folder / f"{section_id}-details.json").write_text(
        json.dumps({"code": 200, "msg": None, "data": details}, ensure_ascii=False), encoding="utf-8")
    print(f"Saved complete verified section {section_id}", flush=True)


if __name__ == "__main__":
    main()
