import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import catalog
from server import Application, connect


class ImmediateRecognitionTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.path = Path(self.tmp.name) / 'catalog.sqlite3'
        self.app = Application(self.path, lenta_store=71)
        self.row = {'chain': 'lenta', 'name': 'Молоко 930мл', 'category': ['Молочные продукты, яйцо'],
                    'source_url': 'https://lenta.com/product/moloko-77/'}

    def tearDown(self):
        self.tmp.cleanup()

    def call(self, chain='lenta', names=('Молоко 930мл',), path='/v1/recognize-products', consent=4, status='200 OK'):
        raw = json.dumps({'chain': chain, 'consent_version': consent,
                          'products': [{'name': name} for name in names]}).encode()
        meta = []
        body = b''.join(self.app({'REQUEST_METHOD': 'POST', 'PATH_INFO': path,
                                  'CONTENT_TYPE': 'application/json', 'CONTENT_LENGTH': str(len(raw)),
                                  'wsgi.input': io.BytesIO(raw)}, lambda status, headers: meta.append(status)))
        self.assertEqual(meta, [status])
        return json.loads(body)

    def test_first_request_searches_and_returns_then_reuses_cache(self):
        with patch('live_lookup.fetch', return_value={}) as fetch, patch('live_lookup.lookup_lenta', return_value=[self.row]) as lookup:
            first = self.call()
            self.assertEqual(first['results'][0]['status'], 'official_exact')
            self.assertEqual(first['results'][0]['category'], self.row['category'])
            self.assertEqual(first['inserted'], 1)
            second = self.call()
            self.assertEqual(second['results'], first['results'])
            self.assertEqual(second['inserted'], 0)
            self.assertEqual(lookup.call_count, 1)
            self.assertEqual(fetch.call_count, 1)
        with connect(self.path) as db:
            self.assertEqual(json.loads(db.execute("SELECT body FROM catalog_snapshots WHERE chain='lenta'").fetchone()[0])['products'][0]['name'], self.row['name'])
            self.assertEqual(db.execute('SELECT basis FROM observation_categories').fetchone()[0], 'official_exact')

    def test_no_cross_chain_or_inferred_rule_match(self):
        with connect(self.path) as db:
            catalog.publish(db, [self.row], {'lenta', 'magnit', 'auchan', 'perekrestok', 'pyaterochka'})
        with patch('live_lookup.lookup_lenta') as lookup:
            for chain in ('magnit', 'auchan', 'perekrestok', 'pyaterochka'):
                self.assertEqual(self.call(chain)['results'][0]['status'], 'source_unavailable')
            lookup.assert_not_called()

    def test_all_five_caches_have_separate_paths(self):
        rows = [dict(self.row, chain=chain, category=[chain + ' category'],
                     source_url='https://' + host + '/catalog/proof')
                for chain, host in catalog.HOSTS.items()]
        with connect(self.path) as db:
            catalog.publish(db, rows, set(catalog.HOSTS))
        with patch('live_lookup.lookup_lenta') as lookup:
            for chain in catalog.HOSTS:
                result = self.call(chain)
                self.assertEqual(result['chain'], chain)
                self.assertEqual(result['results'][0]['category'], [chain + ' category'])
                self.assertEqual(result['results'][0]['status'], 'official_exact')
            lookup.assert_not_called()

    def test_failure_retains_observation_and_never_resolves_by_guess(self):
        with patch('live_lookup.fetch', side_effect=TimeoutError):
            result = self.call(names=('Молоко 930мл', 'Неизвестный продукт'))
        self.assertTrue(all(row['status'] == 'source_unavailable' and 'category' not in row for row in result['results']))
        with connect(self.path) as db:
            self.assertEqual(db.execute('SELECT COUNT(*) FROM observations').fetchone()[0], 2)
            self.assertEqual(db.execute('SELECT COUNT(*) FROM observation_categories').fetchone()[0], 0)

    def test_live_search_requires_new_consent(self):
        with patch('live_lookup.fetch') as fetch:
            for version in (1, 2, 3):
                result = self.call(consent=version, status='400 Bad Request')
                self.assertEqual(result, {'code': 'consent_required'})
            fetch.assert_not_called()
        with connect(self.path) as db:
            self.assertEqual(db.execute('SELECT COUNT(*) FROM observations').fetchone()[0], 0)

    def test_old_endpoint_does_not_change_contract(self):
        with patch('live_lookup.lookup_lenta') as lookup:
            self.assertEqual(self.call(path='/v1/unknown-products', consent=3), {'accepted': 1, 'inserted': 1})
            lookup.assert_not_called()

    def test_live_discovery_preserves_existing_catalog(self):
        previous = dict(self.row, name='Ранее известный товар')
        with connect(self.path) as db:
            catalog.publish(db, [previous], {'lenta'})
        with patch('live_lookup.fetch', return_value={}), patch('live_lookup.lookup_lenta', return_value=[self.row]):
            self.call()
        with connect(self.path) as db:
            self.assertEqual(db.execute("SELECT COUNT(*) FROM catalog_products WHERE chain='lenta'").fetchone()[0], 2)

    def test_not_found_is_not_a_classification(self):
        with patch('live_lookup.fetch', return_value={}), patch('live_lookup.lookup_lenta', return_value=[]):
            result = self.call()
        row = result['results'][0]
        self.assertEqual(row['status'], 'not_found')
        self.assertEqual(row['suggestion']['confidence'],'approximate')
        self.assertNotIn('category',row)

    def test_rule_response_and_metrics_all_chains(self):
        self.app = Application(self.path)
        for chain in catalog.HOSTS:
            name = 'Моцарелла 200г' if chain in ('perekrestok','pyaterochka') else 'Молоко 1л'
            row = self.call(chain,[name])['results'][0]
            self.assertEqual(row['suggestion']['basis'],'name_rule')
        with connect(self.path) as db:
            self.assertEqual(db.execute('SELECT sum(hints),sum(exact) FROM daily_metrics').fetchone(),(5,0))

    def test_retry_once_after_deadline(self):
        from retry_catalog import retry
        self.app = Application(self.path)
        self.call()
        (self.path.parent/'retry-stores.json').write_text('{"lenta_store":71}',encoding='utf8')
        with patch('live_lookup.fetch',return_value={}),patch('live_lookup.lookup_lenta',return_value=[self.row]) as lookup:
            retry(self.path)
            self.assertFalse(lookup.called)
            with connect(self.path) as db:
                db.execute("UPDATE retry_catalog SET due=0")
            retry(self.path)
            retry(self.path)
            self.assertEqual(lookup.call_count,1)
        with connect(self.path) as db:
            self.assertEqual(db.execute('SELECT count(*) FROM retry_catalog').fetchone()[0],0)
            self.assertEqual(db.execute('SELECT sum(requests) FROM daily_metrics').fetchone()[0],1)


