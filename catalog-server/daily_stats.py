"""Moscow-day counters only. No client, product, request or network identifiers."""
import argparse
import hmac
import ipaddress
import secrets
import threading
from contextlib import closing
from datetime import date, datetime, timedelta, timezone
import logging
from pathlib import Path
import sqlite3

MSK = timezone(timedelta(hours=3))
STORES = {'auchan':'Ашан','lenta':'Лента','magnit':'Магнит','perekrestok':'Перекрёсток','pyaterochka':'Пятёрочка'}
LABELS = {'free':'Обычная', 'test':'Тестовая', 'unknown':'Без метки'}
# Only release numbers, never arbitrary client-provided strings.
RELEASES = {'1.4.27', '1.4.28', '1.4.29', '1.4.30', '1.4.31'}
BUILDS = {f'{kind}/{v}':(kind,v) for kind in ('free','test') for v in RELEASES}


def initialize(db):
    db.execute("""CREATE TABLE IF NOT EXISTS daily_metrics(
        day TEXT, chain TEXT, edition TEXT, version TEXT,
        requests INTEGER DEFAULT 0, products INTEGER DEFAULT 0, added INTEGER DEFAULT 0,
        replies INTEGER DEFAULT 0, matched_replies INTEGER DEFAULT 0, exact INTEGER DEFAULT 0,
        unmatched INTEGER DEFAULT 0, queued INTEGER DEFAULT 0,
        PRIMARY KEY(day,chain,edition,version))""")


    db.execute("CREATE TABLE IF NOT EXISTS daily_audience(day TEXT PRIMARY KEY, audience INTEGER, missing INTEGER DEFAULT 0)")
    db.execute("INSERT OR IGNORE INTO daily_audience(day,audience) VALUES (?,0)",(datetime.now(MSK).date().isoformat(),))
    columns = {r[1] for r in db.execute("pragma table_info(daily_metrics)")}
    for name in ('hints','by_id'):
        if name not in columns:
            db.execute(f"ALTER TABLE daily_metrics ADD COLUMN {name} INTEGER DEFAULT 0")


class Audience:
    """Single server process. Persist only aggregates in the report database."""
    def __init__(self):
        self.lock = threading.Lock()
        self.reset()

    def reset(self):
        self.day = datetime.now(MSK).date()
        self.key = secrets.token_bytes(32)
        self.seen = set()

    def expire(self):
        with self.lock:
            if datetime.now(MSK).date() != self.day:
                self.reset()

    def schedule(self):
        self.expire()
        midnight = datetime.combine(self.day + timedelta(days=1), datetime.min.time(), MSK)
        timer = threading.Timer(max(1,(midnight-datetime.now(MSK)).total_seconds()), self.schedule)
        timer.daemon = True
        timer.start()

    def count(self, db, env, bucket):
        if bucket[2] != 'free':
            return
        day = bucket[0]
        try:
            address = ipaddress.ip_address(env.get('REMOTE_ADDR',''))
            address = getattr(address,'ipv4_mapped',None) or address
            if address.is_loopback or address.is_unspecified or address.is_multicast:
                raise ValueError()
        except ValueError:
            db.execute("INSERT INTO daily_audience VALUES(?,0,1) ON CONFLICT(day) DO UPDATE SET missing=missing+1",(day,))
            return
        with self.lock:
            if day != self.day.isoformat():
                self.reset()
            if day != self.day.isoformat():
                return
            digest = hmac.digest(self.key,address.packed,'sha256')
            self.seen.add(digest)
            db.execute("""INSERT INTO daily_audience(day,audience) VALUES(?,?)
                          ON CONFLICT(day) DO UPDATE SET audience=max(audience,excluded.audience)""",
                       (day,len(self.seen)))


def accept(db, env, chain, count, inserted):
    build = BUILDS.get(env.get('HTTP_X_CASHBACK_BUILD'), ('unknown', ''))
    key = (datetime.now(MSK).date().isoformat(), chain, *build)
    db.execute("""INSERT INTO daily_metrics(day,chain,edition,version,requests,products,added)
        VALUES (?,?,?,?,1,?,?) ON CONFLICT(day,chain,edition,version) DO UPDATE SET
        requests=requests+1,products=products+excluded.products,added=added+excluded.added""",
        (*key,count,inserted))
    return key


