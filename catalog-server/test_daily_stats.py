import io
import json
from datetime import datetime
import tempfile
import unittest
from pathlib import Path

import catalog
import daily_stats
from server import Application, connect


class DailyStatsTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.path = Path(tmp.name)/'catalog.sqlite3'
        self.app = Application(self.path)
        self.day = datetime.now(daily_stats.MSK).date()
        with connect(self.path) as db:
            catalog.publish(db,[{'chain':'magnit','name':'Тестовое молоко','category':['Молоко'],
                'source_url':'https://magnit.ru/catalog/fixture'}],{'magnit'})

    def request(self, build='', endpoint='recognize-products', consent=4):
        raw = json.dumps({'chain':'magnit','consent_version':consent,
            'products':[{'name':'Тестовое молоко'}, {'name':'Тестовый товар'}]}).encode()
        return self.app({'REQUEST_METHOD':'POST','PATH_INFO':'/v1/'+endpoint,
            'CONTENT_TYPE':'application/json','CONTENT_LENGTH':str(len(raw)),
            'HTTP_X_CASHBACK_BUILD':build,'wsgi.input':io.BytesIO(raw)},lambda s,h:None)

    def test_success_and_isolation(self):
        for build in ('test/1.4.27','free/1.4.27','private-value',''):
            self.assertEqual(json.loads(b''.join(self.request(build)))['results'][0]['status'],'official_exact')
        with connect(self.path) as db:
            data = db.execute('SELECT edition,requests,added,replies,matched_replies,exact,unmatched FROM daily_metrics ORDER BY edition').fetchall()
            self.assertEqual(data,[('free',1,0,1,1,1,1),('test',1,2,1,1,1,1),('unknown',2,0,2,2,2,2)])
            message = daily_stats.report(db,self.day)
            for private in ('Тестовое молоко','Тестовый товар','private-value'):
                self.assertNotIn(private,message)
            self.assertIn('повторных 6',message)
            self.assertIn('Магнит · 0 / 1 / 0 / 1',message)

    def test_interrupted_and_legacy(self):
        reply = self.request('test/1.4.27')
        next(reply)
        reply.close()
        b''.join(self.request(endpoint='unknown-products'))
        b''.join(self.request(consent=0))
        with connect(self.path) as db:
            self.assertEqual(db.execute('SELECT sum(requests),sum(replies),sum(queued),sum(matched_replies) FROM daily_metrics').fetchone(),(2,1,1,0))
