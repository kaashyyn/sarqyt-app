// End-to-end partner UI checks with synthetic, intercepted APIs only.
// Usage: node partner-workflows-check.cjs <bundle.js|live> [comma-separated cases]
// Requires playwright-core (SARQYT_PLAYWRIGHT_MODULE may override its location).
const fs = require('node:fs');
const assert = require('node:assert/strict');
const {chromium} = require(process.env.SARQYT_PLAYWRIGHT_MODULE || 'playwright-core');
const bundle = process.argv[2] || 'live';
const selected = process.argv[3]?.split(',');
const pause = () => new Promise(resolve => setTimeout(resolve, 150));
const merchant = {id:'test-merchant',name:'Test venue',category:'BAKERY',city:'almaty',address:'Test address 123',payoutAccount:{name:'Test business',bin:'123456789012',iban:'KZ86125KZT5004100100',bic:'HSBKKZKX'}};
const contract = {number:'TEST-CONTRACT',status:'PREPARED',templateVersion:'test',documentHash:'0'.repeat(64),createdAt:'2026-11-04T00:00:00Z'};
const order = {id:'TEST-ORDER',listingId:1,pickupCode:'123456',customer:'Test customer',pricePaid:1300,serviceFee:100,status:'ACTIVE',window:'18:00–23:59',createdAt:'2026-11-04T00:00:00Z'};
const listing = {id:1,merchantId:merchant.id,name:merchant.name,category:'BAKERY',lat:43.2,lng:76.9,bagsLeft:3,bagsTotal:4,price:1200,oldPrice:2400,pickupTime:'18:00–23:59',address:merchant.address,description:'Synthetic test box',imageUrl:'',expiresAt:Math.floor(Date.now()/1000)+86400};

async function harness(browser) {
  const context=await browser.newContext({locale:'ru-RU',serviceWorkers:'block',timezoneId:'Asia/Almaty'});
  const page=await context.newPage();
  page.setDefaultTimeout(7000);
  await page.clock.install();
  const requests=[],errors=[],handlers=new Map();
  let state={merchant:{...merchant},listings:[{...listing}],orders:[{...order}]};
  page.on('pageerror',e=>errors.push(e.message));
  await context.route('**/api/**',async route=>{
    const req=route.request(), path=new URL(req.url()).pathname;
    requests.push({path,method:req.method(),headers:req.headers(),body:req.postData()});
    const reply=(body,status=200)=>route.fulfill({status,contentType:'application/json',body:JSON.stringify(body)});
    const custom=handlers.get(req.method()+' '+path)||handlers.get(path);
    if(custom) return custom({route,req,path,reply});
    if(path==='/api/v1/merchant/me') return reply(state);
    if(path==='/api/v1/merchant/payouts') return reply({gross:1300,commission:100,net:1200,closedOrders:1,pending:1200});
    if(path==='/api/v1/merchant/reviews') return reply({merchantId:merchant.id,reviews:[]});
    if(path==='/api/v1/merchant/contract') return reply(contract);
    if(path==='/api/v1/merchant/contract/document') return route.fulfill({status:200,contentType:'application/pdf',body:'SYNTHETIC TEST DOCUMENT'});
    if(path==='/api/v1/merchant/orders/pickup') {state.orders=[{...order,status:'PICKED_UP'}];return reply(state.orders[0]);}
    if(path.endsWith('/logout')||path.endsWith('/logout-session')) return reply({ok:true});
    if(path==='/api/v1/merchant/contract/mobile-sign') return reply({token:'test-sign-session',deeplink:'egov-test://sign',qrSvg:'<svg xmlns="http://www.w3.org/2000/svg"/>',expiresAt:new Date(Date.now()+600000).toISOString()});
    if(path.startsWith('/api/v1/merchant/contract/mobile-sign/')) return reply({status:'WAITING'});
    if(path==='/api/v1/merchant/profile') {state.merchant={...state.merchant,...req.postDataJSON()};return reply(state.merchant);}
    if(path==='/api/v1/merchant/listings'&&req.method()==='POST') {state.listings.push({...listing,id:2,...req.postDataJSON()});return reply(state.listings.at(-1));}
    if(path==='/api/v1/merchant/listings/1'&&req.method()==='PATCH') {state.listings[0]={...state.listings[0],...req.postDataJSON()};return reply(state.listings[0]);}
    if(path==='/api/v1/merchant/listings/1'&&req.method()==='DELETE') {state.listings=[];return reply({ok:true});}
    if(path==='/api/v1/merchant/login') return reply({token:'SYNTHETIC_SECOND_TOKEN',merchant:{...merchant,id:'second-merchant',name:'Second venue'}});
    return reply({error:'NOT_FOUND',message:'Synthetic test route not implemented'},404);
  });
  if(bundle!=='live') await context.route('**/sarqyt-web.js*',r=>r.fulfill({status:200,contentType:'application/javascript',body:fs.readFileSync(bundle)}));
  await context.addInitScript(()=>{
    sessionStorage.setItem('sq.partner.token','SYNTHETIC_PARTNER_TOKEN');
    localStorage.setItem('sq.lang','RU');
    window.__socketCount=0;
    window.WebSocket=class {constructor(){window.__socketCount++;this.readyState=0;} close(){this.readyState=3;this.onclose?.({});}};
  });
  return {page,context,requests,errors,handlers,set:(p,f)=>handlers.set(p,f),calls:p=>requests.filter(r=>r.path===p),
    start:async()=>{await page.goto('https://sarqytapp.com/partner',{waitUntil:'domcontentloaded'});await page.getByRole('button',{name:/^Сегодня/}).waitFor({timeout:10000});await pause();},
    poll:async()=>{await page.clock.fastForward(21000);await pause();},
    tab:async name=>page.getByRole('button',{name:new RegExp('^'+name)}).first().click(),
    close:async()=>{assert.deepEqual(errors,[]);await context.close();}};
}