class GimaRecognitionTests(unittest.TestCase):
    def test_gima_cache_does_not_create_short_name_alias_or_cross_chain_match(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'catalog.sqlite3'
            app = Application(path, auchan_merchant=3)
            row = {'chain': 'auchan', 'name': 'Молоко 2,5%, 930 мл', 'product_id': '218787',
                   'category': ['Молочные продукты, яйца', 'Молоко'],
                   'source_url': 'https://www.auchan.ru/product/moloko-930/'}
            def call(chain='auchan', pid='218787'):
                raw = json.dumps({'chain': chain, 'consent_version': 4,
                                  'products': [{'name': 'МОЛ', 'product_id': pid}]}).encode()
                return json.loads(b''.join(app({'REQUEST_METHOD': 'POST', 'PATH_INFO': '/v1/recognize-products',
                    'CONTENT_TYPE': 'application/json', 'CONTENT_LENGTH': str(len(raw)),
                    'wsgi.input': io.BytesIO(raw)}, lambda status, headers: self.assertEqual(status, '200 OK'))))
            with patch('live_lookup.lookup_auchan', return_value=[row]) as lookup:
                first = call(); second = call()
                self.assertEqual(first['results'], second['results'])
                self.assertEqual(first['results'][0]['name'], 'МОЛ')
                self.assertEqual(first['results'][0]['product_id'], '218787')
                self.assertEqual(first['results'][0]['product_name'], row['name'])
                self.assertEqual(lookup.call_count, 1)
                self.assertEqual(lookup.call_args.kwargs['product_id'], '218787')
            with patch('live_lookup.lookup_auchan', return_value=[]):
                self.assertEqual(call(pid='999')['results'][0]['status'], 'not_found')
            self.assertEqual(call(chain='magnit')['results'][0]['status'], 'source_unavailable')
            with connect(path) as db:
                self.assertIsNone(db.execute("SELECT 1 FROM catalog_products WHERE name_key='мол'").fetchone())
                self.assertEqual(db.execute("SELECT COUNT(*) FROM catalog_identities").fetchone()[0], 1)
                self.assertEqual(db.execute("SELECT basis FROM observation_categories LIMIT 1").fetchone()[0], 'official_id')
            catalog.resolve(path)
            with connect(path) as db:
                self.assertEqual(db.execute("SELECT basis FROM observation_categories WHERE chain='auchan' AND basis='official_id'").fetchone(), ('official_id',))

if __name__ == '__main__':
    unittest.main()


class MagnitRecognitionTests(unittest.TestCase):
    def test_live_snapshot_cache_and_isolation(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'catalog.sqlite3'
            app = Application(path, magnit_store=992301)
            row = {'chain': 'magnit', 'name': 'Молоко 930мл', 'category': ['Молочный прилавок', 'Молоко и сливки'],
                   'source_url': 'https://magnit.ru/product/1899800733'}
            def call(chain='magnit', product_id=''):
                raw = json.dumps({'chain': chain, 'consent_version': 4,
                                  'products': [{'name': row['name'], **({'product_id': product_id} if product_id else {})}]}).encode()
                return json.loads(b''.join(app({'REQUEST_METHOD': 'POST', 'PATH_INFO': '/v1/recognize-products',
                    'CONTENT_TYPE': 'application/json', 'CONTENT_LENGTH': str(len(raw)), 'wsgi.input': io.BytesIO(raw)},
                    lambda status, headers: self.assertEqual(status, '200 OK'))))
            with patch('live_lookup.magnit_fetch', return_value={}) as fetch, patch('live_lookup.lookup_magnit', return_value=[row]) as lookup:
                first = call(); second = call()
                self.assertEqual(first['results'], second['results'])
                self.assertEqual(first['results'][0]['category'], row['category'])
                self.assertEqual(lookup.call_count, 1); self.assertEqual(fetch.call_count, 1)
                self.assertEqual(call('auchan')['results'][0]['status'], 'source_unavailable')
                self.assertEqual(call(product_id='other')['results'][0]['status'], 'source_unavailable')
            with connect(path) as db:
                snapshot = json.loads(db.execute("SELECT body FROM catalog_snapshots WHERE chain='magnit'").fetchone()[0])
                self.assertEqual(snapshot['products'][0]['category'], row['category'])
            with patch('live_lookup.magnit_fetch', side_effect=TimeoutError):
                # A different database has no cached match and must retain the observation.
                app = Application(Path(tmp) / 'empty.sqlite3', magnit_store=992301)
                self.assertEqual(call()['results'][0]['status'], 'source_unavailable')
