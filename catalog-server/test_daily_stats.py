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

    def test_daily_audience(self):
        with connect(self.path) as db:
            audience = self.app.audience
            for ip,build,chain in [('192.0.2.1','free/1.4.31','auchan'),
                    ('::ffff:192.0.2.1','free/1.4.30','magnit'),
                    ('2001:db8::2','free/1.4.31','lenta'),
                    ('192.0.2.3','test/1.4.31','lenta'),
                    ('192.0.2.4','','lenta'),('127.0.0.1','free/1.4.31','magnit')]:
                env = {'REMOTE_ADDR':ip,'HTTP_X_CASHBACK_BUILD':build}
                audience.count(db,env,daily_stats.accept(db,env,chain,1,1))
            self.assertEqual(db.execute('SELECT audience,missing FROM daily_audience').fetchone(),(2,1))
            report = daily_stats.report(db,self.day)
            self.assertIn('≈ 2',report)
            self.assertNotIn('192.0.2.',report)
            old = audience.key
            audience.day -= daily_stats.timedelta(days=1)
            audience.expire()
            self.assertFalse(audience.seen)
            self.assertNotEqual(old,audience.key)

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
