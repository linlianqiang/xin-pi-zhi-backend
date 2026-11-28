"""Local read-only explorer. Uses the same DB_* variables as import scripts."""
import json
import os
from pathlib import Path
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

ROOT = Path(__file__).resolve().parent
CONFIG = ROOT / 'db.local.json'
if CONFIG.exists():
    for key, value in json.loads(CONFIG.read_text(encoding='utf-8')).items():
        if key in ('DB_HOST', 'DB_PORT', 'DB_USER', 'DB_PASSWORD', 'DB_NAME'):
            os.environ.setdefault(key, str(value))

def snapshot():
    import pymysql
    connection = pymysql.connect(host=os.environ['DB_HOST'], port=int(os.getenv('DB_PORT', '3306')), user=os.environ['DB_USER'], password=os.environ['DB_PASSWORD'], database=os.environ['DB_NAME'], charset='utf8mb4', cursorclass=pymysql.cursors.DictCursor, connect_timeout=10, read_timeout=60)
    try:
        with connection.cursor() as c:
            c.execute('SET TRANSACTION READ ONLY')
            c.execute('START TRANSACTION WITH CONSISTENT SNAPSHOT')
            c.execute('SELECT TABLE_NAME, TABLE_TYPE FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()')
            tables = c.fetchall()
            result = {'tables': {}, 'schema': {}, 'relations': []}
            for t in tables:
                name = t['TABLE_NAME']
                c.execute('SELECT COLUMN_NAME, COLUMN_TYPE, COLUMN_KEY, COLUMN_COMMENT FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=%s ORDER BY ORDINAL_POSITION', (name,))
                result['schema'][name] = {'type': t['TABLE_TYPE'], 'columns': c.fetchall()}
                # Only expose imported question-bank content, never account/raw snapshots.
                if name in ('highso_subject','highso_chapter','highso_question','highso_practice_question','highso_chapter_question','highso_paper','highso_paper_question'):
                    cols = [x['COLUMN_NAME'] for x in result['schema'][name]['columns'] if x['COLUMN_NAME'] != 'raw_json']
                    c.execute('SELECT '+','.join('`'+x.replace('`','``')+'`' for x in cols)+' FROM `'+name+'`')
                    result['tables'][name] = c.fetchall()
            c.execute('SELECT TABLE_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA=DATABASE() AND REFERENCED_TABLE_NAME IS NOT NULL')
            result['relations'] = c.fetchall()
            return result
    finally:
        connection.close()

class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(ROOT), **kwargs)
    def do_HEAD(self):
        if self.path in ('/', '/index.html'):
            super().do_HEAD()
        else:
            self.send_error(404)

    def do_GET(self):
        if self.path == '/api/data':
            try:
                body = json.dumps(snapshot(), ensure_ascii=False, default=str).encode()
                self.send_response(200)
            except Exception:
                body = json.dumps({'error':'读取数据库失败，请检查服务端 DB_* 环境变量、PyMySQL 和数据库连接。'}, ensure_ascii=False).encode()
                self.send_response(503)
            self.send_header('Content-Type', 'application/json; charset=utf-8')
            self.send_header('Cache-Control', 'no-store')
            self.end_headers()
            self.wfile.write(body)
        elif self.path in ('/', '/index.html'):
            super().do_GET()
        else:
            self.send_error(404)

if __name__ == '__main__':
    port = int(os.getenv('EXPLORER_PORT', '8090'))
    print(f'数据浏览器：http://localhost:{port}', flush=True)
    ThreadingHTTPServer(('127.0.0.1', port), Handler).serve_forever()
