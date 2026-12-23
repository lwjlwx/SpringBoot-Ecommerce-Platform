"""Black-box acceptance checks against a local disposable demo database.

Run: python scripts/api-smoke.py --url http://127.0.0.1:8080 --output work/api-results.json
Creates uniquely named test users/products/orders. Do not use against a production database.
"""
import argparse
import concurrent.futures
import json
import time
import threading
import urllib.error
import urllib.request
import uuid
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--url', default='http://127.0.0.1:8080')
    parser.add_argument('--output', default='api-results.json')
    args = parser.parse_args()
    results = []
    suffix = uuid.uuid4().hex[:8]

    def call(method, path, data=None, token=None, expected=200):
        headers = {'Content-Type': 'application/json'}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        request = urllib.request.Request(args.url + '/api' + path,
                                         data=None if data is None else json.dumps(data).encode(),
                                         headers=headers, method=method)
        try:
            with urllib.request.urlopen(request, timeout=20) as response:
                status, raw = response.status, response.read()
        except urllib.error.HTTPError as error:
            status, raw = error.code, error.read()
        body = json.loads(raw) if raw else None
        acceptable = expected if isinstance(expected, tuple) else (expected,)
        assert status in acceptable, f'{method} {path}: expected {acceptable}, got {status}: {body}'
        return body

    def check(name, fn):
        start = time.perf_counter()
        try:
            fn()
            results.append({'case': name, 'result': 'PASS', 'durationMs': round((time.perf_counter() - start) * 1000)})
            print('PASS', name)
        except Exception as error:
            results.append({'case': name, 'result': 'FAIL', 'detail': str(error)})
            print('FAIL', name, str(error))
            raise

    def login(username, password):
        return call('POST', '/auth/login', {'username': username, 'password': password})['token']

    def register(tag):
        response = call('POST', '/auth/register', {'username': tag + suffix, 'password': 'TestPass123!', 'nickname': '验收测试用户'}, expected=(200, 201))
        return response['token'], response['user']['id']

    def address(token):
        created = call('POST', '/addresses', {'recipient': '测试收件人', 'phone': '13800138000', 'province': '湖南省', 'city': '长沙市', 'district': '天心区', 'detail': '测试园区一号', 'isDefault': True}, token, (200, 201))
        return created['id'] if isinstance(created, dict) and 'id' in created else call('GET', '/addresses', token=token)[0]['id']

    def add_cart(token, product, quantity):
        call('POST', '/cart', {'productId': product, 'quantity': quantity}, token, (200, 201))
        return next(item['id'] for item in call('GET', '/cart', token=token) if item['productId'] == product)

    def create_product(name, stock, merchant, admin, category):
        product = call('POST', '/merchant/products', {'name': name, 'subtitle': '接口验收专用', 'description': '这是用于验证服务端事务和权限的本地测试商品。', 'price': 39.90, 'originalPrice': 59.90, 'stock': stock, 'image': '/images/book.svg', 'categoryId': category}, merchant, (200, 201))
        call('POST', f'/admin/products/{product["id"]}/review', {'approved': True, 'reason': ''}, admin)
        return product['id']

    try:
        check('公开健康检查', lambda: call('GET', '/health'))
        check('未登录用户无法读取购物车', lambda: call('GET', '/cart', expected=401))
        check('错误密码被拒绝', lambda: call('POST', '/auth/login', {'username': 'admin', 'password': 'wrong-password'}, expected=(400, 401)))
        merchant, admin = login('merchant', 'merchant123'), login('admin', 'admin123')
        buyer, buyer_id = register('qa')
        other, _ = register('qb')
        check('买家无权访问管理后台', lambda: call('GET', '/admin/users', token=buyer, expected=403))
        check('商家无权访问管理后台', lambda: call('GET', '/admin/users', token=merchant, expected=403))
        categories = call('GET', '/categories')
        product = create_product('验收商品' + suffix, 10, merchant, admin, categories[0]['id'])
        buyer_address = address(buyer)
        other_address = address(other)
        check('拒绝零数量购物车条目', lambda: call('POST', '/cart', {'productId': product, 'quantity': 0}, buyer, (400, 422)))
        cart_id = add_cart(buyer, product, 2)
        payload = {'addressId': buyer_address, 'cartItemIds': [cart_id], 'couponId': None, 'remark': '自动验收', 'requestKey': str(uuid.uuid4()), 'payAmount': 0.01}
        check('不能使用他人的收货地址', lambda: call('POST', '/orders', {**payload, 'addressId': other_address, 'requestKey': str(uuid.uuid4())}, buyer, (400, 403, 404)))
        order = call('POST', '/orders', payload, buyer, (200, 201))

        def amount_check():
            assert abs(float(order['payAmount']) - 79.8) < 0.001, '服务端未按商品价格计算应付金额'
        check('服务端计算金额并忽略客户端伪造应付金额', amount_check)
        def duplicate_check():
            replay = call('POST', '/orders', payload, buyer, (200, 201))
            assert replay['id'] == order['id']
            stock = call('GET', f'/products/{product}')['stock']
            assert stock == 8, f'库存错误: {stock}'
        check('重复订单请求仅生成一单并仅扣减一次库存', duplicate_check)
        check('买家不能读取他人订单', lambda: call('GET', f'/orders/{order["id"]}', token=other, expected=(403, 404)))
        check('未支付订单不能提前收货', lambda: call('POST', f'/orders/{order["id"]}/receive', {}, buyer, (400, 409)))
        check('买家不能执行商家发货', lambda: call('POST', f'/merchant/orders/{order["id"]}/ship', {'carrier': '测试物流', 'trackingNo': 'TEST123456789'}, buyer, 403))
        check('订单模拟支付成功', lambda: call('POST', f'/orders/{order["id"]}/pay', {}, buyer))
        check('商家录入物流并发货', lambda: call('POST', f'/merchant/orders/{order["id"]}/ship', {'carrier': '测试物流', 'trackingNo': 'TEST123456789'}, merchant))
        check('买家确认收货', lambda: call('POST', f'/orders/{order["id"]}/receive', {}, buyer))
        review = {'orderItemId': order['items'][0]['id'], 'rating': 5, 'content': '完整交易流程验收通过，界面与后端状态一致。'}
        check('完成订单可以评价', lambda: call('POST', f'/orders/{order["id"]}/reviews', review, buyer, (200, 201)))
        check('同一订单商品不能重复评价', lambda: call('POST', f'/orders/{order["id"]}/reviews', review, buyer, (400, 409)))

        cart_id = add_cart(buyer, product, 1)
        refund_order = call('POST', '/orders', {'addressId': buyer_address, 'cartItemIds': [cart_id], 'requestKey': str(uuid.uuid4())}, buyer, (200, 201))
        call('POST', f'/orders/{refund_order["id"]}/pay', {}, buyer)
        check('买家申请退款', lambda: call('POST', f'/orders/{refund_order["id"]}/refund', {'reason': '测试退款流程'}, buyer))
        check('商家批准退款', lambda: call('POST', f'/merchant/orders/{refund_order["id"]}/refund', {'approved': True}, merchant))
        def refund_stock_check():
            assert call('GET', f'/products/{product}')['stock'] == 8
            assert call('GET', f'/orders/{refund_order["id"]}', token=buyer)['status'] == 'REFUNDED'
        check('退款后订单状态与库存恢复一致', refund_stock_check)

        race_product = create_product('库存竞争' + suffix, 1, merchant, admin, categories[0]['id'])
        cart_a = add_cart(buyer, race_product, 1)
        cart_b = add_cart(other, race_product, 1)
        start_barrier = threading.Barrier(2, timeout=10)
        def place(token, addr_id, cart_item):
            start_barrier.wait()
            return call('POST', '/orders', {'addressId': addr_id, 'cartItemIds': [cart_item], 'requestKey': str(uuid.uuid4())}, token, (200, 201, 400, 409))
        def race_check():
            with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
                a = pool.submit(place, buyer, buyer_address, cart_a)
                b = pool.submit(place, other, other_address, cart_b)
                outcomes = [a.result(), b.result()]
            success = [r for r in outcomes if r and 'orderNo' in r]
            assert len(success) == 1, f'预期一单成功，实际{len(success)}单'
            assert call('GET', f'/products/{race_product}')['stock'] == 0
        check('两个买家并发争抢最后一件库存不超卖', race_check)
        call('POST', f'/admin/users/{buyer_id}/status', {'enabled': False}, admin)
        check('禁用用户现有会话失效', lambda: call('GET', '/cart', token=buyer, expected=(401, 403)))
        call('POST', f'/admin/users/{buyer_id}/status', {'enabled': True}, admin)
    finally:
        output = Path(args.output)
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps({'baseUrl': args.url, 'passed': sum(x['result'] == 'PASS' for x in results), 'failed': sum(x['result'] == 'FAIL' for x in results), 'results': results}, ensure_ascii=False, indent=2), encoding='utf-8')
    print(f'All {len(results)} checks passed.')


if __name__ == '__main__':
    main()
