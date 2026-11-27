// Compiled admin UI regression; every API uses synthetic data and is intercepted.
// Usage: node admin-contract-files-check.cjs <bundle.js|live>
const fs=require('node:fs');
const assert=require('node:assert/strict');
const {chromium}=require(process.env.SARQYT_PLAYWRIGHT_MODULE || 'playwright-core');
const bundle=process.argv[2];
const slug='admintest123456',root='/api/v1/'+slug;
const pause=()=>new Promise(r=>setTimeout(r,180));
const pdf=Buffer.from('%PDF-1.4\nSYNTHETIC FILE\n'),cms=Buffer.from([48,8,0,1,2,255,128]);
const contract={number:'TEST-CARD',status:'SIGNED',templateVersion:'test',documentHash:'0'.repeat(64),createdAt:'2026-11-04T00:00:00Z',signerName:'TEST SIGNER'};
const merchant={id:'test-merchant',name:'Test venue',city:'almaty',address:'Test address',category:'BAKERY',active:true,serviceFee:100,listingsActive:0,bagsLeft:0,ordersTotal:0,revenue:0,contract};
const zero=names=>Object.fromEntries(names.split(' ').map(k=>[k,0]));
const overview={server:{startedAt:'2026-11-04T00:00:00Z',...zero('uptimeSeconds heapUsedMb heapMaxMb cpuLoadPct dbLatencyMs'),dbOk:true,paymentsSimulated:false,smsSimulated:false,production:false},traffic:{...zero('rpm requestsHour errors4xxHour errors5xxHour rejected429Hour unauthorizedHour blockedHour p95Ms avgMs'),topEndpoints:[]},business:zero('ordersToday revenueToday ordersActive ordersTotal listingsActive bagsLeft merchantsActive merchantsTotal usersTotal usersToday paymentsStuck'),minutes:[],alerts:[]};
async function harness(browser,status='SIGNED'){
 const context=await browser.newContext({locale:'ru-RU',timezoneId:'Asia/Almaty',serviceWorkers:'block',acceptDownloads:true});
 const page=await context.newPage();page.setDefaultTimeout(7000);
 const handlers=new Map(),requests=[],downloads=[],errors=[];
 page.on('download',d=>downloads.push(d));page.on('pageerror',e=>errors.push(e.message));
 await context.route('**/api/**',async route=>{
  const req=route.request(),path=new URL(req.url()).pathname;requests.push({path,headers:req.headers()});
  const reply=(body,status=200)=>route.fulfill({status,contentType:'application/json',body:JSON.stringify(body)});
  if(handlers.has(path))return handlers.get(path)({route,reply});
  if(path===root+'/ping'||path===root+'/logout')return reply({ok:true});
  if(path===root+'/overview')return reply(overview);
  if(path===root+'/merchants')return reply({merchants:[{...merchant,contract:status?{...contract,status}:null}]});
  if(path===root+'/payments')return reply({payments:[]});
  if(path===root+'/support')return reply({tickets:[],awaiting:0});
  if(path===root+'/security')return reply({});
  if(path.startsWith(root+'/merchants/test-merchant/contract/')){
   assert.equal(req.headers().authorization,'Bearer SYNTHETIC_ADMIN_TOKEN');
   const sig=path.endsWith('/signature');
   return route.fulfill({status:200,contentType:sig?'application/pkcs7-signature':'application/pdf',headers:{'Content-Disposition':'attachment; filename="TEST-SERVER.'+(sig?'p7s':'pdf')+'"'},body:sig?cms:pdf});
  }
  return reply({error:'NOT_FOUND',message:'Synthetic route not implemented'},404);
 });
 if(bundle!=='live')await context.route('**/sarqyt-web.js*',r=>r.fulfill({status:200,contentType:'application/javascript',body:fs.readFileSync(bundle)}));
 await context.addInitScript(()=>{sessionStorage.setItem('sq.admin.token','SYNTHETIC_ADMIN_TOKEN');sessionStorage.setItem('sq.admin.section','MERCHANTS');localStorage.setItem('sq.lang','RU');});
 await page.goto('https://sarqytapp.com/'+slug,{waitUntil:'domcontentloaded'});
 await page.getByText('Test venue',{exact:true}).waitFor();await pause();
 return {context,page,handlers,requests,downloads,errors,pdf:page.getByRole('button',{name:'Скачать договор (PDF)',exact:true}),cms:page.getByRole('button',{name:'Скачать подписанный документ (.p7s)',exact:true}),close:async()=>{assert.deepEqual(errors,[]);await context.close();}};
}
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.SARQYT_CHROMIUM_EXECUTABLE});const results=[];
 try{
  let h=await harness(browser);
  if(process.env.SARQYT_TEST_SCREENSHOT)await h.page.screenshot({path:process.env.SARQYT_TEST_SCREENSHOT,fullPage:true});
  for(const [button,ext,bytes] of [[h.pdf,'pdf',pdf],[h.cms,'p7s',cms]]){
   const waiting=h.page.waitForEvent('download');await button.click();const d=await waiting;
   assert.equal(d.suggestedFilename(),'TEST-SERVER.'+ext);assert.deepEqual(fs.readFileSync(await d.path()),bytes);
  }
  results.push('signed contract downloads exact PDF and CMS bytes using server filenames');await h.close();
  h=await harness(browser,'PREPARED');assert.equal(await h.pdf.count(),1);assert.equal(await h.cms.count(),0);results.push('prepared contract offers PDF only');await h.close();
  h=await harness(browser,null);assert.equal(await h.pdf.count(),0);assert.equal(await h.cms.count(),0);results.push('no contract has no download controls');await h.close();
  h=await harness(browser);let release;const pending=new Promise(r=>release=r);
  h.handlers.set(root+'/merchants/test-merchant/contract/document',async({reply})=>{await pending;await reply({error:'INTERNAL',message:'Synthetic temporary failure'},503);});
  await h.pdf.click();await h.page.waitForFunction(()=>[...document.querySelectorAll("button")].some(b=>b.textContent==="Скачать договор (PDF)"&&b.disabled));assert(await h.pdf.isDisabled());assert(await h.cms.isDisabled());release();await pause();assert(await h.pdf.isEnabled());assert.equal(h.downloads.length,0);
  h.handlers.clear();const retry=h.page.waitForEvent('download');await h.pdf.click();await retry;results.push('busy controls block duplicate requests and error allows retry without downloading error body');await h.close();
  h=await harness(browser);let finish;const delayed=new Promise(r=>finish=r);
  h.handlers.set(root+'/merchants/test-merchant/contract/document',async({route})=>{await delayed;await route.fulfill({status:200,contentType:'application/pdf',headers:{'Content-Disposition':'attachment; filename="late.pdf"'},body:pdf}).catch(()=>{});});
  await h.pdf.click();await h.page.getByRole('button',{name:'Выйти',exact:true}).click();finish();await pause();await pause();assert.equal(h.downloads.length,0);assert.equal(await h.page.evaluate(()=>sessionStorage.getItem('sq.admin.token')),null);results.push('logout suppresses late file download');await h.close();
  console.log(JSON.stringify({status:'passed',cases:results.length,results},null,2));
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
