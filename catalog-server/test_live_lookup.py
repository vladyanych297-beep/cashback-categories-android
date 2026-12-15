import json
from pathlib import Path
import unittest
from unittest.mock import patch, MagicMock
import live_lookup


class LentaSourceTests(unittest.TestCase):
    def fixture(self):
        return {'categories': [
            {'id': 3, 'parentId': 0, 'name': 'Молочные продукты, яйцо'},
            {'id': 128, 'parentId': 3, 'name': 'Молоко'}]}, {'items': [
                {'id': 80424, 'name': 'Молоко пастеризованное ПРОСТОКВАШИНО 2,5%, без змж, 930мл',
                 'categoryId': 3, 'slug': 'moloko-past-pitevoe-25-pet-bez-zmzh-rossiya-930ml'}]}

    def test_explicit_category_not_search_facet(self):
        tree, page = self.fixture()
        page['categories'] = [{'id': 25733, 'name': 'Молоко пастеризованное'}]
        name = page['items'][0]['name']
        rows = live_lookup.lenta_rows(name, page, tree)
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]['category'], ['Молочные продукты, яйцо'])
        self.assertEqual(rows[0]['chain'], 'lenta')
        self.assertEqual(rows[0]['source_url'], 'https://lenta.com/product/moloko-past-pitevoe-25-pet-bez-zmzh-rossiya-930ml-80424/')

    def test_exact_identity_only(self):
        tree, page = self.fixture()
        for query in ['Молоко', page['items'][0]['name'].replace('930мл', '950мл'),
                      page['items'][0]['name'].replace('2,5%', '3,2%')]:
            self.assertEqual(live_lookup.lenta_rows(query, page, tree), [])

    def test_nfkc_case_and_whitespace(self):
        tree, page = self.fixture()
        name = '  ' + page['items'][0]['name'].upper().replace(' ', '  ') + ' '
        self.assertEqual(len(live_lookup.lenta_rows(name, page, tree)), 1)

    def test_missing_category_or_ambiguous_path(self):
        tree, page = self.fixture()
        name = page['items'][0]['name']
        page['items'][0]['categoryId'] = 999
        self.assertEqual(live_lookup.lenta_rows(name, page, tree), [])
        page['items'][0]['categoryId'] = 128
        tree['categories'].append({'id': 128, 'parentId': 3, 'name': 'Другая категория'})
        self.assertEqual(live_lookup.lenta_rows(name, page, tree), [])

    def test_cycle_and_missing_parent(self):
        tree, page = self.fixture()
        name = page['items'][0]['name']
        page['items'][0]['categoryId'] = 128
        tree['categories'][0]['parentId'] = 128
        self.assertEqual(live_lookup.lenta_rows(name, page, tree), [])
        tree['categories'][0]['parentId'] = 999
        self.assertEqual(live_lookup.lenta_rows(name, page, tree), [])

    def test_slug_is_not_an_external_url(self):
        tree, page = self.fixture()
        page['items'][0]['slug'] = '//attacker.invalid/x'
        self.assertEqual(live_lookup.lenta_rows(page['items'][0]['name'], page, tree), [])

    def test_redirect_is_not_followed(self):
        self.assertIsNone(live_lookup.NoRedirect().redirect_request(None, None, 302, '', {}, 'https://other.invalid'))

    def test_upstream_response_is_bounded(self):
        response = MagicMock()
        response.__enter__.return_value = response
        response.status = 200
        response.geturl.return_value = live_lookup.BASE + 'categories?stores=71&channel=lo&retailBrand=lo'
        response.read.return_value = b'x' * (live_lookup.MAX_BYTES + 1)
        with patch('live_lookup.build_opener') as opener:
            opener.return_value.open.return_value = response
            with self.assertRaisesRegex(ValueError, 'too_large'):
                live_lookup.fetch('categories', 71)
        response.read.assert_called_once_with(live_lookup.MAX_BYTES + 1)

    def test_complete_official_path(self):
        # Optional direct-live verification is separate; unit tests require no network.
        tree, page = self.fixture()
        page['items'][0]['categoryId'] = 128
        self.assertEqual(live_lookup.lenta_rows(page['items'][0]['name'], page, tree)[0]['category'],
                         ['Молочные продукты, яйцо', 'Молоко'])

if __name__ == '__main__':
    unittest.main()


class AuchanTests(unittest.TestCase):
    def page(self, name='Молоко 2,5%, 930 мл', path=None):
        return {'items': [{'products': [{'name': name, 'code': 'moloko-930', 'categoryNames': path or ['Молочные продукты, яйца', 'Молоко']}]}]}

    def test_exact_official_path(self):
        rows = live_lookup.auchan_rows('Молоко 2,5%, 930 мл', self.page())
        self.assertEqual(rows[0]['category'], ['Молочные продукты, яйца', 'Молоко'])
        self.assertEqual(rows[0]['chain'], 'auchan')

    def test_variant_and_missing_category_not_guessed(self):
        self.assertEqual(live_lookup.auchan_rows('Молоко 3,2%, 930 мл', self.page()), [])
        page = self.page(); del page['items'][0]['products'][0]['categoryNames']
        self.assertEqual(live_lookup.auchan_rows('Молоко 2,5%, 930 мл', page), [])

    def test_path_controls_rejected(self):
        with self.assertRaises(ValueError):
            live_lookup.auchan_rows('Молоко 2,5%, 930 мл', self.page(path=['Молоко\n']))

    def test_gima_identity_not_receipt_name_similarity(self):
        page = self.page(); page['items'][0]['products'][0]['gimaId'] = '218787'
        rows = live_lookup.auchan_rows('МОЛ 2.5', page, product_id='218787')
        self.assertEqual(rows[0]['product_id'], '218787')
        self.assertEqual(rows[0]['name'], 'Молоко 2,5%, 930 мл')
        self.assertEqual(live_lookup.auchan_rows('Молоко 2,5%, 930 мл', page, product_id='999'), [])

    def test_conflicting_names_for_same_gima_are_not_identified(self):
        page = self.page(); product = page['items'][0]['products'][0]; product['gimaId'] = '218787'
        page['items'][0]['products'].append(dict(product, name='Молоко другой объём'))
        self.assertEqual(live_lookup.auchan_rows('МОЛ', page, product_id='218787'), [])

    def test_external_product_code_rejected(self):
        page = self.page(); page['items'][0]['products'][0]['code'] = '//other.example/'
        self.assertEqual(live_lookup.auchan_rows('Молоко 2,5%, 930 мл', page), [])


