"""Exercise the failed-check HTTP flow on a running, loopback Skill Relay instance."""

import argparse
from http.cookiejar import CookieJar
import json
from pathlib import Path
from time import monotonic
from urllib.parse import urlsplit
from urllib.request import HTTPCookieProcessor, Request, build_opener


def evaluate(address, fixture=None):
    url = urlsplit(address)
    if url.scheme != 'http' or url.hostname not in ('127.0.0.1', 'localhost') or url.username or url.path not in ('', '/'):
        raise ValueError('Use the local Skill Relay address.')
    browser = build_opener(HTTPCookieProcessor(CookieJar()))

    def api(route, body=None):
        path = address.rstrip('/') + '/api/' + route
        if body is not None:
            req = Request(path, json.dumps(body).encode(), {'Content-Type': 'application/json'})
        else:
            req = Request(path)
        with browser.open(req, timeout=50) as response:
            return json.load(response)

    api('profile', {'goal': 'kotlin-api', 'months': 24, 'minutes': 20, 'known': []})
    initial = api('state')
    cases = json.loads((fixture or Path(__file__).with_name('failed-check-cases.json')).read_text())
    rows = []
    for example in cases:
        start = monotonic()
        result = api('check-coach', {'report': example['report'], 'approach': example['approach'],
                                    'stepId': initial['plan']['next']['id']})
        advice = result['advice']
        if result['check'] != initial['plan']['next']['passCheck']:
            raise ValueError('Coaching returned a different pass check.')
        chosen = advice.get('probe', {}).get('id')
        rows.append({
            'id': example['id'], 'case': example['report'].split()[2],
            'preferred': example['preferred'], 'selected': chosen,
            'match': chosen == example['preferred'], 'ms': round((monotonic() - start) * 1000),
            'advice': advice,
        })
    if api('state') != initial:
        raise ValueError('Asking for advice changed the saved state.')
    return rows


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('address')
    parser.add_argument('--cases', type=Path)
    args = parser.parse_args()
    print(json.dumps(evaluate(args.address, args.cases), indent=2))
