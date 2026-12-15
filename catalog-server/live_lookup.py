"""Read-only product identity and category lookup in official retailer catalogs."""
import json
import gzip
import io
import time
import re
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, HTTPRedirectHandler, build_opener

from catalog import canonical, normalize, type_key, MAGNIT_ROOTS

class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


BASE = 'https://integration.api.lenta.com/catalog/v1/'
MAX_BYTES = 4 * 1024 * 1024


def lenta_rows(name, page, taxonomy):
    """Only exact product identity and its explicit categoryId establish membership."""
    nodes = {}
    ambiguous = set()
    for node in taxonomy.get('categories', []):
        if not isinstance(node, dict) or type(node.get('id')) is not int:
            continue
        key = node['id']
        if key in nodes and (nodes[key].get('name'), nodes[key].get('parentId')) != (node.get('name'), node.get('parentId')):
            ambiguous.add(key)
        nodes[key] = node
    rows = []
    for item in page.get('items', []):
        if not isinstance(item, dict) or not isinstance(item.get('name'), str) or normalize(item['name']) != normalize(name):
            continue
        if type(item.get('id')) is not int or item['id'] <= 0 or not isinstance(item.get('slug'), str) or not re.fullmatch(r'[a-z0-9-]{1,400}', item['slug']):
            continue
        path, seen = [], set()
        key = item.get('categoryId')
        while type(key) is int and key != 0 and key in nodes and key not in seen and key not in ambiguous and len(path) < 12:
            seen.add(key)
            node = nodes[key]
            if not isinstance(node.get('name'), str) or not node['name'].strip():
                break
            path.append(node['name'])
            key = node.get('parentId')
        if type(key) is not int or key != 0 or not path:
            continue
        rows.append({'chain': 'lenta', 'name': item['name'], 'category': list(reversed(path)),
                     'source_url': f"https://lenta.com/product/{item['slug']}-{item['id']}/"})
    # The common official ancestor is safe when duplicate listings have different leaves.
    checked = canonical(rows)
    return [{'chain': r[0], 'name': r[2], 'category': json.loads(r[3]), 'source_url': r[4]} for r in checked]


def fetch(path, store_id, query=None, timeout=3):
    if type(store_id) is not int or store_id <= 0 or path not in ('items', 'categories'):
        raise ValueError('invalid_catalog_request')
    params = {'stores': store_id, 'channel': 'lo', 'retailBrand': 'lo'}
    if query is not None:
        if not isinstance(query, str) or not 2 <= len(query) <= 300:
            raise ValueError('invalid_query')
        params.update(query=query, limit=20, offset=0)
    request = Request(BASE + path + '?' + urlencode(params), headers={'Accept': 'application/json', 'Accept-Encoding': 'identity'})
    try:
        with build_opener(NoRedirect()).open(request, timeout=timeout) as response:
            if response.geturl() != request.full_url or response.status != 200:
                raise ValueError('unexpected_catalog_response')
            raw = response.read(MAX_BYTES + 1)
    except HTTPError as error:
        error.close()
        raise
    if len(raw) > MAX_BYTES:
        raise ValueError('catalog_response_too_large')
    value = json.loads(raw)
    if not isinstance(value, dict):
        raise ValueError('invalid_catalog_response')
    return value


def lookup_lenta(name, store_id, taxonomy=None, timeout=3):
    """No credentials, account changes, purchases or inferred matches."""
    if taxonomy is None:
        taxonomy = fetch('categories', store_id, timeout=timeout)
    page = fetch('items', store_id, name, timeout=timeout)
    return lenta_rows(name, page, taxonomy)


def auchan_rows(name, page, product_id=""):
    """The product's own categoryNames are the ordered official merchandise path."""
    rows = []
    for group in page.get('items', []):
        if not isinstance(group, dict):
            continue
        for item in group.get('products', []):
            if not isinstance(item, dict) or not isinstance(item.get('name'), str):
                continue
            if product_id:
                if item.get('gimaId') != product_id:
                    continue
            elif normalize(item['name']) != normalize(name):
                continue
            code, path = item.get('code'), item.get('categoryNames')
            if not isinstance(code, str) or not re.fullmatch(r'[a-z0-9_-]{1,400}', code):
                continue
            if not isinstance(path, list) or not path or any(not isinstance(part, str) for part in path):
                continue
            rows.append({'chain': 'auchan', 'name': item['name'], 'category': path,
                         'source_url': 'https://www.auchan.ru/product/' + code + '/'})
    if product_id and len({normalize(row['name']) for row in rows}) > 1:
        return []
    checked = canonical(rows)
    return [dict(chain=r[0], name=r[2], category=json.loads(r[3]), source_url=r[4],
                 **({'product_id': product_id} if product_id else {})) for r in checked]


def lookup_auchan(name, merchant_id, timeout=3, product_id=''):
    if type(merchant_id) is not int or merchant_id <= 0 or not isinstance(name, str) or not 2 <= len(name) <= 300:
        raise ValueError('invalid_catalog_request')
    if product_id and not re.fullmatch(r'[0-9]{1,80}', product_id):
        raise ValueError('invalid_product_id')
    url = 'https://www.auchan.ru/v1/search?' + urlencode({'merchantId': merchant_id, 'page': 1, 'perPage': 60})
    request = Request(url, data=json.dumps({'query': product_id or name}, ensure_ascii=False).encode(), headers={
        'Content-Type': 'application/json', 'Accept': 'application/json', 'Accept-Encoding': 'identity',
        'Origin': 'https://www.auchan.ru', 'Referer': 'https://www.auchan.ru/'})
    try:
        with build_opener(NoRedirect()).open(request, timeout=timeout) as response:
            if response.geturl() != url or response.status != 200:
                raise ValueError('unexpected_catalog_response')
            raw = response.read(MAX_BYTES + 1)
    except HTTPError as error:
        error.close()
        raise
    if len(raw) > MAX_BYTES:
        raise ValueError('catalog_response_too_large')
    page = json.loads(raw)
    if not isinstance(page, dict):
        raise ValueError('invalid_catalog_response')
    return auchan_rows(name, page, product_id)


