"""Product observations and official catalog snapshots, isolated by retailer."""
import catalog
import live_lookup
import daily_stats
import argparse
from contextlib import contextmanager
import csv
import hashlib
import json
import logging
import pathlib
import re
import sqlite3
import time
import threading
import unicodedata
from datetime import datetime, timezone

CHAINS = {'auchan', 'lenta', 'magnit', 'perekrestok', 'pyaterochka'}
MAX_BODY = 65536


@contextmanager
def connect(path):
    db = sqlite3.connect(path, timeout=10)
    try:
        with db:
            yield db
    finally:
        db.close()


def initialize(path):
    with connect(path) as db:
        db.execute('PRAGMA journal_mode=WAL')
        catalog.initialize(db)
        daily_stats.initialize(db)
        db.execute('CREATE TABLE IF NOT EXISTS retry_catalog(key TEXT PRIMARY KEY, due INTEGER NOT NULL)')
        db.execute('''CREATE TABLE IF NOT EXISTS observations (
          key TEXT PRIMARY KEY, chain TEXT NOT NULL, name TEXT NOT NULL,
          product_id TEXT NOT NULL, barcode TEXT NOT NULL,
          first_seen TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'unverified')''')


def validate(value):
    if not isinstance(value, dict) or set(value) != {'chain', 'consent_version', 'products'}:
        raise ValueError('invalid_fields')
    if type(value['chain']) is not str or value['chain'] not in CHAINS:
        raise ValueError('invalid_chain')
    if type(value['consent_version']) is not int or value['consent_version'] not in (1, 2, 3, 4):
        raise ValueError('consent_required')
    items = value['products']
    if not isinstance(items, list) or not 1 <= len(items) <= 100:
        raise ValueError('invalid_batch')
    rows = {}
    for item in items:
        if not isinstance(item, dict) or not {'name'} <= item.keys() or item.keys() - {'name', 'product_id', 'barcode'}:
            raise ValueError('invalid_product_fields')
        name = item['name']
        if not isinstance(name, str) or not 2 <= len(name.strip()) <= 300 or any(unicodedata.category(c).startswith('C') for c in name):
            raise ValueError('invalid_name')
        if '@' in name or re.search(r'https?://|\+\d[\d ()-]{8,}', name, re.I):
            raise ValueError('invalid_name')
        name = ' '.join(unicodedata.normalize('NFKC', name).split())
        pid, barcode = item.get('product_id', ''), item.get('barcode', '')
        if not isinstance(pid, str) or (pid and not re.fullmatch(r'[A-Za-z0-9._-]{1,80}', pid)):
            raise ValueError('invalid_product_id')
        if not isinstance(barcode, str) or (barcode and not re.fullmatch(r'\d{8}|\d{12,14}', barcode)):
            raise ValueError('invalid_barcode')
        key = hashlib.sha256(json.dumps([value['chain'], name.casefold().replace('ё', 'е'), pid, barcode], ensure_ascii=False).encode()).hexdigest()
        rows[key] = (key, value['chain'], name, pid, barcode, datetime.now(timezone.utc).isoformat())
    return list(rows.values())


