// Browser regression check against the real compiled partner UI.
// All API calls and WebSockets are intercepted. No real contract is signed.
// Usage: node ncalayer-protocol-check.cjs <bundle.js|live> [baseline]
// Set SARQYT_PLAYWRIGHT_MODULE / SARQYT_CHROMIUM_EXECUTABLE as needed.
const fs = require('node:fs');
const assert = require('node:assert/strict');
const { chromium } = require(process.env.SARQYT_PLAYWRIGHT_MODULE || 'playwright-core');

const bundle = process.argv[2];
assert(bundle, 'Provide a compiled bundle path or live');
const baseline = process.argv[3] === 'baseline';
const documentBytes = Buffer.from('SYNTHETIC NCALAYER PROTOCOL TEST - NOT A CONTRACT');
const cms = Buffer.from('SYNTHETIC SIGNATURE - NOT VALID').toString('base64');
const contract = {number: 'TEST-ONLY', status: 'PREPARED', templateVersion: 'test', documentHash: '0'.repeat(64), createdAt: '2026-11-04T00:00:00Z'};

(async () => {
  const browser = await chromium.launch({headless: true, executablePath: process.env.SARQYT_CHROMIUM_EXECUTABLE});
  const results = [];
  try {
    const scenarios = baseline ? ['success'] : ['success', 'array', 'duplicate_greeting', 'cancel', 'module_error', 'error_with_version', 'malformed', 'unavailable', 'server_rejection'];
    for (const scenario of scenarios) {
      const context = await browser.newContext({locale: 'ru-RU', serviceWorkers: 'block'});
      const page = await context.newPage();
      const submitted = [];
      const unexpected = [];
      const pageErrors = [];
      page.on('pageerror', e => pageErrors.push(e.message));
      await context.route('**/api/**', async route => {
        const request = route.request();
        const path = new URL(request.url()).pathname;
        const json = body => route.fulfill({status: 200, contentType: 'application/json', body: JSON.stringify(body)});
        if (path === '/api/v1/merchant/me') return json({merchant: {id: 'test-only', name: 'Protocol test', category: 'BAKERY', city: 'Test', address: 'Test'}, listings: [], orders: []});
        if (path === '/api/v1/merchant/payouts') return json({gross: 0, commission: 0, net: 0, closedOrders: 0});
        if (path === '/api/v1/merchant/reviews') return json({merchantId: 'test-only', reviews: []});
        if (path === '/api/v1/merchant/contract') return json(contract);
        if (path === '/api/v1/merchant/contract/document') return route.fulfill({status: 200, contentType: 'application/pdf', body: documentBytes});
        if (path === '/api/v1/merchant/contract/sign') {
          assert.equal(request.method(), 'POST');
          assert.equal(request.headers().authorization, 'Bearer SYNTHETIC_TEST_TOKEN');
          submitted.push(request.postDataJSON());
          if (scenario === 'server_rejection') return route.fulfill({status: 400, contentType: 'application/json', body: JSON.stringify({error: 'VALIDATION', message: 'TEST: certificate does not match the business ID'})});
          return json({...contract, status: 'SIGNED', signedAt: '2026-11-04T00:00:00Z', signerName: 'TEST ONLY', signerId: 'TEST', chainVerified: true});
        }
        unexpected.push({path, method: request.method()});
        return route.fulfill({status: 404, contentType: 'application/json', body: '{"error":"NOT_FOUND","message":"Test route not provided"}'});
      });
      if (bundle !== 'live') await context.route('**/sarqyt-web.js*', route => route.fulfill({status: 200, contentType: 'application/javascript', body: fs.readFileSync(bundle)}));
      await context.addInitScript(({scenario, cms}) => {
        sessionStorage.setItem('sq.partner.token', 'SYNTHETIC_TEST_TOKEN');
        localStorage.setItem('sq.lang', 'RU');
        window.__ncaTest = {requests: [], closes: 0, sockets: 0};
        window.WebSocket = class {
          constructor(url) {
            if (url !== 'wss://127.0.0.1:13579') throw new Error('Unexpected WebSocket URL');
            window.__ncaTest.sockets++;
            this.readyState = 0;
            setTimeout(() => {
              if (scenario === 'unavailable') { this.onerror?.({}); return; }
              this.readyState = 1;
              this.onopen?.({});
              this.emit({result: {version: '1.4.5'}});
              if (scenario === 'duplicate_greeting') this.emit({result: {version: '1.4.5'}});
            }, 0);
          }
          emit(data) { if (this.readyState === 1) this.onmessage?.({data: typeof data === 'string' ? data : JSON.stringify(data)}); }
          send(raw) {
            window.__ncaTest.requests.push(JSON.parse(raw));
            setTimeout(() => {
              if (scenario === 'cancel') return this.emit({status: true, body: {}});
              if (scenario === 'module_error') return this.emit({status: false, message: 'TEST module error'});
              if (scenario === 'error_with_version') return this.emit({status: false, result: {version: '1.4.5'}, message: 'TEST explicit error'});
              if (scenario === 'malformed') return this.emit('{broken');
              this.emit({status: true, body: {result: scenario === 'array' ? [cms] : cms}});
            }, 100);
          }
          close() { if (this.readyState !== 3) { this.readyState = 3; window.__ncaTest.closes++; this.onclose?.({}); } }
        };
      }, {scenario, cms});
      try {
        await page.goto('https://sarqytapp.com/partner', {waitUntil: 'domcontentloaded'});
        await page.getByRole('button', {name: /^Договор/}).click({timeout: 10000});
        await page.getByRole('button', {name: 'Подписать на компьютере', exact: true}).click({timeout: 10000});
        await page.waitForFunction(() => window.__ncaTest.closes > 0, {timeout: 5000});
        const successful = !baseline && ['success', 'array', 'duplicate_greeting'].includes(scenario);
        if (successful) await page.getByText('Подписан TEST ONLY (TEST)', {exact: true}).waitFor({timeout: 5000});
        else await page.getByRole('button', {name: 'Подписать на компьютере', exact: true}).waitFor({timeout: 5000});
        if (scenario === 'server_rejection') await page.getByText('TEST: certificate does not match the business ID', {exact: true}).waitFor({timeout: 5000});
        const body = await page.locator('body').innerText();
        const socket = await page.evaluate(() => window.__ncaTest);
        assert.equal(submitted.length, successful || scenario === 'server_rejection' ? 1 : 0);
        assert.equal(socket.sockets, 1);
        assert.equal(socket.closes, 1);
        if (scenario !== 'unavailable') {
          assert.equal(socket.requests.length, 1, 'Signing request must only be sent once');
          const request = socket.requests[0];
          assert.equal(request.module, 'kz.gov.pki.knca.basics');
          assert.equal(request.method, 'sign');
          assert.equal(request.args.format, 'cms');
          assert.equal(request.args.data, documentBytes.toString('base64'));
          assert.equal(request.args.signingParams.encapsulate, true);
          assert.equal(request.args.signingParams.decode, true);
        }
        if (successful) assert.deepEqual(submitted[0], {cms});
        if (baseline) assert(body.includes('NCALayer вернул ошибку'));
        if (scenario === 'module_error') assert(body.includes('TEST module error'));
        if (scenario === 'error_with_version') assert(body.includes('TEST explicit error'));
        if (scenario === 'unavailable') assert(body.includes('Не удалось подключиться к NCALayer'));
        if (scenario === 'server_rejection') assert(body.includes('TEST: certificate does not match the business ID'));
        if (scenario === 'cancel') assert(!body.includes('NCALayer вернул ошибку'));
        assert.deepEqual(pageErrors, []);
        assert.deepEqual(unexpected, []);
        results.push({scenario, passed: true, signingRequests: socket.requests.length, syntheticSubmissions: submitted.length});
        console.log(JSON.stringify(results.at(-1)));
      } catch (error) {
        console.error('Scenario:', scenario, 'Errors:', pageErrors, 'Unexpected API:', unexpected);
        console.error((await page.locator('body').innerText()).slice(-3000));
        throw error;
      } finally { await context.close(); }
    }
    console.log(JSON.stringify({baseline, bundle, results, realSignatures: 0, productionApiWrites: 0}, null, 2));
  } finally { await browser.close(); }
})().catch(error => {console.error(error); process.exitCode = 1;});