def magnit_categories(taxonomy, name):
    """Words choose search candidates; only a scoped exact listing proves membership."""
    words = set(type_key(name).split()) - {'для', 'без', 'при', 'под'}
    paths, ancestors, ambiguous = {}, {}, set()
    def walk(nodes, parent, lineage=()):
        if not isinstance(nodes, list):
            raise ValueError("invalid_catalog_taxonomy")
        if len(parent) >= 12:
            return
        for node in nodes:
            if not isinstance(node, dict) or type(node.get('id')) is not int or node['id'] <= 0:
                continue
            title = node.get('name')
            if not isinstance(title, str) or not title.strip() or (not parent and title not in MAGNIT_ROOTS):
                continue
            path = parent + [title]
            key = node['id']
            if key in paths and paths[key] != path:
                ambiguous.add(key)
            paths[key] = path
            ancestors[key] = lineage + (key,)
            children = node.get('children', [])
            if isinstance(children, list):
                walk(children, path, lineage + (key,))
    walk(taxonomy.get('items', []), [])
    matches = []
    for key, path in paths.items():
        tokens = set(type_key(path[-1]).split()) - {'для', 'без', 'при', 'под'}
        score = len(words & tokens)
        if score and not ambiguous.intersection(ancestors[key]):
            matches.append((-score, len(tokens), -len(path), key, path))
    return [(row[3], row[4]) for row in sorted(matches)[:3]]


def magnit_rows(name, page, category_id, path):
    if not isinstance(path, list) or not path:
        return []
    category = page.get('category')
    if (not isinstance(category, dict) or type(category.get('id')) is not int or category['id'] != category_id
            or category.get('title') != path[-1] or category.get('wasPredicted') is not False):
        return []
    rows = []
    for item in page.get('items', []):
        if not isinstance(item, dict) or not isinstance(item.get('name'), str) or normalize(item['name']) != normalize(name):
            continue
        product_id = item.get('id')
        if not isinstance(product_id, str) or not re.fullmatch(r'[0-9]{1,80}', product_id):
            continue
        rows.append({'chain': 'magnit', 'name': item['name'], 'category': path,
                     'source_url': 'https://magnit.ru/product/' + product_id})
    checked = canonical(rows)
    return [dict(chain=row[0], name=row[2], category=json.loads(row[3]), source_url=row[4]) for row in checked]


def magnit_fetch(store_id, timeout, body=None):
    if type(store_id) is not int or store_id <= 0:
        raise ValueError('invalid_catalog_request')
    path = '/v3/categories/store/' + str(store_id) + '?storetype=1&catalogtype=1' if body is None else '/v2/goods/search'
    url = 'https://magnit.ru/webgate' + path
    request = Request(url, data=None if body is None else json.dumps(body, ensure_ascii=False).encode(),
                      headers={'Content-Type': 'application/json', 'Accept': 'application/json', 'Accept-Encoding': 'identity'})
    try:
        with build_opener(NoRedirect()).open(request, timeout=timeout) as response:
            if response.status != 200 or response.geturl() != url:
                raise ValueError('unexpected_catalog_response')
            raw = response.read(MAX_BYTES + 1)
    except HTTPError as error:
        error.close()
        raise
    if len(raw) > MAX_BYTES:
        raise ValueError('catalog_response_too_large')
    # This source may send gzip even when identity encoding was requested.
    if raw[:2] == b'\x1f\x8b':
        try:
            with gzip.GzipFile(fileobj=io.BytesIO(raw)) as compressed:
                raw = compressed.read(MAX_BYTES + 1)
        except EOFError as error:
            raise ValueError('invalid_catalog_compression') from error
        if len(raw) > MAX_BYTES:
            raise ValueError('catalog_response_too_large')
    value = json.loads(raw)
    if not isinstance(value, dict):
        raise ValueError('invalid_catalog_response')
    return value


def lookup_magnit(name, store_id, taxonomy=None, timeout=4):
    if not isinstance(name, str) or not 2 <= len(name) <= 300:
        raise ValueError('invalid_query')
    deadline = time.monotonic() + timeout
    def remaining():
        budget = deadline - time.monotonic()
        if budget <= 0:
            raise TimeoutError('catalog_budget_exhausted')
        return budget
    if taxonomy is None:
        taxonomy = magnit_fetch(store_id, remaining())
    # Search accepts a short term; returned full names still require exact equality.
    query = name if len(name) <= 40 else name[:40].rsplit(' ', 1)[0]
    for category_id, path in magnit_categories(taxonomy, name):
        body = {'term': query, 'categories': [category_id], 'pagination': {'limit': 5, 'offset': 0},
                'sort': {'order': 'desc', 'type': 'popularity'}, 'storeCode': str(store_id),
                'storeType': '1', 'catalogType': '1', 'includeAdultGoods': False}
        page = magnit_fetch(store_id, remaining(), body)
        rows = magnit_rows(name, page, category_id, path)
        if rows:
            return rows
    return []
