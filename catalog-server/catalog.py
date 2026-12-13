"""Official retailer catalogs. Observation names are never exposed by the read API."""
import argparse
import hashlib
import json
from pathlib import Path
import sqlite3
import time
import unicodedata
from urllib.parse import urlsplit

HOSTS = {'magnit': 'magnit.ru', 'auchan': 'www.auchan.ru', 'lenta': 'lenta.com',
         'perekrestok': 'www.perekrestok.ru', 'pyaterochka': '5ka.ru'}
AVAILABLE = {'magnit'}
# Only merchandise departments, excluding campaign/seasonal collections.
MAGNIT_ROOTS = {'Алкоголь', 'Готовая еда', 'Молочный прилавок', 'Овощи и фрукты',
 'Хлеб и выпечка', 'Бакалея', 'Консервы', 'Птица, мясо', 'Рыба, морепродукты',
 'Заморозка', 'Сладости', 'Снеки', 'Чай, кофе, какао', 'Вода и напитки',
 'Для детей', 'Для животных', 'Гигиена и уход', 'Для дома и не только'}
MAX_BYTES = 16 * 1024 * 1024


def normalize(value):
    return ' '.join(unicodedata.normalize('NFKC', value).lower().replace('ё', 'е').split())


def official(chain, url):
    parts = urlsplit(url)
    return (chain in HOSTS and parts.scheme == 'https' and parts.hostname == HOSTS[chain]
            and parts.port in (None, 443) and not parts.username and not parts.password)


def initialize(db):
    db.execute('''CREATE TABLE IF NOT EXISTS catalog_products (
     chain TEXT NOT NULL, name_key TEXT NOT NULL, name TEXT NOT NULL, category TEXT NOT NULL,
     source_url TEXT NOT NULL, checked INTEGER NOT NULL, PRIMARY KEY(chain,name_key))''')
    db.execute('''CREATE TABLE IF NOT EXISTS catalog_snapshots (
     chain TEXT PRIMARY KEY, revision TEXT NOT NULL, body BLOB NOT NULL)''')


def canonical(rows):
    """Publish a common actual category path; omit conflicting taxonomy roots."""
    grouped = {}
    for row in rows:
        chain, name, category, url = row['chain'], row['name'], row['category'], row['source_url']
        if not official(chain, url) or not isinstance(name, str) or not 2 <= len(name) <= 300 or not normalize(name):
            raise ValueError('invalid official product')
        if not isinstance(category, list) or not category or len(category) > 12 or any(not isinstance(c, str) or not c.strip() or len(c) > 160 for c in category):
            raise ValueError('invalid category path')
        if any(unicodedata.category(c).startswith('C') for c in name + ''.join(category)):
            raise ValueError('control character')
        grouped.setdefault((chain, normalize(name)), []).append(row)
    result = []
    for (chain, key), products in sorted(grouped.items()):
        path = products[0]['category'][:]
        for product in products[1:]:
            path = path[:next((i for i, (a, b) in enumerate(zip(path, product['category'])) if a != b), min(len(path), len(product['category'])))]
        if not path:
            continue
        product = min(products, key=lambda p: p['source_url'])
        result.append((chain, key, product['name'], json.dumps(path, ensure_ascii=False), product['source_url'], int(time.time())))
    return result


def publish(db, rows, chains):
    values = canonical(rows)
    if len(values) > 50000:
        raise ValueError('snapshot too large')
    with db:
        for chain in chains:
            if chain not in HOSTS: raise ValueError('invalid chain')
            subset = [v for v in values if v[0] == chain]
            entries = [{'name': v[2], 'category': json.loads(v[3]), 'source_url': v[4]} for v in subset]
            payload = {'schema': 1, 'chain': chain, 'products': entries}
            stable = json.dumps(payload, ensure_ascii=False, separators=(',', ':')).encode()
            revision = hashlib.sha256(stable).hexdigest()
            payload['revision'] = revision
            body = json.dumps(payload, ensure_ascii=False, separators=(',', ':')).encode()
            if len(body) > MAX_BYTES: raise ValueError('snapshot too large')
            db.execute('DELETE FROM catalog_products WHERE chain=?', (chain,))
            db.executemany('INSERT INTO catalog_products VALUES(?,?,?,?,?,?)', subset)
            db.execute('INSERT OR REPLACE INTO catalog_snapshots VALUES(?,?,?)', (chain, revision, body))
    return len(values)


def import_magnit(db, folder):
    rows = []
    for file in sorted(Path(folder).glob('*.json')):
        page = json.loads(file.read_text(encoding='utf-8'))
        path = [x for x in page['category_path'] if x not in ('Главная', 'Каталог')]
        if not path or path[0] not in MAGNIT_ROOTS: continue
        for item in page['products']:
            rows.append({'chain': 'magnit', 'name': ' '.join(unicodedata.normalize('NFKC', item['name']).split()), 'category': path,
                         'source_url': page['category_url']})
    if not rows: raise ValueError('no official merchandise rows')
    return publish(db, rows, {'magnit'})


def resolve(path, limit=200):
    """Use available official dictionaries only; unavailable chains perform no work."""
    from server import connect
    counts = {'resolved': 0, 'pending': 0}
    with connect(path) as db:
        initialize(db)
        for chain in sorted(AVAILABLE):
            pending = db.execute("SELECT key,name FROM observations WHERE chain=? AND status!='resolved' ORDER BY first_seen LIMIT ?", (chain, limit)).fetchall()
            for key, name in pending:
                found = db.execute('SELECT 1 FROM catalog_products WHERE chain=? AND name_key=?', (chain, normalize(name))).fetchone()
                if found:
                    db.execute("UPDATE observations SET status='resolved' WHERE key=?", (key,))
                    counts['resolved'] += 1
                else:
                    counts['pending'] += 1
    return counts


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['resolve', 'import-magnit'])
    parser.add_argument('--data', type=Path, default=Path(__file__).parent/'data')
    parser.add_argument('--pages', type=Path)
    args = parser.parse_args()
    path = args.data/'catalog.sqlite3'
    if args.action == 'resolve': print(json.dumps(resolve(path)))
    else:
        from server import connect
        with connect(path) as db:
            initialize(db)
            print('official_products', import_magnit(db, args.pages))

if __name__ == '__main__': main()