class Application:
    def __init__(self, path, lenta_store=None, auchan_merchant=None, magnit_store=None):
        if lenta_store is not None and (type(lenta_store) is not int or lenta_store <= 0):
            raise ValueError("invalid_lenta_store")
        if auchan_merchant is not None and (type(auchan_merchant) is not int or auchan_merchant <= 0):
            raise ValueError("invalid_auchan_merchant")
        if magnit_store is not None and (type(magnit_store) is not int or magnit_store <= 0):
            raise ValueError("invalid_magnit_store")
        self.magnit_store = magnit_store
        self.auchan_merchant = auchan_merchant
        self.lenta_store = lenta_store
        self.audience = daily_stats.Audience()
        self.path = path
        initialize(path)
        self.lock = threading.Lock()
        self.window, self.count = time.monotonic(), 0

    def __call__(self, env, start):
        def reply(status, body):
            data = json.dumps(body, ensure_ascii=False).encode()
            start(status, [('Content-Type', 'application/json; charset=utf-8'), ('Content-Length', str(len(data))), ('Cache-Control', 'no-store'), ('X-Content-Type-Options', 'nosniff')])
            return [data]
        if env['PATH_INFO'] == '/health' and env['REQUEST_METHOD'] == 'GET':
            try:
                with connect(self.path) as db: db.execute('SELECT 1 FROM observations LIMIT 1').fetchone()
                return reply('200 OK', {'status': 'ok'})
            except sqlite3.Error:
                return reply('503 Service Unavailable', {'code': 'storage_unavailable'})
        if env['PATH_INFO'].startswith('/v1/catalog/'):
            chain = env['PATH_INFO'][len('/v1/catalog/'):]
            if chain not in CHAINS: return reply('404 Not Found', {'code': 'not_found'})
            if env['REQUEST_METHOD'] != 'GET': return reply('405 Method Not Allowed', {'code': 'method_not_allowed'})
            try:
                with connect(self.path) as db:
                    row = db.execute('SELECT revision,body FROM catalog_snapshots WHERE chain=?', (chain,)).fetchone()
                if row is None: return reply('503 Service Unavailable', {'code': 'catalog_pending'})
                etag = '"' + row[0] + '"'
                headers = [('ETag', etag), ('Cache-Control', 'public, max-age=3600'), ('X-Content-Type-Options', 'nosniff')]
                if env.get('HTTP_IF_NONE_MATCH') == etag:
                    start('304 Not Modified', headers); return []
                start('200 OK', headers + [('Content-Type', 'application/json; charset=utf-8'), ('Content-Length', str(len(row[1])))])
                return [row[1]]
            except sqlite3.Error:
                return reply('503 Service Unavailable', {'code': 'storage_unavailable'})
        if env['PATH_INFO'] not in ('/v1/unknown-products', '/v1/recognize-products'):
            return reply('404 Not Found', {'code': 'not_found'})
        if env['REQUEST_METHOD'] != 'POST':
            return reply('405 Method Not Allowed', {'code': 'method_not_allowed'})
        if env.get('CONTENT_TYPE', '').split(';')[0].strip().lower() != 'application/json':
            return reply('415 Unsupported Media Type', {'code': 'json_required'})
        with self.lock:
            now = time.monotonic()
            if now - self.window >= 60: self.window, self.count = now, 0
            self.count += 1
            # shortcut: one Leo instance, 600 submissions/minute; distribute rate limiting when scaling ingress.
            if self.count > 600:
                return reply('429 Too Many Requests', {'code': 'rate_limited'})
        try:
            length = int(env.get('CONTENT_LENGTH') or '0')
            if not 0 < length <= MAX_BODY:
                return reply('413 Payload Too Large', {'code': 'invalid_size'})
            raw = env['wsgi.input'].read(length)
            if len(raw) != length: raise ValueError('incomplete_body')
            value = json.loads(raw)
            rows = validate(value)
            if env['PATH_INFO'] == '/v1/recognize-products' and value['consent_version'] != 4:
                return reply('400 Bad Request', {'code': 'consent_required'})
        except (ValueError, TypeError, UnicodeError, RecursionError):
            return reply('400 Bad Request', {'code': 'invalid_payload'})
        try:
            with connect(self.path) as db:
                before = db.total_changes
                db.executemany('INSERT OR IGNORE INTO observations(key,chain,name,product_id,barcode,first_seen) VALUES(?,?,?,?,?,?)', rows)
                inserted = db.total_changes - before
                bucket = daily_stats.accept(db, env, rows[0][1], len(rows), inserted)
                self.audience.count(db, env, bucket)
            result = {'accepted': len(rows), 'inserted': inserted}
            if env['PATH_INFO'] == '/v1/recognize-products':
                result['chain'] = rows[0][1]
                result['results'] = self.recognize(rows)
                with connect(self.path) as db:
                    db.executemany('INSERT OR IGNORE INTO retry_catalog VALUES(?,?)',
                                   [(row[0],int(time.time())+3600) for row,answer in zip(rows,result['results'])
                                    if answer['status']!='official_exact'])
            body = reply('200 OK', result)
            return daily_stats.sent(body, self.path, bucket, result.get('results'))
        except sqlite3.Error:
            return reply('503 Service Unavailable', {'code': 'storage_unavailable'})


    def recognize(self, observations):
        """Serve every cached match now; bounded live discovery never invents membership."""
        results, discovered = [], []
        deadline = time.monotonic() + 5
        taxonomy = None
        magnit_taxonomy = None
        upstream_failed = False
        for key, chain, name, product_id, *_ in observations:
            with connect(self.path) as db:
                if product_id:
                    cached = db.execute('SELECT name,category,source_url FROM catalog_identities WHERE chain=? AND product_id=?',
                                        (chain, product_id)).fetchone()
                else:
                    cached = db.execute('SELECT name,category,source_url FROM catalog_products WHERE chain=? AND name_key=?',
                                        (chain, catalog.normalize(name))).fetchone()
            if cached:
                results.append({'name': name, 'status': 'official_exact', 'product_name': cached[0],
                                'category': json.loads(cached[1]), 'source_url': cached[2],
                                **({'product_id': product_id} if product_id else {})})
                continue
            found = []
            status = 'source_unavailable'
            if chain == 'lenta' and not product_id and self.lenta_store is not None and not upstream_failed:
                status = 'lookup_deferred'
                if time.monotonic() < deadline:
                    try:
                        if taxonomy is None:
                            taxonomy = live_lookup.fetch('categories', self.lenta_store, timeout=4)
                        remaining = deadline - time.monotonic()
                        if remaining > 0:
                            found = live_lookup.lookup_lenta(name, self.lenta_store, taxonomy, timeout=min(4, remaining))
                            status = 'not_found'
                    except (OSError, ValueError, TypeError, KeyError, RecursionError):
                        upstream_failed = True
                        status = 'source_unavailable'
            if chain == 'auchan' and self.auchan_merchant is not None and not upstream_failed:
                status = 'lookup_deferred'
                remaining = deadline - time.monotonic()
                if remaining > 0:
                    try:
                        found = live_lookup.lookup_auchan(name, self.auchan_merchant, timeout=min(4, remaining),
                                                               **({"product_id": product_id} if product_id else {}))
                        status = 'not_found'
                    except (OSError, ValueError, TypeError, KeyError, RecursionError):
                        upstream_failed = True
                        status = 'source_unavailable'
            if chain == 'magnit' and not product_id and self.magnit_store is not None and not upstream_failed:
                status = 'lookup_deferred'
                remaining = deadline - time.monotonic()
                if remaining > 0:
                    try:
                        if magnit_taxonomy is None:
                            magnit_taxonomy = live_lookup.magnit_fetch(self.magnit_store, min(4, remaining))
                        remaining = deadline - time.monotonic()
                        if remaining > 0:
                            found = live_lookup.lookup_magnit(name, self.magnit_store, magnit_taxonomy, timeout=min(4, remaining))
                            status = 'not_found'
                    except (OSError, ValueError, TypeError, KeyError, RecursionError):
                        upstream_failed = True
                        status = 'source_unavailable'
            if found:
                row = found[0]
                discovered.extend(found)
                results.append({'name': name, 'status': 'official_exact', 'product_name': row['name'],
                                'category': row['category'], 'source_url': row['source_url'],
                                **({'product_id': product_id} if product_id else {})})
            else:
                results.append({'name': name, 'status': status, **({'product_id': product_id} if product_id else {})})
        if discovered:
            chain = observations[0][1]
            with connect(self.path) as db:
                # Serialize snapshot read+merge to avoid losing another request's discoveries.
                db.execute('BEGIN IMMEDIATE')
                existing = [{'chain': chain, 'name': n, 'category': json.loads(c), 'source_url': u}
                            for n, c, u in db.execute('SELECT name,category,source_url FROM catalog_products WHERE chain=?', (chain,))]
                for row in discovered:
                    if row.get('product_id'):
                        db.execute('INSERT OR REPLACE INTO catalog_identities VALUES(?,?,?,?,?,?)',
                                   (chain, row['product_id'], row['name'], json.dumps(row['category'], ensure_ascii=False),
                                    row['source_url'], int(time.time())))
                catalog.publish(db, existing + discovered, {chain})
        with connect(self.path) as db:
            rules = catalog.load_rules(observations[0][1]) if observations else []
            for observation, result in zip(observations, results):
                if result['status'] != 'official_exact':
                    match = catalog.classify(db, observation[1], observation[2], rules)
                    if match and match['basis']=='name_rule':
                        result['suggestion'] = dict(match,confidence='approximate')
                    continue
                result['confidence'] = 'verified'
                db.execute('DELETE FROM retry_catalog WHERE key=?',(observation[0],))
                key, chain, *_ = observation
                db.execute('INSERT OR REPLACE INTO observation_categories VALUES(?,?,?,?,?)',
                           (key, chain, json.dumps(result['category'], ensure_ascii=False), 'official_id' if result.get('product_id') else 'official_exact', time.time_ns()))
                db.execute("UPDATE observations SET status='resolved' WHERE key=?", (key,))
        return results


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['serve', 'backup', 'export'])
    parser.add_argument('--data', type=pathlib.Path, default=pathlib.Path(__file__).parent/'data')
    parser.add_argument('--lenta-store', type=int, help='Official Lenta store ID for live catalog lookup')
    parser.add_argument('--auchan-merchant', type=int, help='Official Auchan merchant ID for live catalog lookup')
    parser.add_argument('--magnit-store', type=int, help='Official Magnit store ID for scoped catalog lookup')
    args = parser.parse_args()
    args.data.mkdir(parents=True, exist_ok=True)
    path = args.data/'catalog.sqlite3'
    initialize(path)
    if args.action == 'backup':
        folder=args.data/'backups';folder.mkdir(exist_ok=True)
        dest=folder/(datetime.now(timezone.utc).strftime('%Y%m%d-%H%M%S')+'.sqlite3')
        with connect(path) as src, connect(dest) as target:src.backup(target)
        for old in sorted(folder.glob('*.sqlite3'))[:-14]:old.unlink()
    elif args.action == 'export':
        folder=args.data/'exports';folder.mkdir(exist_ok=True)
        with connect(path) as db:
            for chain in sorted(CHAINS):
                with (folder/(chain+'.csv')).open('w', encoding='utf-8-sig', newline='') as f:
                    w=csv.writer(f);w.writerow(['name','product_id','barcode','first_seen','status'])
                    # Prefix spreadsheet formulas; raw names remain unchanged in SQLite.
                    for row in db.execute('SELECT name,product_id,barcode,first_seen,status FROM observations WHERE chain=? ORDER BY name',(chain,)):
                        w.writerow(["'"+v if v and v[0] in '=+-@' else v for v in row])
    else:
        from waitress import serve
        logging.basicConfig(filename=args.data/'service.log',level=logging.WARNING,format='%(asctime)s %(levelname)s %(message)s')
        app = Application(path, args.lenta_store, args.auchan_merchant, args.magnit_store)
        app.audience.schedule()
        serve(app, trusted_proxy='127.0.0.1', trusted_proxy_count=1,
              trusted_proxy_headers={'x-forwarded-for'},host='127.0.0.1',port=8765,threads=4,connection_limit=64,max_request_body_size=MAX_BODY,channel_timeout=20,expose_tracebacks=False,clear_untrusted_proxy_headers=True)

if __name__ == '__main__':main()
