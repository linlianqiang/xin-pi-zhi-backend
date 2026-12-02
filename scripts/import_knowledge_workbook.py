"""Import workbook content into matched new-edition sections; never fuzzy-match titles.
Requires openpyxl. Leaves the workbook and unrelated catalog fields unchanged.
"""
import argparse, collections, hashlib, html, json, re
from pathlib import Path
import openpyxl

def norm(value):
    return re.sub(r'\s+', '', value.replace('【新】', '')).replace('（', '(').replace('）', ')')

def build(source, catalog, image_base_url=None):
    workbook = openpyxl.load_workbook(source, read_only=True, data_only=True)
    def records(sheet):
        rows = iter(workbook[sheet].values)
        headers = next(rows)
        return [dict(zip(headers, row)) for row in rows if any(v is not None for v in row)]
    points = records('知识点总表'); blocks = records('内容块明细')
    nodes = {n['id']: n for n in catalog['chapter']}
    def path(node):
        result = [node['name']]
        while node['parentId']:
            node = nodes[node['parentId']]; result.insert(0, node['name'])
        return result
    targets = {}
    for node in nodes.values():
        names = path(node)
        if node['nodeType'] == 'SECTION' and names[0].startswith('【新】') and node['subjectId'] == '100000743':
            key = tuple(map(norm, names))
            if key in targets: raise ValueError('Ambiguous section')
            targets[key] = node
    by_point = collections.defaultdict(list)
    for block in blocks: by_point[block['point_id']].append(block)
    if len({p['point_id'] for p in points}) != len(points): raise ValueError('Duplicate point ID')
    if set(by_point) - {p['point_id'] for p in points}: raise ValueError('Orphan content')
    grouped = collections.defaultdict(list)
    for point in points:
        key = tuple(norm(point[k]) for k in ('篇','章','节'))
        if key not in targets: raise ValueError(f'Unmatched section: {key}')
        grouped[targets[key]['id']].append(point)
    updates = []; missing = []
    for identifier, rows in grouped.items():
        fragments = []
        for point in sorted(rows, key=lambda p: (p['sort_no'], p['point_id'])):
            fragments.append('<p><strong>'+html.escape(str(point['逻辑分组'] or ''))+' · '+html.escape(str(point['知识点标题'] or ''))+'</strong></p>')
            for block in sorted(by_point[point['point_id']], key=lambda b: b['sort_no']):
                if block['content_type'] == 'text':
                    fragments.append('<p>'+html.escape(str(block['content_text'] or '')).replace('\\n','\n').replace('\n','<br>')+'</p>')
                elif block['content_type'] == 'image':
                    missing.append(dict(sectionId=identifier,pointId=point['point_id'],file=block['image_file']))
                    if image_base_url:
                        fragments.append('<p><img src="'+html.escape(image_base_url.rstrip('/')+'/'+str(block['image_file']), quote=True)+'" alt="'+html.escape(str(block['image_file']), quote=True)+'"></p>')
                    else:
                        fragments.append('<p>[图片待补：'+html.escape(str(block['image_file']))+']</p>')
                else: raise ValueError('Unknown content type')
        updates.append(dict(id=identifier,contentHtml='\n'.join(fragments),hasContent=True,availability='AVAILABLE',knowledgeSource=dict(file=Path(source).name,sha256=hashlib.sha256(Path(source).read_bytes()).hexdigest(),pointIds=[p['point_id'] for p in rows])))
    workbook.close()
    return updates, dict(points=len(points),blocks=len(blocks),sections=len(updates),missingImages=missing)

if __name__ == '__main__':
    p=argparse.ArgumentParser();p.add_argument('workbook');p.add_argument('--catalog',default='data/catalog.local.json');p.add_argument('--output',required=True);p.add_argument('--image-base-url');a=p.parse_args()
    catalog=json.loads(Path(a.catalog).read_text());updates,report=build(a.workbook,catalog,a.image_base_url)
    out=Path(a.output);out.mkdir(parents=True,exist_ok=True)
    (out/'updates.json').write_text(json.dumps(updates,ensure_ascii=False,indent=2))
    (out/'report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    print({k:v for k,v in report.items() if k!='missingImages'},'missingImages',len(report['missingImages']))