def sent(body, path, key, results):
    # Waitress advances the iterator after writing the response chunk.
    yield from body
    exact = sum(row['status']=='official_exact' for row in results or ())
    hints = sum('suggestion' in row for row in results or ())
    by_id = sum(row['status']=='official_exact' and bool(row.get('product_id')) for row in results or ())
    try:
        with closing(sqlite3.connect(path, timeout=5)) as db, db:
            db.execute("""UPDATE daily_metrics SET replies=replies+1,matched_replies=matched_replies+?,
                hints=hints+?,by_id=by_id+?,exact=exact+?,unmatched=unmatched+?,queued=queued+?
                WHERE day=? AND chain=? AND edition=? AND version=?""",
                (int(exact>0),hints,by_id,exact,len(results or ())-exact,int(results is None),*key))
    except sqlite3.Error:
        logging.warning('Could not update daily reply count')


def report(db, day):
    data = db.execute("""SELECT chain,edition,version,requests,products,added,replies,
        matched_replies,exact,unmatched,queued,hints,by_id FROM daily_metrics WHERE day=? ORDER BY version""",
        (day.isoformat(),)).fetchall()
    def total(idx, rows=data):
        return sum(row[idx] for row in rows)
    lines = ['Кэшбэк — распознавание · '+day.strftime('%d.%m.%Y')+' МСК',
             f'Принято запросов {total(3)} · ответов 200 {total(6)}',
             f'Ответов с точным совпадением {total(7)}',
             f'Позиций {total(4)} · новых {total(5)} · повторных {total(4)-total(5)}',
             f'Точных совпадений {total(8)} · без точного ответа {total(9)}']
    audience = db.execute("SELECT audience,missing FROM daily_audience WHERE day=?", (day.isoformat(),)).fetchone()
    started = db.execute("SELECT min(day) FROM daily_audience").fetchone()[0]
    value = '≈ 0' if started and day.isoformat() >= started else 'нет данных'
    if audience:
        value = f'≈ {audience[0]}' if audience[0] or not audience[1] else 'нет данных'
        if audience[1]:
            value += f' (без IP запросов {audience[1]})'
    lines.insert(1,'👥 Пользователи обычной версии за сутки (уникальные IP) — '+value)
    if total(10):
        lines.append(f'Ответов только о приёме в очередь {total(10)}')
    lines.extend(['','Запросы / ответы 200 / с совпадением'])
    def counts(rows):
        return ' / '.join(str(total(i,rows)) for i in (3,6,7))
    for kind, label in LABELS.items():
        group = [r for r in data if r[1]==kind]
        lines.append(label+' · '+counts(group))
        for v in sorted({r[2] for r in group if r[2]}):
            lines.append('  '+v+' · '+counts([r for r in group if r[2]==v]))
    lines.append('')
    for chain,label in STORES.items():
        group = [r for r in data if r[0]==chain]
        split = '/'.join(str(total(3,[r for r in group if r[1]==k])) for k in LABELS)
        lines.append(f'{label} · {counts(group)} ({split})')
        lines.append(f'  Точно {total(8,group)} (из них учтено по артикулу {total(12,group)}) · по названию {total(11,group)} · без результата {total(9,group)-total(11,group)}')
    lines.append('В скобках запросы обычной / тестовой / без метки.')
    lines.append('База сейчас · уникальные позиции, включая прошлые дни')
    lines.append('Магазин · артикул / точное название / правило / нет данных')
    for chain,label in STORES.items():
        methods = dict(db.execute('''SELECT COALESCE(c.basis,''),count(*) FROM observations o
            LEFT JOIN observation_categories c ON c.key=o.key WHERE o.chain=? GROUP BY 1''',(chain,)))
        lines.append(label+' · '+' / '.join(str(methods.get(k,0)) for k in ('official_id','official_exact','name_rule','')))
    lines.append('Один запрос может содержать несколько товаров. Получение на телефоне не отслеживается.')
    return '\n'.join(lines)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('day', type=date.fromisoformat)
    day = parser.parse_args().day
    path = Path(__file__).resolve().parent/'data'/'catalog.sqlite3'
    with closing(sqlite3.connect(path.as_uri()+'?mode=ro',uri=True)) as db:
        import sys
        sys.stdout.buffer.write(report(db, day).encode('utf-8'))
