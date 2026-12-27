"""Merge a verified retailer export. Never promote receipt guesses to official records."""
import argparse
import csv
import json
from pathlib import Path
from urllib.parse import urlsplit
import catalog
from server import connect


def merge(db, chain, source):
    if chain not in ('pyaterochka','perekrestok'):
        raise ValueError("Expected X5 retailer")
    feed = []
    for row in csv.DictReader(source):
        url = row['source_url'].strip()
        parsed = urlsplit(url)
        if (row['chain'] != chain or not catalog.official(chain,url) or parsed.query or parsed.fragment
                or parsed.path in ('','/') or parsed.username is not None):
            raise ValueError("Expected a public product URL for the selected retailer")
        feed.append(dict(chain=chain,name=row['name'].strip(),category=[s.strip() for s in row['category'].split('>')],source_url=url))
    if not feed or len(catalog.canonical(feed)) != len(feed):
        raise ValueError("Empty or ambiguous export")
    db.execute('BEGIN IMMEDIATE')
    rows = {k:dict(chain=chain,name=n,category=json.loads(c),source_url=u)
            for k,n,c,u in db.execute('SELECT name_key,name,category,source_url FROM catalog_products WHERE chain=?',(chain,))}
    rows.update({catalog.normalize(r['name']):r for r in feed})
    return catalog.publish(db,list(rows.values()),{chain})


if __name__ == '__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('chain',choices=['pyaterochka','perekrestok'])
    parser.add_argument('file',type=Path)
    args=parser.parse_args()
    path=Path(__file__).parent/'data'/'catalog.sqlite3'
    with args.file.open(encoding='utf-8',newline='') as source, connect(path) as db:
        print(merge(db,args.chain,source))
    print(catalog.resolve(path))
