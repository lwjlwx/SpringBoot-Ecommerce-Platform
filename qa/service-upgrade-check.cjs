const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const ROOT = process.env.YUNJI_PROJECT_ROOT || path.resolve(__dirname, '..');
const BASE = process.env.QA_BASE || 'http://127.0.0.1:8091';
const out = path.join(ROOT, 'docs/test-evidence');
const shots = path.join(ROOT, 'docs/screenshots/upgrade');
fs.mkdirSync(out, {recursive:true}); fs.mkdirSync(shots, {recursive:true});
const results = [], errors = [], badResponses = [];
async function check(name, task) {
  try { await task(); results.push({case:name,result:'PASS'}); console.log('PASS',name); }
  catch(e) { results.push({case:name,result:'FAIL',detail:e.message}); throw e; }
}
async function nav(page, route) {
  await page.goto(`${BASE}/?serviceQa=${Date.now()}#${route}`);
  await page.waitForLoadState('networkidle');
}
async function login(page, username, password) {
  await nav(page, '/login');
  await page.locator('input[autocomplete="username"]').fill(username);
  await page.locator('input[autocomplete="current-password"]').fill(password);
  await page.getByRole('button',{name:'登录云集',exact:true}).click();
  await page.waitForURL(url=>!url.hash.startsWith('#/login'));
  await page.waitForLoadState('networkidle');
}
async function api(page, route) {
  return page.evaluate(async route=>{
    const response = await fetch('/api'+route,{headers:{Authorization:'Bearer '+localStorage.getItem('yunji-token')}});
    if(!response.ok) throw new Error(`${route}: ${response.status}`);
    return response.json();
  }, route);
}
async function change(page, button) {
  await page.getByRole('button',{name:button,exact:true}).click();
  const response = page.waitForResponse(r=>r.request().method()==='POST' && r.url().includes('/status'));
  await page.getByRole('dialog').getByRole('button',{name:'确认',exact:true}).click();
  assert.ok((await response).ok());
  await page.waitForLoadState('networkidle');
}
async function noOverflow(page) {
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth+2),'存在页面横向溢出');
}
(async()=>{
  const browser = await chromium.launch({channel:'msedge',headless:true});
  const contexts=[];
  async function makePage(viewport={width:1440,height:1000}) {
    const context=await browser.newContext({viewport}); contexts.push(context);
    const page=await context.newPage();
    page.on('pageerror',e=>errors.push(e.message));
    page.on('response',r=>{if(r.status()>=400) badResponses.push({url:r.url(),status:r.status()});});
    return page;
  }
  const buyer=await makePage(), merchant=await makePage(), admin=await makePage();
  let order,ticketId;
  const subject='配送服务浏览器验收 '+Date.now();
  try {
    await check('真实摄影首页与商品图片加载',async()=>{
      await nav(buyer,'/');
      await buyer.locator('img').evaluateAll(async images=>{await Promise.all(images.map(i=>i.decode().catch(()=>{})));});
      const photos=await buyer.locator('img').evaluateAll(imgs=>imgs.filter(i=>i.src.includes('/images/photos/')).map(i=>({src:i.src,ok:i.complete&&i.naturalWidth>0})));
      assert.ok(photos.length>=8); assert.ok(photos.every(p=>p.ok));
      await noOverflow(buyer);
      await buyer.screenshot({path:path.join(shots,'home-desktop.png')});
    });
    await login(buyer,'buyer','buyer123');
    order=(await api(buyer,'/orders')).find(o=>o.merchantName==='云集数码旗舰店');
    assert.ok(order);
    await check('订单详情加载有权限的业务时间线',async()=>{
      await nav(buyer,`/orders?order=${order.id}`);
      await buyer.getByRole('dialog').waitFor();
      await buyer.getByText('订单进度记录',{exact:true}).waitFor();
      const events=await api(buyer,`/orders/${order.id}/timeline`);
      assert.ok(events.length>=1);
      await buyer.getByText(events[0].title,{exact:true}).waitFor();
      await buyer.screenshot({path:path.join(shots,'order-timeline.png')});
    });
    await check('买家从关联订单提交售后咨询',async()=>{
      await buyer.getByRole('link',{name:'联系商家 / 发起咨询',exact:true}).click();
      const dialog=buyer.getByRole('dialog',{name:'新建服务工单'});
      await dialog.waitFor();
      assert.equal(await dialog.locator('select').nth(0).inputValue(),String(order.id));
      await dialog.locator('select').nth(1).selectOption('LOGISTICS');
      await dialog.locator('input').fill(subject);
      await dialog.locator('textarea').fill('请协助确认包装与配送进度，期待妥善处理 📦。');
      const response=buyer.waitForResponse(r=>r.request().method()==='POST'&&r.url().endsWith('/support/tickets'));
      await dialog.getByRole('button',{name:'提交工单',exact:true}).click();
      const received=await response; assert.ok(received.ok()); ticketId=(await received.json()).id;
      await buyer.waitForURL(url=>url.hash.includes('ticket='+ticketId));
      await buyer.getByRole('region',{name:'工单对话'}).getByText(subject,{exact:true}).waitFor();
      await noOverflow(buyer);
    });
    await login(merchant,'merchant','merchant123');
    await check('商家受理工单并发送回复',async()=>{
      await nav(merchant,`/merchant/support?ticket=${ticketId}`);
      await change(merchant,'开始处理');
      await merchant.getByLabel('回复内容',{exact:true}).fill('已核实包装状态，我们会继续跟进配送，请留意订单记录。');
      const response=merchant.waitForResponse(r=>r.request().method()==='POST'&&r.url().endsWith('/messages'));
      await merchant.getByRole('button',{name:'发送回复',exact:true}).click();
      assert.ok((await response).ok());
      await merchant.getByText('已核实包装状态，我们会继续跟进配送，请留意订单记录。',{exact:true}).waitFor();
      assert.equal((await api(merchant,`/support/tickets/${ticketId}`)).status,'PROCESSING');
      await merchant.screenshot({path:path.join(shots,'merchant-support.png')});
    });
    await check('买家消息中心收到回复并跳转关联工单',async()=>{
      await nav(buyer,'/notifications');
      const card=buyer.locator('.notification-card').filter({hasText:subject}).first();
      await card.getByRole('button',{name:'查看工单'}).click();
      await buyer.waitForURL(url=>url.hash.includes('ticket='+ticketId));
      await buyer.getByText('已核实包装状态，我们会继续跟进配送，请留意订单记录。',{exact:true}).waitFor();
      await buyer.screenshot({path:path.join(shots,'buyer-support.png')});
    });
    await check('商家提交解决方案',async()=>{
      await change(merchant,'标记已解决');
      assert.equal((await api(merchant,`/support/tickets/${ticketId}`)).status,'RESOLVED');
    });
    await check('买家对未解决问题重新打开工单',async()=>{
      await nav(buyer,`/support?ticket=${ticketId}`);
      await change(buyer,'问题未解决，重新打开');
      assert.equal((await api(buyer,`/support/tickets/${ticketId}`)).status,'OPEN');
    });
    await login(admin,'admin','admin123');
    await check('管理员查看工单并参与三方沟通',async()=>{
      await nav(admin,`/admin/support?ticket=${ticketId}`);
      await admin.getByLabel('回复内容',{exact:true}).fill('平台已记录双方沟通，将继续协助解决本次订单问题。');
      const response=admin.waitForResponse(r=>r.request().method()==='POST'&&r.url().endsWith('/messages'));
      await admin.getByRole('button',{name:'发送回复',exact:true}).click();
      assert.ok((await response).ok());
      assert.equal((await api(admin,`/support/tickets/${ticketId}`)).messages.at(-1).senderRole,'ADMIN');
    });
    await check('手机售后对话、回复输入和返回列表可用',async()=>{
      await buyer.setViewportSize({width:390,height:844});
      await nav(buyer,`/support?ticket=${ticketId}`);
      await buyer.getByLabel('回复内容',{exact:true}).waitFor();
      await noOverflow(buyer);
      await buyer.screenshot({path:path.join(shots,'support-mobile.png'),fullPage:true});
      await buyer.getByRole('button',{name:'返回工单列表',exact:true}).click();
      await buyer.locator('.ticket-card').filter({hasText:subject}).click();
      await buyer.getByLabel('回复内容',{exact:true}).waitFor();
    });
    await buyer.setViewportSize({width:1440,height:1000});
    await check('买家关闭工单且回复入口撤销',async()=>{
      await change(buyer,'关闭工单');
      await buyer.getByText('工单已关闭',{exact:true}).waitFor();
      assert.equal(await buyer.getByLabel('回复内容',{exact:true}).count(),0);
      assert.equal((await api(buyer,`/support/tickets/${ticketId}`)).status,'CLOSED');
    });
    await check('工单状态筛选与搜索可定位记录',async()=>{
      await nav(merchant,'/merchant/support');
      await merchant.getByLabel('搜索服务工单',{exact:true}).fill(subject);
      await merchant.getByLabel('筛选工单状态',{exact:true}).selectOption('CLOSED');
      assert.equal(await merchant.locator('.ticket-card').count(),1);
    });
    await check('消息全部已读与未读筛选同步更新',async()=>{
      await nav(buyer,'/notifications');
      const unread=(await api(buyer,'/notifications')).unreadCount; assert.ok(unread>0);
      const response=buyer.waitForResponse(r=>r.request().method()==='POST'&&r.url().endsWith('/read-all'));
      await buyer.getByRole('button',{name:'全部标为已读',exact:true}).click();
      assert.ok((await response).ok());
      await buyer.getByRole('button',{name:/^仅看未读/}).click();
      await buyer.getByRole('heading',{name:'暂时没有未读消息',exact:true}).waitFor();
      assert.equal((await api(buyer,'/notifications')).unreadCount,0);
      await noOverflow(buyer);
    });
    await check('手机摄影首页和商品目录无横向溢出',async()=>{
      await buyer.setViewportSize({width:390,height:844});
      for(const route of ['/','/products','/products/1','/notifications']) { await nav(buyer,route); await noOverflow(buyer); }
      await nav(buyer,'/'); await buyer.screenshot({path:path.join(shots,'home-mobile.png'),fullPage:true});
    });
    await check('新增页面无脚本错误或失败网络请求',async()=>{assert.deepEqual(errors,[]);assert.deepEqual(badResponses,[]);});
  } catch(e) {
    await buyer.screenshot({path:path.join(shots,'failure.png'),fullPage:true}).catch(()=>{});
    throw e;
  } finally {
    fs.writeFileSync(path.join(out,'upgrade-browser.json'),JSON.stringify({baseUrl:BASE,generatedAt:new Date().toISOString(),passed:results.filter(r=>r.result==='PASS').length,total:results.length,results,pageErrors:errors,failedResponses:badResponses},null,2));
    await Promise.all(contexts.map(c=>c.close())); await browser.close();
  }
})().catch(e=>{console.error(e);process.exitCode=1;});

