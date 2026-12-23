"""Additional HTTP acceptance checks for a disposable MySQL demo database.

Run after starting the application with its MySQL profile on the isolated test
database (never against a production or personal database):
  python scripts/mysql-concurrency-check.py --url http://127.0.0.1:8091 \
      --output docs/test-evidence/mysql-concurrency-results.json

This script creates random users, products, orders and a coupon and keeps them
as evidence. It requires the seeded admin account, or QA_ADMIN_USERNAME and
QA_ADMIN_PASSWORD environment variables. It does not change existing products.
HTTP alone cannot establish the database vendor: retain the corresponding JDBC
connection/server-version evidence with this report. Two-client barriers test
specific transaction races; this is not a load or capacity benchmark.
"""

import argparse
import concurrent.futures
from datetime import datetime, timedelta, timezone
from decimal import Decimal
import json
import os
from pathlib import Path
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--url', default='http://127.0.0.1:8091')
    parser.add_argument('--output', default='mysql-concurrency-results.json')
    args = parser.parse_args()
    base_url = args.url.rstrip('/')
    run_id = uuid.uuid4().hex[:12]
    results = []
    setup_error = None
    started_at = datetime.now(timezone.utc).isoformat()

    def raw_call(method, path, data=None, token=None):
        headers = {'Content-Type': 'application/json; charset=utf-8'}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        request = urllib.request.Request(
            base_url + '/api' + path,
            data=None if data is None else json.dumps(data, ensure_ascii=False).encode('utf-8'),
            headers=headers, method=method)
        try:
            with urllib.request.urlopen(request, timeout=35) as response:
                status, raw = response.status, response.read()
        except urllib.error.HTTPError as error:
            status, raw = error.code, error.read()
        try:
            body = json.loads(raw) if raw else None
        except (json.JSONDecodeError, UnicodeDecodeError):
            raise AssertionError(f'{method} {path}: non-JSON response, status={status}')
        return status, body

    def call(method, path, data=None, token=None, expected=(200, 201)):
        status, body = raw_call(method, path, data, token)
        assert status in expected, f'{method} {path}: HTTP {status}, {body}'
        return body

    def login(username, password):
        return call('POST', '/auth/login', {'username': username, 'password': password})['token']

    def buyer(tag):
        registered = call('POST', '/auth/register', {
            'username': f'mysql{tag}{run_id}', 'password': 'MysqlTest123!',
            'nickname': 'MySQL事务测试用户'})
        token = registered['token']
        address = call('POST', '/addresses', {
            'recipient': '联调收件人', 'phone': '13800138000', 'province': '湖南省',
            'city': '长沙市', 'district': '天心区', 'detail': '联调园区一号',
            'isDefault': True}, token)
        return {'id': registered['user']['id'], 'token': token, 'address': address['id']}

    def product(tag, stock=10):
        created = call('POST', '/merchant/products', {
            'name': f'MySQL联调{tag}{run_id}', 'subtitle': '专用一次性数据库事务测试',
            'description': '用于验证真实MySQL数据库的并发事务和库存一致性。',
            'price': 39.90, 'originalPrice': 59.90, 'stock': stock,
            'image': '/images/book.svg', 'categoryId': category_id}, merchant)
        call('POST', f'/admin/products/{created["id"]}/review',
             {'approved': True, 'reason': ''}, admin)
        return created['id']

    def stock(product_id):
        return call('GET', f'/products/{product_id}')['stock']

    def cart(who, product_id, quantity=1):
        call('POST', '/cart', {'productId': product_id, 'quantity': quantity}, who['token'])
        return next(row['id'] for row in call('GET', '/cart', token=who['token'])
                    if row['productId'] == product_id)

    def payload(who, cart_ids, coupon_id=None):
        return {'addressId': who['address'], 'cartItemIds': cart_ids,
                'couponId': coupon_id, 'remark': 'MySQL并发事务联调',
                'requestKey': str(uuid.uuid4())}

    def order(who, data):
        return call('POST', '/orders', data, who['token'])

    def pair(first, second):
        barrier = threading.Barrier(2, timeout=15)

        def start(fn):
            barrier.wait()
            return fn()

        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            futures = [pool.submit(start, fn) for fn in (first, second)]
            return [future.result(timeout=55) for future in futures]

    def race_evidence(responses):
        return [{'httpStatus': status, 'orderId': body.get('id'),
                 'orderStatus': body.get('status'), 'message': body.get('message')}
                for status, body in responses]

    def expect_single_success(responses):
        successes = [body for status, body in responses if status in (200, 201)]
        failures = [status for status, _ in responses if status not in (200, 201)]
        assert len(successes) == 1, f'Expected one success: {race_evidence(responses)}'
        assert failures == [400], f'Expected business-state rejection: {race_evidence(responses)}'
        return successes[0]

    def unicode_round_trip():
        who = buyer('unicode')
        nickname = '中文昵称🌟🛒'
        saved = call('PUT', '/auth/profile', {'nickname': nickname}, who['token'])
        loaded = call('GET', '/auth/me', token=who['token'])
        assert saved['nickname'] == loaded['nickname'] == nickname
        address_text = '中文地址🏡，二单元📦'
        call('PUT', f'/addresses/{who["address"]}', {
            'recipient': '张同学🌟', 'phone': '13800138000', 'province': '湖南省',
            'city': '长沙市', 'district': '天心区', 'detail': address_text,
            'isDefault': True}, who['token'])
        loaded_address = next(row for row in call('GET', '/addresses', token=who['token'])
                              if row['id'] == who['address'])
        assert loaded_address['detail'] == address_text
        assert loaded_address['recipient'] == '张同学🌟'
        return {'userId': who['id'], 'nickname': loaded['nickname'],
                'addressId': who['address'], 'detail': loaded_address['detail']}

    def same_request_key():
        who, product_id = buyer('idem'), product('幂等', 10)
        data = payload(who, [cart(who, product_id, 2)])
        responses = pair(
            lambda: raw_call('POST', '/orders', data, who['token']),
            lambda: raw_call('POST', '/orders', data, who['token']))
        assert all(status in (200, 201) for status, _ in responses), race_evidence(responses)
        assert responses[0][1]['id'] == responses[1][1]['id'], race_evidence(responses)
        orders = call('GET', '/orders', token=who['token'])
        assert len(orders) == 1
        assert stock(product_id) == 8
        assert call('GET', '/cart', token=who['token']) == []
        return {'responses': race_evidence(responses), 'orderCount': len(orders),
                'productId': product_id, 'stockBefore': 10, 'stockAfter': 8,
                'requestKey': data['requestKey']}

    def same_coupon():
        who = buyer('coupon')
        products = [product('优惠券甲', 5), product('优惠券乙', 5)]
        cart_ids = [cart(who, p) for p in products]
        coupon = call('POST', '/admin/coupons', {
            'name': '并发占用券' + run_id, 'code': 'MYSQL_' + run_id.upper(),
            'discount': 10, 'minAmount': 20,
            'expiresAt': (datetime.now(timezone.utc) + timedelta(days=2)).isoformat()}, admin)
        call('POST', f'/coupons/{coupon["id"]}/claim', {}, who['token'])
        data = [payload(who, [cart_id], coupon['id']) for cart_id in cart_ids]
        responses = pair(
            lambda: raw_call('POST', '/orders', data[0], who['token']),
            lambda: raw_call('POST', '/orders', data[1], who['token']))
        successful = expect_single_success(responses)
        assert Decimal(str(successful['discountAmount'])) == Decimal('10.00')
        assert Decimal(str(successful['payAmount'])) == Decimal('29.90')
        orders = call('GET', '/orders', token=who['token'])
        assert len(orders) == 1
        stocks = [stock(p) for p in products]
        assert sorted(stocks) == [4, 5]
        claim = next(row for row in call('GET', '/coupons', token=who['token'])
                     if row['id'] == coupon['id'])
        assert claim['claimed'] is True and claim['used'] is True
        remaining = call('GET', '/cart', token=who['token'])
        assert len(remaining) == 1
        assert remaining[0]['productId'] != successful['items'][0]['productId']
        return {'responses': race_evidence(responses), 'couponId': coupon['id'],
                'couponUsed': claim['used'], 'orderCount': len(orders),
                'productIds': products, 'stocksBefore': [5, 5], 'stocksAfter': stocks}

    def pay_against_cancel():
        who, product_id = buyer('paycancel'), product('支付取消', 10)
        placed = order(who, payload(who, [cart(who, product_id, 2)]))
        responses = pair(
            lambda: raw_call('POST', f'/orders/{placed["id"]}/pay', {}, who['token']),
            lambda: raw_call('POST', f'/orders/{placed["id"]}/cancel', {}, who['token']))
        expect_single_success(responses)
        final = call('GET', f'/orders/{placed["id"]}', token=who['token'])
        actual_product = call('GET', f'/products/{product_id}')
        assert final['status'] in ('PAID', 'CANCELLED')
        expected_stock, expected_sales = (8, 2) if final['status'] == 'PAID' else (10, 0)
        assert actual_product['stock'] == expected_stock
        assert actual_product['sales'] == expected_sales
        return {'responses': race_evidence(responses), 'orderId': placed['id'],
                'finalStatus': final['status'], 'productId': product_id,
                'stockBefore': 10, 'stockAfter': actual_product['stock'],
                'salesAfter': actual_product['sales']}

    def concurrent_refund_approval():
        who, product_id = buyer('refund'), product('退款恢复', 10)
        placed = order(who, payload(who, [cart(who, product_id, 3)]))
        call('POST', f'/orders/{placed["id"]}/pay', {}, who['token'])
        assert stock(product_id) == 7
        call('POST', f'/orders/{placed["id"]}/refund', {'reason': '并发退款批准测试'}, who['token'])
        path = f'/merchant/orders/{placed["id"]}/refund'
        responses = pair(
            lambda: raw_call('POST', path, {'approved': True}, merchant),
            lambda: raw_call('POST', path, {'approved': True}, merchant))
        expect_single_success(responses)
        final = call('GET', f'/orders/{placed["id"]}', token=who['token'])
        actual_product = call('GET', f'/products/{product_id}')
        assert final['status'] == 'REFUNDED'
        assert actual_product['stock'] == 10
        assert actual_product['sales'] == 0
        return {'responses': race_evidence(responses), 'orderId': placed['id'],
                'finalStatus': final['status'], 'productId': product_id,
                'stockBeforeRefund': 7, 'stockAfterRefund': actual_product['stock'],
                'salesAfterRefund': actual_product['sales']}

    def reversed_multi_product_cart():
        first, second = buyer('locka'), buyer('lockb')
        products = [product('锁序甲', 10), product('锁序乙', 10)]
        first_cart = [cart(first, p) for p in products]
        second_cart = [cart(second, p) for p in reversed(products)]
        first_data, second_data = payload(first, first_cart), payload(second, second_cart)
        responses = pair(
            lambda: raw_call('POST', '/orders', first_data, first['token']),
            lambda: raw_call('POST', '/orders', second_data, second['token']))
        assert all(status in (200, 201) for status, _ in responses), race_evidence(responses)
        assert responses[0][1]['id'] != responses[1][1]['id']
        for who, (_, placed) in zip((first, second), responses):
            assert placed['status'] == 'UNPAID'
            assert {item['productId'] for item in placed['items']} == set(products)
            assert all(item['quantity'] == 1 for item in placed['items'])
            assert len(call('GET', '/orders', token=who['token'])) == 1
            assert call('GET', '/cart', token=who['token']) == []
        stocks = [stock(p) for p in products]
        assert stocks == [8, 8]
        return {'responses': race_evidence(responses), 'productIds': products,
                'firstCartProductOrder': products, 'secondCartProductOrder': list(reversed(products)),
                'stocksBefore': [10, 10], 'stocksAfter': stocks}

    cases = [
        ('中文及emoji资料完整往返', unicode_round_trip),
        ('同买家同幂等键并发仅生成一单并扣减一次库存', same_request_key),
        ('同券两笔不同商品订单并发仅一笔占用', same_coupon),
        ('支付与取消并发后订单状态和库存一致', pay_against_cancel),
        ('同一退款并发批准仅恢复一次库存销量', concurrent_refund_approval),
        ('两个买家多商品逆序购物车并发均成功', reversed_multi_product_cart),
    ]
    try:
        assert call('GET', '/health').get('status') == 'UP'
        admin = login(os.environ.get('QA_ADMIN_USERNAME', 'admin'),
                      os.environ.get('QA_ADMIN_PASSWORD', 'admin123'))
        merchant_name = 'mysqlmerchant' + run_id
        call('POST', '/admin/users', {'username': merchant_name, 'password': 'MysqlMerchant123!',
                                    'nickname': 'MySQL独立联调商家', 'role': 'MERCHANT'}, admin)
        merchant = login(merchant_name, 'MysqlMerchant123!')
        categories = call('GET', '/categories')
        assert categories, 'The disposable database must include demo categories'
        category_id = categories[0]['id']
        for name, fn in cases:
            start = time.perf_counter()
            try:
                evidence = fn()
                result = {'case': name, 'result': 'PASS', 'evidence': evidence}
            except Exception as error:
                result = {'case': name, 'result': 'FAIL',
                          'detail': f'{type(error).__name__}: {error}'}
            result['durationMs'] = round((time.perf_counter() - start) * 1000)
            results.append(result)
            print(result['result'], name, result.get('detail', ''), flush=True)
    except Exception as error:
        setup_error = f'{type(error).__name__}: {error}'
        print('SETUP FAILED', setup_error, flush=True)
    finally:
        report = {
            'baseUrl': base_url, 'runId': run_id, 'startedAt': started_at,
            'finishedAt': datetime.now(timezone.utc).isoformat(),
            'scope': 'Disposable MySQL demo database; vendor requires separate JDBC evidence',
            'planned': len(cases), 'executed': len(results),
            'passed': sum(row['result'] == 'PASS' for row in results),
            'failed': sum(row['result'] == 'FAIL' for row in results),
            'notRun': len(cases) - len(results), 'setupError': setup_error, 'results': results,
        }
        output = Path(args.output)
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    print(f'{report["passed"]}/{len(cases)} checks passed. Evidence: {args.output}', flush=True)
    return 0 if report['passed'] == len(cases) and setup_error is None else 1


if __name__ == '__main__':
    sys.exit(main())