class MagnitSourceTests(unittest.TestCase):
    name = 'Молоко Простоквашино пастеризованное 2.5% 930мл'
    path = ['Молочный прилавок', 'Молоко, масло, яйца', 'Молоко и сливки']
    def tree(self):
        return {'items': [{'id': 1, 'name': self.path[0], 'children': [
            {'id': 2, 'name': self.path[1], 'children': [{'id': 64039, 'name': self.path[2]}]}]},
            {'id': 10, 'name': 'Молоко по акции', 'children': [{'id': 11, 'name': 'Молоко'}]}]}
    def page(self):
        return {'category': {'id': 64039, 'title': self.path[-1], 'wasPredicted': False},
                'items': [{'id': '1899800733', 'name': self.name}]}
    def test_candidate_uses_actual_path_not_campaign(self):
        rows = live_lookup.magnit_categories(self.tree(), self.name)
        self.assertIn((64039, self.path), rows)
        self.assertFalse(any(key in (10, 11) for key, path in rows))
    def test_ambiguous_parent_cannot_certify_descendant(self):
        tree = self.tree(); tree['items'].append({'id': 1, 'name': 'Бакалея'})
        self.assertEqual(live_lookup.magnit_categories(tree, self.name), [])
    def test_membership_requires_own_category_and_unpredicted_result(self):
        for field, value in [('id', 64047), ('id', True), ('title', 'Яйца'), ('wasPredicted', True), ('wasPredicted', None)]:
            page = self.page(); page['category'][field] = value
            self.assertEqual(live_lookup.magnit_rows(self.name, page, 64039, self.path), [])
        self.assertEqual(live_lookup.magnit_rows(self.name, self.page(), 64039, []), [])
    def test_exact_name_not_changed_volume_or_fat(self):
        for name in ['Молоко', self.name.replace('930мл', '950мл'), self.name.replace('2.5%', '3.2%')]:
            self.assertEqual(live_lookup.magnit_rows(name, self.page(), 64039, self.path), [])
        self.assertEqual(live_lookup.magnit_rows(self.name.upper(), self.page(), 64039, self.path)[0]['category'], self.path)
    def test_source_is_derived_only_from_numeric_own_id(self):
        for value in ['https://other.invalid', 1899800733, '', '../x']:
            page = self.page(); page['items'][0]['id'] = value
            self.assertEqual(live_lookup.magnit_rows(self.name, page, 64039, self.path), [])
        self.assertEqual(live_lookup.magnit_rows(self.name, self.page(), 64039, self.path)[0]['source_url'],
                         'https://magnit.ru/product/1899800733')
    def test_short_search_does_not_relax_exact_name(self):
        with patch('live_lookup.magnit_fetch', return_value=self.page()) as fetch:
            rows = live_lookup.lookup_magnit(self.name, 992301, self.tree())
        self.assertEqual(rows[0]['name'], self.name)
        body = fetch.call_args.args[2]
        self.assertLessEqual(len(body['term']), 40)
        self.assertEqual(body['categories'], [64039])
        self.assertEqual(body['pagination'], {'limit': 5, 'offset': 0})
    def test_missing_candidates_never_guess(self):
        with patch('live_lookup.magnit_fetch') as fetch:
            self.assertEqual(live_lookup.lookup_magnit('Неизвестный артикул', 992301, self.tree()), [])
            fetch.assert_not_called()
    def response(self, raw):
        response = MagicMock(); response.__enter__.return_value = response
        response.status = 200
        response.geturl.return_value = 'https://magnit.ru/webgate/v3/categories/store/992301?storetype=1&catalogtype=1'
        response.read.return_value = raw
        return response
    def test_gzip_and_response_limits(self):
        import gzip
        with patch('live_lookup.build_opener') as opener:
            opener.return_value.open.return_value = self.response(gzip.compress(json.dumps(self.tree()).encode()))
            self.assertEqual(live_lookup.magnit_fetch(992301, 1), self.tree())
            for raw in [b'x' * (live_lookup.MAX_BYTES + 1), gzip.compress(b'x' * (live_lookup.MAX_BYTES + 1))]:
                opener.return_value.open.return_value = self.response(raw)
                with self.assertRaisesRegex(ValueError, 'too_large'):
                    live_lookup.magnit_fetch(992301, 1)
    def test_redirect_or_nonobject_rejected(self):
        with patch('live_lookup.build_opener') as opener:
            response = self.response(b'{}'); response.geturl.return_value = 'https://other.invalid/'
            opener.return_value.open.return_value = response
            with self.assertRaisesRegex(ValueError, 'unexpected'):
                live_lookup.magnit_fetch(992301, 1)
            opener.return_value.open.return_value = self.response(b'[]')
            with self.assertRaisesRegex(ValueError, 'invalid'):
                live_lookup.magnit_fetch(992301, 1)
