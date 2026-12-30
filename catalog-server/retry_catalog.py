"""Hourly scheduler. Only retry requests submitted for live recognition."""
import time
import json
from server import Application, connect


def retry(path):
    config = path.parent/'retry-stores.json'
    if not config.exists():
        return
    app = Application(path, **json.loads(config.read_text(encoding='utf-8')))
    now = int(time.time())
    for chain in ('auchan','lenta','magnit'):
        with connect(path) as db:
            rows = db.execute('''SELECT o.key,o.chain,o.name,o.product_id FROM retry_catalog r
                JOIN observations o ON o.key=r.key WHERE o.chain=? AND r.due<=?
                ORDER BY r.due,r.key LIMIT 5''',(chain,now)).fetchall()
        for row in rows:
            with connect(path) as db:
                if not db.execute('UPDATE retry_catalog SET due=? WHERE key=? AND due<=?',
                                  (now+86400,row[0],now)).rowcount:
                    continue
            # No HTTP submission, so background attempts do not count as user requests.
            app.recognize([row])
