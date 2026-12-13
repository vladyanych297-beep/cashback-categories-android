import json,tempfile,threading,unittest,urllib.request,urllib.error,subprocess,sys
from pathlib import Path
from waitress import create_server
from server import Application,connect
import catalog
class HTTPTest(unittest.TestCase):
 def test_http_and_backups(self):
  with tempfile.TemporaryDirectory() as d:
   data=Path(d);app=Application(data/'catalog.sqlite3')
   server=create_server(app,host='127.0.0.1',port=0,threads=2)
   t=threading.Thread(target=server.run,daemon=True);t.start()
   base='http://127.0.0.1:'+str(server.effective_port)
   try:
    self.assertEqual(json.load(urllib.request.urlopen(base+'/health'))['status'],'ok')
    b=json.dumps({'chain':'magnit','consent_version':1,'products':[{'name':'=Synthetic test'}]}).encode()
    req=urllib.request.Request(base+'/v1/unknown-products',data=b,headers={'Content-Type':'application/json'})
    self.assertEqual(json.load(urllib.request.urlopen(req))['inserted'],1)
    self.assertEqual(json.load(urllib.request.urlopen(req))['inserted'],0)
    with connect(data/'catalog.sqlite3') as db:
     catalog.publish(db,[{'chain':'magnit','name':'Молоко 1л','category':['Молочный прилавок','Молоко'],'source_url':'https://magnit.ru/catalog/milk'}],{'magnit'})
    with urllib.request.urlopen(base+'/v1/catalog/magnit') as response:
     self.assertEqual(json.load(response)['products'][0]['name'],'Молоко 1л');etag=response.headers['ETag']
    with self.assertRaises(urllib.error.HTTPError) as caught:urllib.request.urlopen(urllib.request.Request(base+'/v1/catalog/magnit',headers={'If-None-Match':etag}))
    self.assertEqual(caught.exception.code,304);caught.exception.close()
    with self.assertRaises(urllib.error.HTTPError) as caught:urllib.request.urlopen(base+'/v1/catalog/lenta')
    self.assertEqual(caught.exception.code,410);caught.exception.close()
   finally:
    server.task_dispatcher.shutdown();server.close();t.join(timeout=3)
   for command in ['backup','export']:
    subprocess.run([sys.executable,str(Path(__file__).with_name('server.py')),command,'--data',str(data)],check=True)
   backups=list((data/'backups').glob('*.sqlite3'));self.assertEqual(len(backups),1)
   with connect(backups[0]) as db:self.assertEqual(db.execute('select count(*) from observations').fetchone()[0],1)
   self.assertEqual(len(list((data/'exports').glob('*.csv'))),5)
   self.assertIn("'=Synthetic",(data/'exports'/'magnit.csv').read_text(encoding='utf-8-sig'))
if __name__=='__main__':unittest.main(verbosity=2)
