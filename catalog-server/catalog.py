"""Official retailer catalogs. Observation names are never exposed by the read API."""
import argparse
import re
import tempfile
from contextlib import closing
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import sqlite3
import time
import unicodedata
from urllib.parse import urlsplit

HOSTS = {'magnit': 'magnit.ru', 'auchan': 'www.auchan.ru', 'lenta': 'lenta.com',
         'perekrestok': 'www.perekrestok.ru', 'pyaterochka': '5ka.ru'}
AVAILABLE = set(HOSTS)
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
    db.execute('''CREATE TABLE IF NOT EXISTS catalog_identities (
      chain TEXT NOT NULL,product_id TEXT NOT NULL,name TEXT NOT NULL,category TEXT NOT NULL,
      source_url TEXT NOT NULL,checked INTEGER NOT NULL,PRIMARY KEY(chain,product_id))''')
    db.execute('''CREATE TABLE IF NOT EXISTS catalog_products (
     chain TEXT NOT NULL, name_key TEXT NOT NULL, name TEXT NOT NULL, category TEXT NOT NULL,
     source_url TEXT NOT NULL, checked INTEGER NOT NULL, PRIMARY KEY(chain,name_key))''')
    db.execute('''CREATE TABLE IF NOT EXISTS observation_categories (
     key TEXT PRIMARY KEY, chain TEXT NOT NULL, category TEXT NOT NULL, basis TEXT NOT NULL, checked INTEGER NOT NULL)''')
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
            payload = {'schema': 1, 'chain': chain, 'products': entries, 'rules': load_rules(chain)}
            if chain == 'auchan':
                payload['identities'] = [
                    dict(product_id=i, name=n, category=json.loads(c), source_url=u)
                    for i,n,c,u in db.execute("SELECT product_id,name,category,source_url FROM catalog_identities WHERE chain=? ORDER BY product_id",(chain,))
                    if i.isascii() and i.isdigit() and official(chain,u)]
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


def type_key(name):
    return ' '.join(''.join(c if c.isalnum() else ' ' for c in normalize(name)).split())


def load_rules(chain):
    value = json.loads((Path(__file__).parent/'rules'/(chain+'.json')).read_text(encoding='utf-8'))
    if value['chain'] != chain or value['basis'] != 'name_rule': raise ValueError('invalid rules chain')
    rules = value['rules']
    seen = set()
    if len(rules) > 1000: raise ValueError('too many rules')
    for rule in rules:
        prefix, category = rule['prefix'], rule['category']
        if not isinstance(prefix, str) or not 2 <= len(prefix) <= 80 or type_key(prefix) != prefix or prefix in seen:
            raise ValueError('invalid rule prefix')
        if 'whole' in rule and type(rule['whole']) is not bool: raise ValueError('invalid boundary')
        if not isinstance(category, list) or not 1 <= len(category) <= 12 or any(not isinstance(c, str) or not c.strip() or len(c) > 160 or any(unicodedata.category(x).startswith('C') for x in c) for c in category):
            raise ValueError('invalid rule category')
        seen.add(prefix)
    return rules


# Keep the original receipt name for exact lookups. Only expand known types.
_BRAND = re.compile(r'^[«"]?(?:домик в деревне|простоквашино|вкуснотеево|село зеленое|экомилк|савушкин|эпика|epica|активиа|чудо|данон|danone|красная цена|моя цена|пестравка)[»"]?[ ,:–-]+(?=(?:молоко|сметана|кефир|творог|йогурт|сливки|сыр|масло|ряженка|смет|твор|йог|кеф|мол)(?:$|[^а-яa-z]))')
_SHORT = re.compile(r'^(смет|кеф|йог|твор|мол)(?:\.\s*|\s+)(\S.*)$')
_TYPES = {'смет':'сметана', 'кеф':'кефир', 'йог':'йогурт', 'твор':'творог', 'мол':'молоко'}


def receipt_type(name):
    name = _BRAND.sub('', normalize(name))
    match = _SHORT.match(name)
    if match:
        prefix, rest = match.groups()
        if (prefix not in ('мол', 'твор') or re.match(r'\d+(?:[.,]\d+)?\s*%', rest)
                or (prefix == 'мол' and rest.startswith(('пастериз','ультрапастериз')))):
            name = _TYPES[prefix] + ' ' + rest
    return type_key(name)


def rule_matches(key, rule):
    prefix = rule['prefix']
    if prefix == 'сметан':
        return key == 'сметана' or key.startswith('сметана ')
    whole = rule.get('whole') or prefix in ('молоко','кефир','йогурт')
    return key.startswith(prefix) and (not whole or len(key) == len(prefix) or not key[len(prefix)].isalpha())


