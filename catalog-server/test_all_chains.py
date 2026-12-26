import json
import test_catalog
import unittest
from server import connect,validate
import catalog
class AllChainsTest(unittest.TestCase):
 setUp=test_catalog.CatalogTest.setUp
 tearDown=test_catalog.CatalogTest.tearDown
 call=test_catalog.CatalogTest.call
 publish=test_catalog.CatalogTest.publish
 def test_five_feeds_and_separate_taxonomies(self):
  self.publish([],set(catalog.HOSTS))
  for chain in catalog.HOSTS:
   (status,_),body=self.call(chain);self.assertEqual(status,'200 OK');value=json.loads(body)
   self.assertEqual(value['chain'],chain);self.assertGreater(len(value['rules']),10)
 def test_name_rule_and_not_ingredient_or_cross_chain(self):
  self.publish([],set(catalog.HOSTS))
  with connect(self.path) as db:
   for chain in catalog.HOSTS:
    found=catalog.classify(db,chain,'Молоко 3,2% 1л')
    self.assertIsNotNone(found);self.assertEqual(found['basis'],'name_rule')
   self.assertNotEqual(catalog.classify(db,'magnit','Молоко 1л')['category'],catalog.classify(db,'pyaterochka','Молоко 1л')['category'])
   self.assertIn('Хлеб',str(catalog.classify(db,'pyaterochka','Багет чесночный')['category']))
   self.assertIn('Сладости',str(catalog.classify(db,'pyaterochka','Шоколад молочный')['category']))
   self.assertIsNone(catalog.classify(db,'lenta','АБВГ 123'))
   for name in ['Соковыжималка','Рисование','Мясорубка','Хлебница']:
    self.assertIsNone(catalog.classify(db,'lenta',name))
 def test_all_five_observations_get_private_category(self):
  self.publish([],set(catalog.HOSTS))
  with connect(self.path) as db:
   for chain in catalog.HOSTS:
    db.executemany('INSERT INTO observations(key,chain,name,product_id,barcode,first_seen) VALUES(?,?,?,?,?,?)',validate({'chain':chain,'consent_version':3,'products':[{'name':'Молоко частное название 1л'}]}))
  self.assertEqual(catalog.resolve(self.path),{'resolved':5,'pending':0})
  with connect(self.path) as db:self.assertEqual(db.execute("SELECT COUNT(*) FROM observation_categories WHERE basis='name_rule' AND category!=''").fetchone()[0],5)
  for chain in catalog.HOSTS:self.assertNotIn('частное'.encode(),self.call(chain)[1])

 def test_receipt_rules_and_private_report(self):
  self.publish([],set(catalog.HOSTS))
  with connect(self.path) as db:
   for chain in catalog.HOSTS:
    for name in ['Домик в деревне молоко 3,2%', 'СМЕТ. 20% 300Г', 'Кеф.1%', 'EPICA Йог. клубника','Твор. 5%']:
     self.assertEqual(catalog.classify(db,chain,name)['basis'],'name_rule', (name,chain))
    for name in ['Молокоотсос ручной','Йогуртница','Сметанник']:
     self.assertIsNone(catalog.classify(db,chain,name))
    db.executemany('INSERT INTO observations(key,chain,name,product_id,barcode,first_seen) VALUES(?,?,?,?,?,?)',validate({'chain':chain,'consent_version':4,'products':[{'name':'АБВГ контрольный товар'},{'name':'СМЕТ. 20% 300Г'}]}))
  self.assertEqual(catalog.resolve(self.path),{'resolved':5,'pending':5})
  report=catalog.write_report(self.path)
  for store in report['stores'].values():
   self.assertEqual((store['total'],store['by_name'],store['pending']),(2,1,1))
   self.assertEqual(store['items'][0]['name'],'АБВГ контрольный товар')
