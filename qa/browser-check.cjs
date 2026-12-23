process.chdir(require('node:path').resolve(__dirname, '..'));
const { chromium } = require('playwright');
const fs = require('node:fs');
const assert = require('node:assert/strict');
const BASE = process.env.QA_BASE || 'http://127.0.0.1:8080';
const results = [], pageErrors = [], failedRequests = [];
const screenshots = 'docs/screenshots';
fs.mkdirSync(screenshots, { recursive: true });
async function record(name, task) {
  try { await task(); results.push({ case: name, result: 'PASS' }); console.log('PASS', name); }
  catch (e) { results.push({ case: name, result: 'FAIL', detail: e.message }); throw e; }
}
async function settled(page) {
  await page.waitForLoadState('networkidle');
  await page.locator('main').waitFor();
}
async function navigate(page, route) {
  await page.goto(`${BASE}/?qa=${Date.now()}#${route}`);
  await settled(page);
}
async function login(page, username, password) {
  await navigate(page, '/login');
  await page.locator('input[autocomplete="username"]').fill(username);
  await page.locator('input[autocomplete="current-password"]').fill(password);
  await page.getByRole('button', { name: '登录云集', exact: true }).click();
  await page.waitForURL(url => !url.hash.startsWith('#/login'));
  await settled(page);
}
async function readApi(page, endpoint) {
  return page.evaluate(async endpoint => {
    const response = await fetch('/api' + endpoint, { headers: { Authorization: 'Bearer ' + localStorage.getItem('yunji-token') } });
    if (!response.ok) throw new Error(endpoint + ': ' + response.status);
    return response.json();
  }, endpoint);
}
async function confirm(page) {
  const responsePromise = page.waitForResponse(response => response.url().includes('/api/') && response.request().method() === 'POST');
  await page.getByRole('dialog').getByRole('button', { name: '确认', exact: true }).click();
  const response = await responsePromise;
  assert.ok(response.ok(), await response.text());
  await settled(page);
}
(async () => {
  const browser = await chromium.launch({ channel: 'msedge', headless: true });
  const contexts = [];
  const newPage = async viewport => {
    const context = await browser.newContext({ viewport: viewport || { width: 1440, height: 1000 }, deviceScaleFactor: 1 });
    contexts.push(context);
    const page = await context.newPage();
    page.on('pageerror', error => pageErrors.push(error.message));
    page.on('response', response => { if (response.status() >= 400) failedRequests.push({ url: response.url(), status: response.status() }); });
    return page;
  };
  const buyer = await newPage();
  try {
    for (const route of ['/', '/products', '/products/1', '/announcements', '/login']) {
      await record('公开页面 ' + route, async () => {
        await navigate(buyer, route);
        assert.ok((await buyer.locator('main').innerText()).length > 80);
        assert.equal(await buyer.locator('img').evaluateAll(images => images.filter(i => !i.complete || i.naturalWidth === 0).length), 0, '商品图片加载失败');
      });
    }
    await navigate(buyer, '/');
    await buyer.screenshot({ path: `${screenshots}/home.png`, fullPage: false });
    await record('买家从登录页登录', () => login(buyer, 'buyer', 'buyer123'));
    for (const route of ['/cart', '/orders', '/favorites', '/coupons', '/addresses', '/profile']) {
      await record('买家页面 ' + route, async () => {
        await navigate(buyer, route);
        assert.ok((await buyer.locator('main h1').innerText()).length > 0);
      });
    }
    await record('界面新增收货地址', async () => {
      await navigate(buyer, '/addresses');
      await buyer.getByRole('button', { name: '新增地址', exact: true }).click();
      const dialog = buyer.getByRole('dialog');
      await dialog.getByLabel('收货人', { exact: true }).fill('浏览器验收');
      await dialog.getByLabel('联系电话', { exact: true }).fill('13800138001');
      await dialog.getByLabel('省 / 直辖市', { exact: true }).fill('湖南省');
      await dialog.getByLabel('城市', { exact: true }).fill('长沙市');
      await dialog.getByLabel('区 / 县', { exact: true }).fill('天心区');
      await dialog.getByLabel('详细地址', { exact: true }).fill('测试园区 1 号楼 101 室');
      await dialog.getByRole('button', { name: '保存地址', exact: true }).click();
      await dialog.waitFor({ state: 'hidden' });
      assert.ok((await readApi(buyer, '/addresses')).some(a => a.recipient === '浏览器验收'));
    });
    let order;
    await record('商品详情加入购物车并下单', async () => {
      await navigate(buyer, '/products/1');
      await buyer.getByRole('button', { name: '立即购买', exact: true }).click();
      await buyer.waitForURL(url => url.hash.startsWith('#/cart'));
      await settled(buyer);
      await buyer.getByLabel('选择本店全部商品', { exact: true }).check();
      await buyer.getByRole('button', { name: '确认结算', exact: true }).click();
      await buyer.getByRole('dialog').getByRole('button', { name: '提交订单', exact: true }).click();
      await buyer.waitForURL(url => url.hash.includes('/orders?order='));
      await settled(buyer);
      const id = Number(new URLSearchParams(new URL(buyer.url()).hash.split('?')[1]).get('order'));
      order = await readApi(buyer, '/orders/' + id);
      assert.equal(order.status, 'UNPAID');
      await buyer.getByRole('dialog').getByRole('button', { name: '关闭', exact: true }).click();
      await buyer.getByLabel('搜索订单', { exact: true }).fill(order.orderNo);
    });
    await record('订单页模拟支付', async () => {
      await buyer.getByRole('button', { name: '模拟支付', exact: true }).click();
      await confirm(buyer);
      assert.equal((await readApi(buyer, '/orders/' + order.id)).status, 'PAID');
    });
    const merchant = await newPage();
    await record('商家登录与工作台', () => login(merchant, 'merchant', 'merchant123'));
    await merchant.screenshot({ path: `${screenshots}/merchant-dashboard.png`, fullPage: false });
    for (const route of ['/merchant/products', '/merchant/orders']) {
      await record('商家页面 ' + route, async () => { await navigate(merchant, route); assert.ok((await merchant.locator('main h1').innerText()).length > 0); });
    }
    await record('商家界面发货', async () => {
      await merchant.getByLabel('搜索订单', { exact: true }).fill(order.orderNo);
      await merchant.getByRole('button', { name: '填写发货', exact: true }).click();
      const dialog = merchant.getByRole('dialog');
      await dialog.getByLabel('物流公司', { exact: true }).fill('顺丰速运模拟');
      await dialog.getByLabel('物流单号', { exact: true }).fill('SF-QA-20261016');
      await dialog.getByRole('button', { name: '确认提交', exact: true }).click();
      await dialog.waitFor({ state: 'hidden' });
      assert.equal((await readApi(buyer, '/orders/' + order.id)).status, 'SHIPPED');
    });
    await record('买家界面收货并评价', async () => {
      await navigate(buyer, '/orders');
      await buyer.getByLabel('搜索订单', { exact: true }).fill(order.orderNo);
      await buyer.getByRole('button', { name: '确认收货', exact: true }).click();
      await confirm(buyer);
      await buyer.getByRole('button', { name: '评价商品', exact: true }).click();
      const dialog = buyer.getByRole('dialog');
      await dialog.getByLabel('评价内容', { exact: true }).fill('浏览器完整流程验收，商品体验和页面交互符合预期。');
      await dialog.getByRole('button', { name: '确认提交', exact: true }).click();
      await dialog.waitFor({ state: 'hidden' });
      const final = await readApi(buyer, '/orders/' + order.id);
      assert.equal(final.status, 'COMPLETED');
      assert.ok(final.items.some(item => item.reviewed));
      await buyer.screenshot({ path: `${screenshots}/buyer-orders.png`, fullPage: false });
    });
    const admin = await newPage();
    await record('管理员登录与数据概览', () => login(admin, 'admin', 'admin123'));
    await admin.screenshot({ path: `${screenshots}/admin-dashboard.png`, fullPage: false });
    for (const route of ['/admin/products', '/admin/orders', '/admin/users', '/admin/categories', '/admin/announcements', '/admin/coupons', '/admin/audit']) {
      await record('管理页面 ' + route, async () => { await navigate(admin, route); assert.ok((await admin.locator('main h1').innerText()).length > 0); });
    }
    await record('手机布局无页面横向溢出', async () => {
      await buyer.setViewportSize({ width: 390, height: 844 });
      for (const route of ['/', '/products', '/cart', '/orders']) {
        await navigate(buyer, route);
        assert.equal(await buyer.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false, '手机页面溢出 ' + route);
      }
      await navigate(buyer, '/');
      await buyer.screenshot({ path: `${screenshots}/mobile-home.png`, fullPage: false });
      await admin.setViewportSize({ width: 390, height: 844 });
      await navigate(admin, '/admin');
      assert.equal(await admin.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false, '手机后台溢出');
    });
    await record('页面无JavaScript异常和失败资源请求', async () => {
      assert.deepEqual(pageErrors, []);
      assert.deepEqual(failedRequests, []);
    });
  } catch (e) {
    console.error(e.stack);
    await buyer.screenshot({ path: 'docs/test-evidence/browser-failure.png', fullPage: true }).catch(() => {});
    process.exitCode = 1;
  } finally {
    fs.writeFileSync('docs/test-evidence/browser-results.json', JSON.stringify({ browser: 'Microsoft Edge via Playwright', baseUrl: BASE, passed: results.filter(r => r.result === 'PASS').length, failed: results.filter(r => r.result === 'FAIL').length, results, pageErrors, failedRequests }, null, 2));
    await browser.close();
  }
})();
