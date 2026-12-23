"""Exercise order timelines, support workflows and notifications on a disposable local database.

Creates unique test accounts and an order; never run against a production database.
Example: python scripts/service-upgrade-check.py --url http://127.0.0.1:8091
"""
import argparse
import concurrent.futures
import json
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--url', default='http://127.0.0.1:8091')
    parser.add_argument('--output', default='service-upgrade-results.json')
    args = parser.parse_args()
    results = []
    suffix = uuid.uuid4().hex[:12]

    def call(method, path, data=None, token=None, expected=200):
        headers = {'Content-Type': 'application/json'}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        req = urllib.request.Request(args.url + '/api' + path, headers=headers, method=method,
                                     data=None if data is None else json.dumps(data).encode())
        try:
            with urllib.request.urlopen(req, timeout=25) as response:
                status, raw = response.status, response.read()
        except urllib.error.HTTPError as error:
            status, raw = error.code, error.read()
        body = json.loads(raw) if raw else None
        acceptable = expected if isinstance(expected, tuple) else (expected,)
        assert status in acceptable, f'{method} {path}: {status}, expected {acceptable}: {body}'
        return body

    def check(name, fn):
        start = time.perf_counter()
        try:
            fn()
            results.append({'case': name, 'result': 'PASS', 'durationMs': round((time.perf_counter()-start)*1000)})
            print('PASS', name)
        except Exception as error:
            results.append({'case': name, 'result': 'FAIL', 'detail': str(error)})
            raise

    def eq(actual, expected):
        assert actual == expected, f'{actual!r} != {expected!r}'

    def login(username, password):
        return call('POST', '/auth/login', {'username': username, 'password': password})['token']

    def register(tag):
        return call('POST', '/auth/register', {'username': tag+suffix, 'password': 'TestPass123!',
                                              'nickname': '服务验收用户'+tag})

    try:
        buyer = register('svc')['token']
        other = register('svcother')['token']
        merchant = login('merchant', 'merchant123')
        merchant2 = login('merchant2', 'merchant123')
        admin = login('admin', 'admin123')
        address = call('POST', '/addresses', {'recipient': '服务验证', 'phone': '13800138000',
                       'province': '浙江省', 'city': '杭州市', 'district': '西湖区',
                       'detail': '测试地址1号', 'isDefault': True}, buyer)
        product = next(p for p in call('GET', '/products?size=60')['content']
                       if p['merchantName'] == '云集数码旗舰店' and p['stock'] > 0)
        call('POST', '/cart', {'productId': product['id'], 'quantity': 1}, buyer)
        line = call('GET', '/cart', token=buyer)[0]
        request = {'addressId': address['id'], 'cartItemIds': [line['id']], 'couponId': None,
                   'remark': '售后增强验收', 'requestKey': str(uuid.uuid4())}
        order = call('POST', '/orders', request, buyer)
        order_id = order['id']
        timeline_path = f'/orders/{order_id}/timeline'
        initial_timeline = call('GET', timeline_path, token=buyer)
        check('新订单生成持久化时间线', lambda: eq(len(initial_timeline), 1))

        def repeat_order():
            eq(call('POST', '/orders', request, buyer)['id'], order_id)
            eq(call('GET', timeline_path, token=buyer), initial_timeline)
        check('幂等下单不重复写入订单节点', repeat_order)
        check('其他买家不能读取订单时间线', lambda: call('GET', timeline_path, token=other, expected=403))
        check('其他商家不能读取订单时间线', lambda: call('GET', timeline_path, token=merchant2, expected=403))
        check('归属商家与管理员可读时间线', lambda: eq(call('GET', timeline_path, token=merchant),
                                                                  call('GET', timeline_path, token=admin)))
        check('未登录不能读取消息或工单', lambda: (call('GET', '/notifications', expected=401),
                                                           call('GET', '/support/tickets', expected=401)))
        ticket_body = {'orderId': order_id, 'subject': '咨询包装与配送 '+suffix,
                       'category': 'LOGISTICS', 'content': '请确认包装完整并告知配送安排，中文与 emoji 📦。'}
        check('无法对他人订单发起工单', lambda: call('POST', '/support/tickets', ticket_body, other, expected=403))
        check('商家不能以买家身份创建工单', lambda: call('POST', '/support/tickets', ticket_body, merchant, expected=403))
        check('拒绝非法工单分类', lambda: call('POST', '/support/tickets', {**ticket_body, 'category': 'UNKNOWN'}, buyer, expected=400))
        ticket = call('POST', '/support/tickets', ticket_body, buyer)
        ticket_id = ticket['id']
        ticket_path = f'/support/tickets/{ticket_id}'

        def created():
            detail = call('GET', ticket_path, token=buyer)
            eq(detail['status'], 'OPEN')
            eq(detail['messages'][0]['content'], ticket_body['content'])
            assert any(t['id'] == ticket_id for t in call('GET', '/support/tickets', token=merchant))
            assert any(t['id'] == ticket_id for t in call('GET', '/support/tickets', token=admin))
        check('工单正文中文emoji入库且三方可见', created)

        def isolated():
            for token in (other, merchant2):
                assert not any(t['id'] == ticket_id for t in call('GET', '/support/tickets', token=token))
                call('GET', ticket_path, token=token, expected=403)
                call('POST', ticket_path+'/messages', {'content': '越权消息'}, token, expected=403)
        check('工单列表详情回复严格按归属隔离', isolated)
        check('拒绝空白回复', lambda: call('POST', ticket_path+'/messages', {'content': '   '}, buyer, expected=400))
        check('买家不能代替商家标记已解决', lambda: call('POST', ticket_path+'/status', {'status': 'RESOLVED'}, buyer, expected=(400,403)))
        call('POST', ticket_path+'/status', {'status': 'PROCESSING'}, merchant)
        call('POST', ticket_path+'/messages', {'content': '已核实包装，后续将通过订单页面更新配送进度。'}, merchant)
        check('商家处理和回复实际保存', lambda: eq(call('GET', ticket_path, token=buyer)['messages'][-1]['senderRole'], 'MERCHANT'))
        notifications = call('GET', '/notifications', token=buyer)
        notice = next(n for n in notifications['items'] if n.get('ticketId') == ticket_id)
        check('商家回复产生关联工单的买家通知', lambda: (eq(notice['read'], False), eq(notifications['unreadCount'] > 0, True)))
        check('他人不能将买家消息标记已读', lambda: call('POST', f'/notifications/{notice["id"]}/read', token=other, expected=403))
        call('POST', f'/notifications/{notice["id"]}/read', token=buyer)
        check('单条消息已读状态持久化', lambda: eq(next(n for n in call('GET', '/notifications', token=buyer)['items'] if n['id'] == notice['id'])['read'], True))
        call('POST', ticket_path+'/status', {'status': 'RESOLVED'}, merchant)
        call('POST', ticket_path+'/status', {'status': 'OPEN'}, buyer)
        check('买家可重新打开已解决工单', lambda: eq(call('GET', ticket_path, token=buyer)['status'], 'OPEN'))
        call('POST', ticket_path+'/messages', {'content': '平台已介入并记录双方沟通。'}, admin)
        check('管理员介入留言保留角色身份', lambda: eq(call('GET', ticket_path, token=buyer)['messages'][-1]['senderRole'], 'ADMIN'))
        call('POST', ticket_path+'/status', {'status': 'CLOSED'}, buyer)
        check('关闭工单后禁止继续追加消息', lambda: call('POST', ticket_path+'/messages', {'content': '应被拒绝'}, merchant, expected=(400,409)))
        check('工单处理不会直接改变订单付款状态', lambda: eq(call('GET', f'/orders/{order_id}', token=buyer)['status'], 'UNPAID'))
        call('POST', f'/orders/{order_id}/pay', token=buyer)
        check('支付写入订单事件并拒绝重复支付', lambda: (eq(len(call('GET', timeline_path, token=buyer)), 2),
                    call('POST', f'/orders/{order_id}/pay', token=buyer, expected=(400,409)),
                    eq(len(call('GET', timeline_path, token=buyer)), 2)))
        call('POST', f'/merchant/orders/{order_id}/ship', {'carrier': '顺丰速运（模拟）', 'trackingNo': 'SF'+suffix.upper()}, merchant)
        call('POST', f'/orders/{order_id}/receive', token=buyer)
        check('发货收货节点按时间顺序返回', lambda: (eq(len(call('GET', timeline_path, token=buyer)),4),
                         eq([e['createdAt'] for e in call('GET', timeline_path, token=buyer)],
                            sorted(e['createdAt'] for e in call('GET', timeline_path, token=buyer)))))
        other_before = call('GET', '/notifications', token=merchant)
        call('POST', '/notifications/read-all', token=buyer)
        check('全部已读仅影响当前用户', lambda: (eq(call('GET', '/notifications', token=buyer)['unreadCount'],0),
                           eq(call('GET', '/notifications', token=merchant),other_before),
                           eq(call('GET', '/notifications?unreadOnly=true', token=buyer)['items'],[])))
        check('商品与订单历史图片统一使用本地真实照片', lambda: (eq(product['image'].startswith('/images/photos/'),True),
                           eq(call('GET', f'/orders/{order_id}', token=buyer)['items'][0]['image'].startswith('/images/photos/'),True)))
    finally:
        path = Path(args.output)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps({'suite':'service-upgrade', 'baseUrl':args.url,
                         'generatedAt':time.strftime('%Y-%m-%dT%H:%M:%S%z'),
                         'passed':sum(r['result']=='PASS' for r in results), 'total':len(results),
                         'results':results}, ensure_ascii=False, indent=2), encoding='utf-8')


if __name__ == '__main__':
    main()