const tests={
  async pickup_six_digits(h){
    await h.start();
    const field=h.page.getByRole('textbox',{name:'Код выдачи',exact:true});
    await field.fill('123456');
    assert.equal(await field.inputValue(),'123456','Pickup input must accept all six digits');
    await h.page.getByRole('button',{name:'Выдать',exact:true}).first().click();await pause();
    assert.equal(h.calls('/api/v1/merchant/orders/pickup').length,1);
    assert.equal(JSON.parse(h.calls('/api/v1/merchant/orders/pickup')[0].body).code,'123456');
  },
  async transient_503(h){
    await h.start();h.set('/api/v1/merchant/me',({reply})=>reply({error:'INTERNAL',message:'Temporary test outage'},503));
    await h.poll();assert(await h.page.getByRole('button',{name:/^Сегодня/}).isVisible(),'Temporary errors must preserve the session');
    assert.equal(await h.page.evaluate(()=>sessionStorage.getItem('sq.partner.token')),'SYNTHETIC_PARTNER_TOKEN');
  },
  async transient_429(h){
    await h.start();h.set('/api/v1/merchant/me',({reply})=>reply({error:'TOO_MANY_REQUESTS',message:'Slow down'},429));
    await h.poll();assert(await h.page.getByRole('button',{name:/^Сегодня/}).isVisible());
    assert.equal(h.requests.filter(r=>r.path.endsWith('/logout')||r.path.endsWith('/logout-session')).length,0);
  },
  async expired_session(h){
    await h.start();h.set('/api/v1/merchant/me',({reply})=>reply({error:'UNAUTHORIZED',message:'Expired'},401));
    await h.poll();assert.equal(await h.page.getByRole('button',{name:/^Сегодня/}).count(),0);
    assert.equal(await h.page.evaluate(()=>sessionStorage.getItem('sq.partner.token')),null);
  },
  async logout_auth(h){
    await h.start();await h.page.getByRole('button',{name:'Выйти',exact:true}).click();await pause();
    const calls=h.calls('/api/v1/merchant/logout-session');assert.equal(calls.length,1,'Logout must revoke only this session');
    assert.equal(calls[0].headers.authorization,'Bearer SYNTHETIC_PARTNER_TOKEN');
  },
  async logout_late_response(h){
    await h.start();let release;const pending=new Promise(r=>release=r);
    h.set('/api/v1/merchant/me',async({reply})=>{await pending;await reply({merchant,listings:[],orders:[]}).catch(()=>{});});
    await h.poll();assert(h.calls('/api/v1/merchant/me').length>=2);
    await h.page.getByRole('button',{name:'Выйти',exact:true}).click();release();await pause();
    assert.equal(await h.page.getByRole('button',{name:/^Сегодня/}).count(),0,'Late responses must not restore a logged-out account');
  },
  async contract_retry(h){
    h.set('/api/v1/merchant/contract',({reply})=>reply({error:'INTERNAL',message:'Temporary test outage'},503));
    await h.start();await h.tab('Договор');await pause();
    const retry=h.page.getByRole('button',{name:'Повторить',exact:true});assert(await retry.isVisible(),'Contract failure must offer retry');
    h.handlers.delete('/api/v1/merchant/contract');await retry.click();await h.page.getByText('TEST-CONTRACT',{exact:true}).waitFor();
  },
  async payouts_error(h){
    h.set('/api/v1/merchant/payouts',({reply})=>reply({error:'INTERNAL',message:'Temporary test outage'},503));
    await h.start();await h.tab('Выплаты');
    await h.page.getByRole('button',{name:'Повторить',exact:true}).waitFor();
    assert.equal(await h.page.getByText('придёт ближайшим переводом',{exact:true}).count(),0);
  },
  async mobile_cancel_late(h){
    await h.start();await h.tab('Договор');await h.page.getByRole('button',{name:'Подписать с телефона',exact:true}).click();await pause();
    let release;const pending=new Promise(r=>release=r);
    h.set('/api/v1/merchant/contract/mobile-sign/test-sign-session',async({reply})=>{await pending;await reply({status:'SIGNED',contract:{...contract,status:'SIGNED',signerName:'STALE',signerId:'TEST'}}).catch(()=>{});});
    await h.page.clock.fastForward(2500);await pause();
    await h.page.getByRole('button',{name:'Отмена',exact:true}).click();release();await pause();
    assert.equal(await h.page.getByText('Подписан STALE (TEST)',{exact:true}).count(),0,'Canceled QR response must be ignored');
  },
  async all_tabs(h){
    await h.start();for(const tab of ['Боксы','Заказы','Отзывы','Выплаты','Договор','Профиль','Сегодня']){await h.tab(tab);await pause();assert.equal(h.errors.length,0);}
  },
  async signing_owner_preflight(h){
    h.set('/api/v1/merchant/contract/document',({req,reply})=>{
      assert.equal(new URL(req.url()).searchParams.get('forSigning'),'true');
      return reply({error:'FORBIDDEN',message:'Подтвердите действие: выйдите из кабинета и снова войдите по почте владельца.'},403);
    });
    await h.start();await h.tab('Договор');await h.page.getByRole('button',{name:'Подписать на компьютере',exact:true}).click();
    await h.page.getByText('Подтвердите действие: выйдите из кабинета и снова войдите по почте владельца.',{exact:true}).waitFor();
    assert.equal(await h.page.evaluate(()=>window.__socketCount),0,'Do not open NCALayer before owner authorization');
    assert.equal(h.calls('/api/v1/merchant/contract/sign').length,0);
  },
  async stalled_ncalayer(h){
    await h.start();await h.tab('Договор');await h.page.getByRole('button',{name:'Подписать на компьютере',exact:true}).click();await pause();
    assert(await h.page.getByRole('button',{name:'Подписать с телефона',exact:true}).isDisabled());
    await h.page.clock.fastForward(11000);await pause();
    assert(await h.page.getByText(/^Не удалось подключиться к NCALayer/).isVisible());
    assert(await h.page.getByRole('button',{name:'Подписать на компьютере',exact:true}).isEnabled());
  },
  async desktop_cancel(h){
    await h.start();await h.tab('Договор');await h.page.getByRole('button',{name:'Подписать на компьютере',exact:true}).click();await pause();
    await h.page.getByRole('button',{name:'Отмена',exact:true}).click();await h.page.clock.fastForward(11000);await pause();
    assert(await h.page.getByRole('button',{name:'Подписать на компьютере',exact:true}).isEnabled());
    assert.equal(h.calls('/api/v1/merchant/contract/sign').length,0);
    assert.equal(await h.page.getByText(/^Не удалось подключиться к NCALayer/).count(),0);
  },
  async mobile_expired(h){
    await h.start();await h.tab('Договор');
    h.set('/api/v1/merchant/contract/mobile-sign',({reply})=>reply({token:'expired',deeplink:'egov-test://sign',qrSvg:'<svg/>',expiresAt:new Date(Date.now()-1000).toISOString()}));
    await h.page.getByRole('button',{name:'Подписать с телефона',exact:true}).click();await pause();
    assert.equal(h.calls('/api/v1/merchant/contract/mobile-sign/expired').length,0);
    assert(await h.page.getByRole('button',{name:'Подписать с телефона',exact:true}).isEnabled());
    assert.equal(await h.page.getByRole('button',{name:'Отмена',exact:true}).count(),0);
  },
  async mobile_rejected(h){
    h.set('/api/v1/merchant/contract/mobile-sign/test-sign-session',({reply})=>reply({status:'REJECTED',error:'TEST signature rejected'}));
    await h.start();await h.tab('Договор');await h.page.getByRole('button',{name:'Подписать с телефона',exact:true}).click();await pause();
    await h.page.clock.fastForward(2500);await pause();
    assert(await h.page.getByText('TEST signature rejected',{exact:true}).isVisible());
    assert(await h.page.getByRole('button',{name:'Подписать с телефона',exact:true}).isEnabled());
  },
  async reviews_retry(h){
    h.set('/api/v1/merchant/reviews',({reply})=>reply({error:'INTERNAL',message:'Test outage'},503));
    await h.start();await h.tab('Отзывы');
    await h.page.getByRole('button',{name:'Повторить',exact:true}).waitFor();
    h.handlers.delete('/api/v1/merchant/reviews');await h.page.getByRole('button',{name:'Повторить',exact:true}).click();await pause();
    await h.page.getByText(/^Отзывов пока нет/).waitFor();
  },
  async pickup_duplicate(h){
    await h.start();let release;const pending=new Promise(r=>release=r);
    h.set('/api/v1/merchant/orders/pickup',async({reply})=>{await pending;await reply({...order,status:'PICKED_UP'}).catch(()=>{});});
    await h.page.getByRole('textbox',{name:'Код выдачи',exact:true}).fill('123456');
    const button=h.page.getByRole('button',{name:'Выдать',exact:true}).first();await button.click();await pause();
    assert(await button.isDisabled());assert.equal(h.calls('/api/v1/merchant/orders/pickup').length,1);release();await pause();
  },
  async initial_restore_retry(h){
    h.set('/api/v1/merchant/me',({reply})=>reply({error:'INTERNAL',message:'Test outage'},503));
    await h.page.goto('https://sarqytapp.com/partner',{waitUntil:'domcontentloaded'});
    const retry=h.page.getByRole('button',{name:'Повторить',exact:true});await retry.waitFor();
    assert.equal(await h.page.evaluate(()=>sessionStorage.getItem('sq.partner.token')),'SYNTHETIC_PARTNER_TOKEN');
    h.handlers.delete('/api/v1/merchant/me');await retry.click();await h.page.getByRole('button',{name:/^Сегодня/}).waitFor();
  }
};

(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:process.env.SARQYT_CHROMIUM_EXECUTABLE});
  const results=[];
  try {
    for(const [name,test] of Object.entries(tests)){
      if(selected&&!selected.includes(name))continue;
      const h=await harness(browser);
      try {await test(h);await h.close();results.push({name,passed:true});}
      catch(e){results.push({name,passed:false,error:e.message});await h.context.close();}
      console.log(JSON.stringify(results.at(-1)));
    }
  } finally {await browser.close();}
  console.log(JSON.stringify({bundle,results,productionApiWrites:0},null,2));
  if(results.some(r=>!r.passed))process.exitCode=1;
})().catch(e=>{console.error(e);process.exitCode=1;});
