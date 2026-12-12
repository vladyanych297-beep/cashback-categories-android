import io,json,sqlite3,tempfile,unittest
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
from server import Application,validate,connect

class Tests(unittest.TestCase):
 def setUp(self):
  self.tmp=tempfile.TemporaryDirectory();self.path=Path(self.tmp.name)/'db';self.app=Application(self.path)
 def tearDown(self): self.tmp.cleanup()
 def call(self,value,method='POST',path='/v1/unknown-products',mime='application/json'):
  raw=json.dumps(value,ensure_ascii=False).encode();meta=[]
  body=b''.join(self.app({'REQUEST_METHOD':method,'PATH_INFO':path,'CONTENT_TYPE':mime,'CONTENT_LENGTH':str(len(raw)),'wsgi.input':io.BytesIO(raw)},lambda s,h:meta.append(s)))
  return meta[0],json.loads(body)
 def batch(self,chain='magnit'):
  return {'chain':chain,'consent_version':1,'products':[{'name':'Товар для проверки','product_id':'123'}]}
 def test_insert_and_repeat(self):
  self.assertEqual(self.call(self.batch())[1]['inserted'],1);self.assertEqual(self.call(self.batch())[1]['inserted'],0)
 def test_chain_isolation(self):
  self.call(self.batch());self.call(self.batch('lenta'))
  with connect(self.path) as db:self.assertEqual(db.execute('select count(*) from observations').fetchone()[0],2)
 def test_consent(self):
  for v in [0,True,None]:
   x=self.batch();x['consent_version']=v;self.assertTrue(self.call(x)[0].startswith('400'))
 def test_extra_personal_fields_rejected(self):
  x=self.batch();x['phone']='test';self.assertTrue(self.call(x)[0].startswith('400'))
  x=self.batch();x['products'][0]['receipt_id']='private';self.assertTrue(self.call(x)[0].startswith('400'))
 def test_invalid_values_atomic(self):
  x=self.batch();x['products'].append({'name':'a@b.ru'});self.assertTrue(self.call(x)[0].startswith('400'))
  with connect(self.path) as db:self.assertEqual(db.execute('select count(*) from observations').fetchone()[0],0)
 def test_boundaries(self):
  for change in [{'chain':[]},{'products':[]},{'products':[{'name':'x'*301}]},{'products':[{'name':'Valid','barcode':'bad'}]}]:
   x=self.batch();x.update(change);self.assertTrue(self.call(x)[0].startswith('400'))
 def test_not_publicly_readable(self):
  self.assertTrue(self.call({},'GET')[0].startswith('405'));self.assertTrue(self.call({},'GET','/export')[0].startswith('404'))
 def test_persistence(self):
  self.call(self.batch());self.app=Application(self.path);self.assertEqual(self.call(self.batch())[1]['inserted'],0)
 def test_race(self):
  with ThreadPoolExecutor(max_workers=8) as pool:r=list(pool.map(lambda _:self.call(self.batch()),range(20)))
  self.assertEqual(sum(v[1]['inserted'] for v in r),1)
 def test_health(self):self.assertEqual(self.call({},'GET','/health')[1],{'status':'ok'})

if __name__=='__main__':unittest.main(verbosity=2)
