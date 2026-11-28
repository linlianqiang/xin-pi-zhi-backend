"""Export existing read-only highso tables to the learning API catalog.
Uses DB_* environment variables or the existing local explorer config.
Unknown question formats remain PREPARING, never guess answers.
"""
import argparse
import importlib.util
import json
from pathlib import Path
from collections import defaultdict


def decoded(value):
    if isinstance(value, str):
        try:
            return json.loads(value)
        except ValueError:
            return value
    return value


def convert(tables):
    out = {key: [] for key in ('category', 'subject', 'chapter', 'question', 'paper')}
    categories = {}
    for row in tables.get('highso_subject', []):
        cid, sid = str(row['category_id']), str(row['subject_id'])
        categories[cid] = dict(id=cid, name=row.get('category_name'), availability='AVAILABLE')
        out['subject'].append(dict(id=f'{cid}:{sid}', categoryId=cid, subjectId=sid,
                                  name=row.get('subject_name'), shortName=row.get('subject_short_name'),
                                  sortOrder=row.get('sort_order'), availability='AVAILABLE'))
    out['category'] = list(categories.values())
    for row in tables.get('highso_chapter', []):
        content = row.get('knowledge_html') or ''
        out['chapter'].append(dict(id=str(row['id']), categoryId=str(row['category_id']),
            subjectId=str(row['subject_id']), parentId=str(row['parent_id']) if row.get('parent_id') else None,
            name=row['chapter_name'], title=row['chapter_name'], nodeType=row.get('node_type') or 'UNKNOWN',
            sortOrder=row.get('sort_order'), contentHtml=content, hasContent=bool(content),
            childrenComplete=bool(row.get('children_complete')), availability='AVAILABLE' if content else 'PREPARING'))
    chapters = defaultdict(list)
    for r in tables.get('highso_chapter_question', []):
        chapters[str(r['source_question_id'])].append(str(r['chapter_id']))
    known = {}
    for table, prefix in [('highso_practice_question', 'practice'), ('highso_question', 'paper')]:
        for r in tables.get(table, []):
            kind = {'SINGLE_CHOICE': 'SINGLE', 'MULTIPLE_CHOICE': 'MULTIPLE', 'JUDGE': 'TRUE_FALSE',
                    'SUBJECTIVE': 'SUBJECTIVE'}.get(r['question_type'], 'UNKNOWN')
            options, answer_keys = [], []
            raw_options = decoded(r.get('options_json'))
            if isinstance(raw_options, list):
                for opt in raw_options:
                    if isinstance(opt, dict):
                        options.append(dict(key=str(opt.get('optionName') or opt.get('optionId') or ''),
                                            textHtml=opt.get('optionContent') or opt.get('content') or ''))
            raw_answers = decoded(r.get('answers_json'))
            if isinstance(raw_answers, list) and all(isinstance(a, str) for a in raw_answers):
                answer_keys = raw_answers
            keys = {o['key'] for o in options}
            valid = (kind in ('SINGLE', 'MULTIPLE', 'TRUE_FALSE') and bool(answer_keys)
                     and set(answer_keys) <= keys and '' not in keys and len(keys) == len(options)
                     and (kind == 'MULTIPLE' or len(set(answer_keys)) == 1))
            if kind == 'TRUE_FALSE' and keys != {'T', 'F'}:
                valid = False
            qid = f"{prefix}:{r['source_question_id']}"
            question = dict(id=qid, categoryId=str(r['category_id']), subjectId=str(r['subject_id']),
                type=kind, titleHtml=r['title_html'], options=options, correctOptions=answer_keys,
                analysisHtml=r.get('analysis_html') or '', materialHtml=r.get('material_html') or '',
                difficulty=r.get('difficulty'), chapterIds=chapters[str(r['source_question_id'])] if prefix == 'practice' else [],
                knowledgeNodes=[], availability='AVAILABLE' if valid else 'PREPARING', score=1)
            out['question'].append(question)
            known[qid] = question
    links = defaultdict(list)
    for r in tables.get('highso_paper_question', []):
        links[str(r['source_paper_id'])].append(r)
    for r in tables.get('highso_paper', []):
        pid = str(r['source_paper_id'])
        rows = sorted(links[pid], key=lambda a: (a.get('sort_order') or 0, a['source_question_id']))
        ids = [f"paper:{a['source_question_id']}" for a in rows]
        # Publication requires verified score and timing; source OTHER is not MOCK.
        out['paper'].append(dict(id=pid, categoryId=str(r['category_id']), subjectId=str(r['subject_id']),
            title=r.get('display_title') or r['title'], kind=r['paper_kind'], year=r.get('paper_year'),
            questionCount=len(ids), questionIds=ids, totalScore=str(r['total_score']) if r.get('total_score') else None,
            durationSeconds=None, availability='PREPARING',
            questionScores={f"paper:{a['source_question_id']}": float(a['question_score']) if a.get('question_score') is not None else None for a in rows}))
    return out


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--snapshot', help='existing explorer JSON snapshot, otherwise query source DB read-only')
    parser.add_argument('--output', required=True)
    args = parser.parse_args()
    if args.snapshot:
        source = json.loads(Path(args.snapshot).read_text())
    else:
        path = Path(__file__).resolve().parents[1] / 'tools/data-explorer/server.py'
        spec = importlib.util.spec_from_file_location('explorer', path)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        source = module.snapshot()
    catalog = convert(source['tables'])
    destination = Path(args.output)
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(catalog, ensure_ascii=False, indent=2, default=str))
    print({k: len(v) for k, v in catalog.items()})
    print('Available questions:', sum(q['availability'] == 'AVAILABLE' for q in catalog['question']))


if __name__ == '__main__':
    main()
