import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import urllib.error
import catalog
from server import Application, connect, validate

class CatalogTest(unittest.TestCase):
 def setUp(self):
  self.tmp=tempfile.TemporaryDirectory(); self.path=Path(self.tmp.name)/'db';self.app=Application(self.path)
 def tearDown(self): self.tmp.cleanup()
 def row(self, chain='magnit', name='Молоко 3,2% 1 л', path=None):
  return {'chain':chain,'name':name,'category':path or ['Молочный прилавок','Молоко'], 'source_url':'https://'+catalog.HOSTS[chain]+'/catalog/milk'}
 def call(self,chain='magnit',etag=None,method='GET'):
  meta=[];env={'PATH_INFO':'/v1/catalog/'+chain,'REQUEST_METHOD':method}
  if etag:env['HTTP_IF_NONE_MATCH']=etag
  body=b''.join(self.app(env,lambda status,headers:meta.append((status,dict(headers)))))
  return meta[0],body
 def publish(self,rows,chains={'magnit'}):
  with connect(self.path) as db:return catalog.publish(db,rows,chains)
 def test_consent_upgrade(self):
  self.assertEqual(len(validate({'chain':'magnit','consent_version':2,'products':[{'name':'Молоко 1л'}]})),1)
 def test_no_catalog_yet(self):self.assertTrue(self.call()[0][0].startswith('503'))
 def test_snapshot_and_etag(self):
  self.publish([self.row()]);(status,headers),body=self.call();self.assertEqual(status,'200 OK');self.assertEqual(json.loads(body)['products'][0]['category'],['Молочный прилавок','Молоко'])
  self.assertEqual(self.call(etag=headers['ETag'])[0][0],'304 Not Modified');self.assertEqual(self.call(etag=headers['ETag'])[1],b'')
  self.publish([self.row()]);self.assertEqual(self.call()[0][1]['ETag'],headers['ETag'])
 def test_chain_isolation(self):
  self.publish([self.row(),self.row('lenta',path=['Молочные продукты'])],{'magnit','lenta'})
  self.assertTrue(self.call('lenta')[0][0].startswith('200'))
  self.assertTrue(self.call('auchan')[0][0].startswith('503'))
  self.assertTrue(self.call('../observations')[0][0].startswith('404'))
  self.assertTrue(self.call(method='POST')[0][0].startswith('405'))
 def test_private_observation_not_published(self):
  rows=validate({'chain':'magnit','consent_version':1,'products':[{'name':'Private observation'}]})
  with connect(self.path) as db: db.executemany('INSERT INTO observations(key,chain,name,product_id,barcode,first_seen) VALUES(?,?,?,?,?,?)',rows)
  self.publish([self.row()]);self.assertNotIn(b'Private observation',self.call()[1])
 def test_conflict_and_common_path(self):
  self.publish([self.row(path=['Молочный прилавок','Молоко']),self.row(path=['Молочный прилавок','Новинки'])]);self.assertEqual(json.loads(self.call()[1])['products'][0]['category'],['Молочный прилавок'])
  self.publish([self.row(),self.row(path=['Другой отдел'])]);self.assertEqual(json.loads(self.call()[1])['products'],[])
 def test_invalid_is_atomic(self):
  self.publish([self.row()]);before=self.call()[1]
  for change in [{'source_url':'https://evil.example/catalog'},{'category':[]},{'name':'bad\nname'},{'name':'  '}]:
   row=self.row();row.update(change)
   with self.assertRaises(ValueError):self.publish([row])
   self.assertEqual(self.call()[1],before)
 def test_resolver_exact_not_fuzzy_and_no_human(self):
  self.publish([self.row()])
  names=['МОЛОКО 3,2% 1 л','Молоко 2,5% 1 л']
  with connect(self.path) as db:
   for name in names:
    db.executemany('INSERT INTO observations(key,chain,name,product_id,barcode,first_seen) VALUES(?,?,?,?,?,?)',validate({'chain':'magnit','consent_version':1,'products':[{'name':name}]}))
  self.assertEqual(catalog.resolve(self.path),{'resolved':2,'pending':0})
 def test_missing_snapshot_keeps_names_pending(self):
  with connect(self.path) as db:
   db.executemany('INSERT INTO observations(key,chain,name,product_id,barcode,first_seen) VALUES(?,?,?,?,?,?)',validate({'chain':'lenta','consent_version':2,'products':[{'name':'Молоко 1л'}]}))
  self.assertEqual(catalog.resolve(self.path),{'resolved':0,'pending':1})
  self.assertTrue(self.call('lenta')[0][0].startswith('503'))

if __name__=='__main__':unittest.main(verbosity=2)
