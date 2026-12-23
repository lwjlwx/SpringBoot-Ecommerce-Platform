process.chdir(require('node:path').resolve(__dirname, '..'));
const { chromium } = require('playwright');
const fs = require('node:fs'), assert = require('node:assert/strict');
const base = process.env.QA_BASE || 'http://127.0.0.1:8080', suffix = Date.now().toString().slice(-7), results = [], errors = [];
const go = async (p, route) => { await p.goto(`${base}/?qa=${Date.now()}#${route}`); await p.waitForLoadState('networkidle'); };
const api = (p, route) => p.evaluate(async route => (await fetch('/api' + route, { headers: { Authorization: 'Bearer ' + localStorage.getItem('yunji-token') } })).json(), route);
const login = async (p, user, password) => { await go(p,'/login'); await p.locator('input[autocomplete=username]').fill(user); await p.locator('input[autocomplete=current-password]').fill(password); await p.getByRole('button',{name:'登录云集',exact:true}).click(); await p.waitForURL(u=>!u.hash.startsWith('#/login')); await p.waitForLoadState('networkidle'); };
const record = async (name, fn) => { try { await fn(); results.push({case:name,result:'PASS'}); console.log('PASS',name); } catch(e) { results.push({case:name,result:'FAIL',detail:e.message}); throw e; } };
(async()=>{
  const b=await chromium.launch({channel:'msedge',headless:true});
  const mk=async()=>{const c=await b.newContext({viewport:{width:1440,height:1000}});const p=await c.newPage();p.on('pageerror',e=>errors.push(e.message));return p};
  const admin=await mk(),merchant=await mk(),buyer=await mk();
  try {
    await login(admin,'admin','admin123'); await login(merchant,'merchant','merchant123'); await login(buyer,'buyer','buyer123');
    await record('管理员界面开通商家账号',async()=>{
      await go(admin,'/admin/users'); await admin.getByRole('button',{name:'新增账号',exact:true}).click(); const d=admin.getByRole('dialog');
      await d.getByLabel('用户名',{exact:true}).fill('shop'+suffix); await d.getByLabel('昵称 / 商家名称',{exact:true}).fill('新商家验收'+suffix); await d.getByLabel('初始密码',{exact:true}).fill('MerchantTest123!');
      await d.getByRole('button',{name:'确认创建',exact:true}).click(); await d.waitFor({state:'hidden'}); assert.ok((await api(admin,'/admin/users')).some(u=>u.username==='shop'+suffix&&u.role==='MERCHANT'));
    });
    const productName='轻盈随行耳机'+suffix;
    await record('商家发布商品并由管理员审核上架',async()=>{
      await go(merchant,'/merchant/products'); await merchant.getByRole('button',{name:'发布新商品',exact:true}).click();let d=merchant.getByRole('dialog');
      await d.getByLabel('商品名称',{exact:true}).fill(productName);await d.getByLabel('商品副标题',{exact:true}).fill('真实界面发布流程验收');await d.getByLabel('商品详情',{exact:true}).fill('这是一件通过商家界面创建并经管理员审核的新商品，用于验证完整上架流程。');
      await d.getByRole('button',{name:'保存并提交审核',exact:true}).click();await d.waitFor({state:'hidden'});
      await go(admin,'/admin/products');const row=admin.locator('tr').filter({hasText:productName});await row.getByRole('button',{name:'审核',exact:true}).click();d=admin.getByRole('dialog');await d.getByRole('button',{name:'审核通过',exact:true}).click();await d.waitFor({state:'hidden'});
      const found=await api(buyer,'/products?q='+encodeURIComponent(productName));assert.equal(found.totalElements,1);assert.equal(found.content[0].status,'ON_SALE');
    });
    const couponName='页面验收专享券'+suffix;
    await record('管理员发券与买家领券',async()=>{
      await go(admin,'/admin/coupons');await admin.getByRole('button',{name:'发布优惠券',exact:true}).click();const d=admin.getByRole('dialog');
      await d.getByLabel('优惠券名称',{exact:true}).fill(couponName);await d.getByLabel('优惠码',{exact:true}).fill('UI'+suffix);await d.getByLabel('有效期截止时间',{exact:true}).fill('2027-12-31T23:59');await d.getByRole('button',{name:'确认发布',exact:true}).click();await d.waitFor({state:'hidden'});
      await go(buyer,'/coupons');const c=buyer.locator('article').filter({hasText:couponName});await c.getByRole('button',{name:'立即领取',exact:true}).click();await c.getByRole('button',{name:'已领取',exact:true}).waitFor();assert.ok((await api(buyer,'/coupons')).some(c=>c.name===couponName&&c.claimed));
    });
    await record('管理员发布公告并在商城展示',async()=>{
      await go(admin,'/admin/announcements');await admin.getByRole('button',{name:'发布公告',exact:true}).click();const d=admin.getByRole('dialog');await d.getByLabel('公告标题',{exact:true}).fill('验收公告'+suffix);await d.getByLabel('公告正文',{exact:true}).fill('本条公告用于实际浏览器界面的发布与展示验收。');await d.getByRole('button',{name:'确认发布',exact:true}).click();await d.waitFor({state:'hidden'});
      await go(buyer,'/announcements');await buyer.getByText('验收公告'+suffix,{exact:true}).waitFor();
    });
    await record('手机首页主要按钮不被插图遮挡',async()=>{
      await buyer.setViewportSize({width:390,height:844});await go(buyer,'/');const button=buyer.getByRole('link',{name:'探索精选好物',exact:true});assert.ok(await button.isVisible());await button.click();await buyer.waitForURL(u=>u.hash.startsWith('#/products'));await go(buyer,'/');await buyer.screenshot({path:'docs/screenshots/mobile-home.png'});
      assert.equal(await buyer.evaluate(()=>document.documentElement.scrollWidth>innerWidth+1),false);
    });
    await record('附加操作未产生JavaScript异常',async()=>assert.deepEqual(errors,[]));
    for(const [p,r,file] of [[admin,'/admin','admin-dashboard.png'],[merchant,'/merchant','merchant-dashboard.png']]) {await go(p,r);await p.screenshot({path:'docs/screenshots/'+file});}
  } catch(e){console.error(e.stack);await admin.screenshot({path:'docs/test-evidence/operations-failure.png',fullPage:true}).catch(()=>{});process.exitCode=1;}
  finally {fs.writeFileSync('docs/test-evidence/operations-results.json',JSON.stringify({passed:results.filter(x=>x.result==='PASS').length,failed:results.filter(x=>x.result==='FAIL').length,results,errors},null,2));await b.close();}
})();
