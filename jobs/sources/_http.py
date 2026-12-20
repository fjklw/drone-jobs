import time

import requests
import urllib3

urllib3.disable_warnings(urllib3.exceptions.InsecureRequestWarning)

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/130.0 Safari/537.36")

_session = requests.Session()
_session.headers.update({"User-Agent": UA, "Accept-Language": "ko-KR,ko;q=0.9"})
TIMEOUT = (8, 25)   # (접속, 응답) 초. 접속이 막힌 사이트에서 오래 기다리지 않도록 접속은 짧게


def get(url, params=None, delay=0.5, **kw):
    time.sleep(delay)
    r = _session.get(url, params=params, timeout=TIMEOUT, **kw)
    if r.status_code >= 400:
        r.raise_for_status()
    if not r.encoding or r.encoding.lower() == "iso-8859-1":
        r.encoding = r.apparent_encoding
    return r


def post(url, data=None, delay=0.5, **kw):
    time.sleep(delay)
    r = _session.post(url, data=data, timeout=TIMEOUT, **kw)
    r.raise_for_status()
    if not r.encoding or r.encoding.lower() == "iso-8859-1":
        r.encoding = r.apparent_encoding
    return r