def classify(db, chain, name, rules=None):
    if chain not in HOSTS: raise ValueError('invalid chain')
    found = db.execute('SELECT category,source_url FROM catalog_products WHERE chain=? AND name_key=?', (chain, normalize(name))).fetchone()
    if found: return {'category':json.loads(found[0]), 'basis':'official_exact'}
    # Rules are a retailer-local app classification, not an official SKU match.
    if rules is None:
        row = db.execute('SELECT body FROM catalog_snapshots WHERE chain=?', (chain,)).fetchone()
        if row is None: return None
        rules = json.loads(row[0]).get('rules', [])
    key = receipt_type(name)
    choices = [r for r in rules if rule_matches(key, r)]
    if not choices: return None
    rule = max(choices, key=lambda r: len(r['prefix']))
    return {'category':rule['category'], 'basis':'name_rule'}


def resolve(path, limit=200):
    """Fairly revisit every chain; uncertain names stay pending without invented categories."""
    from server import connect
    counts = {'resolved': 0, 'pending': 0}
    with connect(path) as db:
        initialize(db)
        for chain in sorted(AVAILABLE):
            snapshot = db.execute('SELECT body FROM catalog_snapshots WHERE chain=?', (chain,)).fetchone()
            rules = json.loads(snapshot[0]).get('rules', []) if snapshot else []
            rows = db.execute("""SELECT o.key,o.name,o.product_id FROM observations o LEFT JOIN observation_categories c ON c.key=o.key
             WHERE o.chain=? ORDER BY COALESCE(c.checked,0),o.first_seen,o.key LIMIT ?""", (chain, limit)).fetchall()
            for key, name, product_id in rows:
                if product_id:
                    identity = db.execute('SELECT category FROM catalog_identities WHERE chain=? AND product_id=?',
                                          (chain, product_id)).fetchone()
                    found = {'category': json.loads(identity[0]), 'basis': 'official_id'} if identity else classify(db, chain, name, rules)
                    if not identity and found and found['basis'] == 'official_exact':
                        # A matching title cannot verify an unmatched SKU.
                        found = None
                else:
                    found = classify(db, chain, name, rules)
                category = json.dumps(found['category'], ensure_ascii=False) if found else ''
                db.execute('INSERT OR REPLACE INTO observation_categories VALUES(?,?,?,?,?)', (key, chain, category, found['basis'] if found else '', time.time_ns()))
                db.execute('UPDATE observations SET status=? WHERE key=?', ('resolved' if found else 'unverified', key))
                counts['resolved' if found else 'pending'] += 1
    write_report(path)
    return counts


def write_report(path):
    """Private diagnostics only. Never include receipt details in a public snapshot."""
    target = Path(path).parent / 'unrecognized.json'
    groups = {c: {'total':0, 'exact':0, 'by_name':0, 'pending':0, 'items':[]} for c in sorted(HOSTS)}
    with closing(sqlite3.connect(Path(path).resolve().as_uri() + '?mode=ro', uri=True)) as db:
        rows = db.execute("""SELECT o.chain,o.name,o.first_seen,o.product_id!='',c.basis
            FROM observations o LEFT JOIN observation_categories c ON c.key=o.key
            ORDER BY o.chain,o.first_seen DESC,o.key""")
        for chain,name,first,has_id,basis in rows:
            group = groups[chain]
            group['total'] += 1
            if basis in ('official_id','official_exact'):
                group['exact'] += 1
            elif basis == 'name_rule':
                group['by_name'] += 1
            else:
                group['pending'] += 1
                group['items'].append({'name':name,'first_seen':first,
                    'reason':'awaiting_check' if basis is None else 'unknown_id' if has_id else 'no_match'})
    report = {'updated_utc':datetime.now(timezone.utc).isoformat(),'stores':groups}
    with tempfile.NamedTemporaryFile(mode='w', encoding='utf-8', dir=target.parent, delete=False) as f:
        tmp = Path(f.name)
        json.dump(report, f, ensure_ascii=False, indent=2)
    tmp.replace(target)
    return report


def refresh_rules(db):
    rows = [{'chain':c,'name':n,'category':json.loads(p),'source_url':u} for c,n,p,u in db.execute('SELECT chain,name,category,source_url FROM catalog_products')]
    return publish(db, rows, set(HOSTS))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['resolve', 'import-magnit', 'refresh-rules'])
    parser.add_argument('--data', type=Path, default=Path(__file__).parent/'data')
    parser.add_argument('--pages', type=Path)
    args = parser.parse_args()
    path = args.data/'catalog.sqlite3'
    if args.action == 'resolve':
        from retry_catalog import retry
        retry(path)
        print(json.dumps(resolve(path)))
    else:
        from server import connect
        with connect(path) as db:
            initialize(db)
            print('official_products', import_magnit(db, args.pages) if args.action == 'import-magnit' else refresh_rules(db))

if __name__ == '__main__': main()
