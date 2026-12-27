import tempfile, unittest
from pathlib import Path
from io import StringIO
import server, x5_import, catalog


class ImportTest(unittest.TestCase):
    def test_isolation_and_rejection(self):
        with tempfile.TemporaryDirectory() as folder:
            path=Path(folder)/'test.sqlite3'
            server.initialize(path)
            for chain in ('pyaterochka','perekrestok'):
                url='https://'+catalog.HOSTS[chain]+'/test-only'
                csv='chain,name,category,source_url\n'+chain+',Тестовая строка,Отдел > Группа,'+url+'\n'
                with server.connect(path) as db:
                    self.assertEqual(x5_import.merge(db,chain,StringIO(csv)),1)
                    with self.assertRaises(ValueError):
                        x5_import.merge(db,chain,StringIO(csv.replace(url,'https://example.org/test')))
                    self.assertEqual(catalog.classify(db,chain,'Тестовая строка')['basis'],'official_exact')
            with server.connect(path) as db:
                self.assertEqual(db.execute('SELECT count(*) FROM catalog_products').fetchone()[0],2)
